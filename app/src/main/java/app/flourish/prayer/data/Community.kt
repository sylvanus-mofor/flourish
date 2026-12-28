package app.flourish.prayer.data

import android.content.Context
import androidx.room.withTransaction
import androidx.work.*
import app.flourish.prayer.BuildConfig
import app.flourish.prayer.FlourishApp
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.functions.FirebaseFunctions
import com.google.firebase.functions.FirebaseFunctionsException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URI
import java.util.UUID
import java.util.concurrent.TimeUnit

class Community(private val context: Context, private val db: FlourishDatabase) {
    private val synchronization = Mutex()
    @Volatile private var refreshedAt = 0L
    private val store get() = db.store()
    val enabled get() = FirebaseApp.getApps(context).isNotEmpty()
    val auth get() = if (enabled) FirebaseAuth.getInstance() else null
    val uid get() = auth?.currentUser?.takeIf { it.isEmailVerified }?.uid
    val accountPhoto get() = auth?.currentUser?.photoUrl?.toString()?.takeIf { it.startsWith("https://") }

    suspend fun call(name: String, data: Map<String, Any?> = emptyMap()): Map<*, *> {
        check(enabled) { "Community is not configured for this build." }
        if (BuildConfig.USE_EMULATORS) return callEmulator(name, data)
        return try {
            FirebaseFunctions.getInstance().getHttpsCallable(name).call(data).await().data as? Map<*, *>
                ?: error("Unexpected server response.")
        } catch (e: FirebaseFunctionsException) {
            val weak = e.code == FirebaseFunctionsException.Code.UNAVAILABLE ||
                e.code == FirebaseFunctionsException.Code.DEADLINE_EXCEEDED
            throw CommunityException(
                e.code,
                if (weak) "No connection right now. Your saved work stays on this device and syncs when you are back online."
                else e.message ?: "Community request failed.",
                e
            )
        }
    }

    private suspend fun callEmulator(name: String, data: Map<String, Any?>): Map<*, *> {
        val token = auth?.currentUser?.getIdToken(false)?.await()?.token
            ?: throw CommunityException(FirebaseFunctionsException.Code.UNAUTHENTICATED, "Sign in first.")
        return withContext(Dispatchers.IO) {
            val url = URI("http://10.0.2.2:5001/demo-flourish/us-central1/$name").toURL()
            val request = url.openConnection() as HttpURLConnection
            try {
                request.requestMethod = "POST"
                request.connectTimeout = 10_000
                request.readTimeout = 20_000
                request.doOutput = true
                request.setRequestProperty("Content-Type", "application/json")
                request.setRequestProperty("Authorization", "Bearer $token")
                request.outputStream.use { it.write(JSONObject().put("data", JSONObject(data)).toString().toByteArray()) }
                val success = request.responseCode in 200..299
                val stream = if (success) request.inputStream else request.errorStream
                val response = JSONObject(stream.bufferedReader().use { it.readText() })
                if (!success) {
                    val detail = response.getJSONObject("error")
                    val code = FirebaseFunctionsException.Code.entries.firstOrNull { it.name == detail.optString("status") }
                        ?: FirebaseFunctionsException.Code.UNKNOWN
                    throw CommunityException(code, detail.optString("message"))
                }
                response.getJSONObject("result").toMap()
            } catch (e: java.io.IOException) {
                throw CommunityException(FirebaseFunctionsException.Code.UNAVAILABLE, "Flourish emulator is unreachable.", e)
            } finally { request.disconnect() }
        }
    }

    private fun activeUser() = uid ?: error("Sign in with a verified email first.")

    suspend fun googleAccount(idToken: String) {
        val client = requireNotNull(auth) { "Community is not configured for this build." }
        val user = client.signInWithCredential(GoogleAuthProvider.getCredential(idToken, null)).await().user
            ?: error("Google sign-in did not return an account.")
        if (!user.isEmailVerified) {
            client.signOut()
            error("Google did not verify this email address. Use email sign-in instead.")
        }
        schedule(user.uid)
    }

    suspend fun account(email: String, password: String, register: Boolean): String {
        val client = requireNotNull(auth) { "Community is not configured for this build." }
        if (register) {
            val user = client.createUserWithEmailAndPassword(email, password).await().user
                ?: error("Account creation did not return an account.")
            try { user.sendEmailVerification().await() } finally { client.signOut() }
            return "Check your email to verify your account, then sign in."
        }
        val user = client.signInWithEmailAndPassword(email, password).await().user ?: error("Sign-in failed.")
        if (!user.isEmailVerified) {
            try { user.sendEmailVerification().await() } finally { client.signOut() }
            return "A verification link was sent. Open it before signing in."
        }
        schedule(user.uid)
        return "Signed in."
    }

    suspend fun profile(alias: String, city: String, country: String, photo: String = PHOTO_NONE) {
        val owner = activeUser()
        val result = call("profile", mapOf("alias" to alias, "city" to city, "country" to country, "photo" to photo))
        check(owner == uid) { "Account changed while saving." }
        val saved = result.member(owner)
        db.withTransaction {
            store.save(saved)
            // Show the new photo and name everywhere on this device now instead of waiting for the next sync.
            store.setOwnAuthorPhoto(owner, saved.photo)
            store.publishedIds(owner).forEach { post ->
                store.updatePreview(owner, post, sha256("$post:$owner"), saved.alias, saved.photo)
            }
        }
        schedule(owner)
        check(photo == PHOTO_NONE || photo == PHOTO_KEEP || saved.photo.isNotBlank()) {
            "Your photo could not be saved. Please try again."
        }
    }

    suspend fun moderatorApplicationStatus(): ModeratorApplicationStatus {
        val owner = activeUser()
        val result = call("moderatorApplicationStatus")
        check(owner == uid) { "Account changed while checking the moderator request." }
        return ModeratorApplicationStatus(
            result.string("status"),
            result["canApply"] as? Boolean ?: error("Missing canApply.")
        )
    }

    suspend fun requestModerator(reason: String): String {
        val owner = activeUser()
        val status = call("requestModerator", mapOf("reason" to reason)).string("status")
        check(owner == uid) { "Account changed while submitting the moderator request." }
        return status
    }

    suspend fun post(text: String) {
        val owner = activeUser()
        val member = store.currentMember(owner) ?: error("Set your community name while connected first.")
        val action = action(owner, "post", text = text)
        db.withTransaction {
            store.save(WallPost(owner, action.id, member.alias, text, action.created, "Queued", true))
            store.enqueue(action)
        }
        schedule(owner)
    }

    suspend fun pray(post: String) {
        val owner = activeUser()
        val queued = db.withTransaction {
            if (store.hasPrayed(owner, post)) return@withTransaction false
            store.save(Prayed(owner, post))
            store.adjustPrayers(owner, post, 1)
            store.enqueue(action(owner, "pray", post))
            true
        }
        if (queued) schedule(owner)
    }

    suspend fun unpray(post: String) {
        val owner = activeUser()
        val queued = db.withTransaction {
            if (!store.hasPrayed(owner, post)) return@withTransaction false
            store.unpray(owner, post)
            store.adjustPrayers(owner, post, -1)
            store.enqueue(action(owner, "unpray", post))
            true
        }
        if (queued) schedule(owner)
    }

    suspend fun report(post: String, reason: String) {
        val owner = activeUser()
        store.enqueue(action(owner, "report", post, reason))
        schedule(owner)
    }

    suspend fun mentor(text: String) {
        val owner = activeUser()
        check((store.currentMember(owner)?.plusUntil ?: 0) > System.currentTimeMillis()) { "Flourish Supporter is required." }
        val action = action(owner, "mentor", text = text)
        db.withTransaction {
            store.save(MentorRequest(owner, action.id, text, "Queued", action.created))
            store.enqueue(action)
        }
        schedule(owner)
    }

    suspend fun receipts(post: String) {
        val owner = activeUser()
        val rows = call("prayerReceipts", mapOf("post" to post)).rows("receipts").map {
            PrayerReceipt(owner, post, it.string("id"), it.string("name"), it.string("place"), it.optString("photo"))
        }
        check(uid == owner) { "Account changed during refresh." }
        db.withTransaction {
            store.clearReceipts(owner, post)
            store.saveReceipts(rows)
        }
    }

    suspend fun verifyPurchase(token: String) {
        val owner = activeUser()
        val result = call("verifyPurchase", mapOf("token" to token))
        check(uid == owner) { "Account changed during purchase verification." }
        store.save(result.member(owner))
    }

    suspend fun verifyGift(productId: String, token: String): GiftResult {
        val owner = activeUser()
        val result = call("verifyGift", mapOf("productId" to productId, "token" to token))
        check(uid == owner) { "Account changed during gift verification." }
        return GiftResult(
            poolAvailable = result.number("poolAvailable").toInt(),
            alreadyRecorded = result["alreadyRecorded"] == true
        )
    }

    suspend fun sponsoredPoolStatus(): SponsoredPoolStatus {
        val owner = activeUser()
        val result = call("sponsoredPoolStatus")
        check(uid == owner) { "Account changed while checking sponsored access." }
        return SponsoredPoolStatus(
            available = result.number("available").toInt(),
            canRequest = result["canRequest"] == true,
            cooldownEndsAt = result.number("cooldownEndsAt")
        )
    }

    suspend fun requestSponsoredMonth() {
        val owner = activeUser()
        val result = call("requestSponsoredMonth")
        check(uid == owner) { "Account changed while activating sponsored access." }
        store.save(result.member(owner))
    }

    suspend fun deleteAccount() = synchronization.withLock {
        val owner = activeUser()
        call("deleteAccount")
        if (uid == owner) auth?.signOut()
        val work = WorkManager.getInstance(context)
        work.cancelUniqueWork("sync:$owner")
        work.cancelUniqueWork("refresh:$owner")
        db.withTransaction {
            store.deleteMember(owner)
            store.deleteWall(owner)
            store.deleteMentorship(owner)
            store.deleteReceipts(owner)
            store.clearPreviews(owner)
            store.deleteOutbox(owner)
            store.deletePrayed(owner)
        }
        val prefs = context.getSharedPreferences("plans", 0)
        prefs.edit().apply { prefs.all.keys.filter { it.startsWith("$owner:") }.forEach { remove(it) } }.apply()
    }

    suspend fun refresh(owner: String) {
        if (uid != owner) return
        val response = call("snapshot")
        if (uid != owner) return
        db.withTransaction {
            (response["member"] as? Map<*, *>)?.let { store.save(it.member(owner)) }
            store.clearWall(owner)
            store.save(response.rows("posts").map {
                WallPost(owner, it.string("id"), it.string("author"), it.string("text"),
                    it.number("created"), it.string("status"), it["mine"] == true,
                    it.number("prayerCount").toInt(), it.optString("authorPhoto"))
            })
            store.clearMentorship(owner)
            store.saveMentorship(response.rows("mentorship").map {
                MentorRequest(owner, it.string("id"), it.string("text"), it.string("status"), it.number("created"), it.string("booking"))
            })
            // The server list does not yet include prayers and undos still waiting in the outbox, so replay them in order.
            val prayed = response.rows("prayed").map { it.string("id") }.toMutableSet()
            store.waiting(owner).forEach { action ->
                if (action.kind == "pray" && prayed.add(action.target)) store.adjustPrayers(owner, action.target, 1)
                if (action.kind == "unpray" && prayed.remove(action.target)) store.adjustPrayers(owner, action.target, -1)
            }
            store.deletePrayed(owner)
            prayed.forEach { store.save(Prayed(owner, it)) }
        }
        if ((store.currentMember(owner)?.plusUntil ?: 0) > System.currentTimeMillis()) refreshPreviews(owner)
        refreshedAt = System.currentTimeMillis()
    }

    private suspend fun refreshPreviews(owner: String) {
        val posts = store.publishedIds(owner)
        val rows = try {
            call("prayerPeople", mapOf("posts" to posts)).rows("posts")
        } catch (e: CommunityException) {
            android.util.Log.w("FlourishSync", "Prayer previews unavailable: ${e.code}")
            return
        }
        if (uid != owner) return
        db.withTransaction {
            store.clearPreviews(owner)
            store.savePreviews(rows.flatMap { row ->
                val post = row.string("id")
                (row["people"] as? List<*>).orEmpty().mapNotNull { it as? Map<*, *> }.map {
                    PrayerPreview(owner, post, it.string("id"), it.string("name"), it.optString("photo"))
                }
            })
        }
    }

    suspend fun sync(owner: String) = synchronization.withLock {
        if (uid != owner) return@withLock
        for (action in store.waiting(owner)) {
            if (uid != owner) return@withLock
            val status = try {
                call("submit", mapOf(
                    "id" to action.id, "kind" to action.kind, "target" to action.target, "text" to action.body
                )).string("status")
            } catch (e: CommunityException) {
                if (e.code !in permanentErrors) throw e
                db.withTransaction {
                    when (action.kind) {
                        "post" -> store.postStatus(owner, action.id, "Not sent")
                        "mentor" -> store.mentorStatus(owner, action.id, "Not sent")
                        "pray" -> if (store.hasPrayed(owner, action.target)) {
                            store.unpray(owner, action.target)
                            store.adjustPrayers(owner, action.target, -1)
                        }
                        "unpray" -> if (!store.hasPrayed(owner, action.target)) {
                            store.save(Prayed(owner, action.target))
                            store.adjustPrayers(owner, action.target, 1)
                        }
                    }
                    store.error(action.id, e.message ?: "The server rejected this action.")
                }
                continue
            }
            db.withTransaction {
                when (action.kind) {
                    "post" -> store.postStatus(owner, action.id, status)
                    "mentor" -> store.mentorStatus(owner, action.id, status)
                }
                store.finish(action.id)
            }
        }
        refresh(owner)
    }

    fun schedule(owner: String, periodic: Boolean = true) {
        val input = workDataOf("uid" to owner)
        val work = WorkManager.getInstance(context)
        work.enqueueUniqueWork("sync:$owner", ExistingWorkPolicy.APPEND_OR_REPLACE,
            OneTimeWorkRequestBuilder<CommunityWorker>().setInputData(input).setConstraints(network)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS).build())
        if (periodic) work.enqueueUniquePeriodicWork("refresh:$owner", ExistingPeriodicWorkPolicy.UPDATE,
            PeriodicWorkRequestBuilder<CommunityWorker>(12, TimeUnit.HOURS).setInputData(input)
                .setConstraints(network).build())
    }

    fun scheduleIfStale(owner: String) {
        if (System.currentTimeMillis() - refreshedAt > STALE_AFTER_MS) schedule(owner)
    }

    private fun action(owner: String, kind: String, target: String = "", text: String = "") =
        Outbox(UUID.randomUUID().toString(), owner, kind, target, text, System.currentTimeMillis())

    private fun Map<*, *>.member(owner: String) =
        Member(owner, string("alias"), string("city"), string("country"), number("plusUntil"), get("moderator") == true,
            optString("photo"))

    companion object {
        private val network = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
        const val PHOTO_NONE = "none"
        const val PHOTO_ACCOUNT = "account"
        const val PHOTO_KEEP = "keep"
        private const val STALE_AFTER_MS = 5 * 60_000L
        private val permanentErrors = setOf(FirebaseFunctionsException.Code.INVALID_ARGUMENT,
            FirebaseFunctionsException.Code.PERMISSION_DENIED, FirebaseFunctionsException.Code.FAILED_PRECONDITION,
            FirebaseFunctionsException.Code.NOT_FOUND)
    }
}

internal class CommunityException(val code: FirebaseFunctionsException.Code, message: String, cause: Throwable? = null) :
    Exception(message, cause)

data class ModeratorApplicationStatus(val status: String, val canApply: Boolean)
data class GiftResult(val poolAvailable: Int, val alreadyRecorded: Boolean)
data class SponsoredPoolStatus(val available: Int, val canRequest: Boolean, val cooldownEndsAt: Long)

private fun sha256(text: String) =
    java.security.MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }

internal fun Map<*, *>.rows(key: String): List<Map<*, *>> =
    (get(key) as? List<*>)?.map { it as? Map<*, *> ?: error("Invalid $key record.") }
        ?: error("Missing $key records.")
internal fun Map<*, *>.string(key: String): String = get(key) as? String ?: error("Missing $key.")
internal fun Map<*, *>.optString(key: String): String = get(key) as? String ?: ""
internal fun Map<*, *>.number(key: String): Long = (get(key) as? Number)?.toLong() ?: error("Missing $key.")

private fun JSONObject.toMap(): Map<String, Any?> = keys().asSequence().associateWith { unwrapJson(get(it)) }
private fun unwrapJson(value: Any?): Any? = when (value) {
    JSONObject.NULL -> null
    is JSONObject -> value.toMap()
    is JSONArray -> List(value.length()) { unwrapJson(value.get(it)) }
    else -> value
}

class CommunityWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val owner = inputData.getString("uid") ?: return Result.failure(workDataOf("error" to "Missing account."))
        val community = (applicationContext as FlourishApp).community
        return try {
            community.sync(owner)
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: CommunityException) {
            android.util.Log.w("FlourishSync", "Community synchronization failed: ${e.code}")
            if (e.code == FirebaseFunctionsException.Code.UNAUTHENTICATED) Result.failure() else Result.retry()
        } catch (e: IllegalStateException) {
            android.util.Log.e("FlourishSync", "Invalid synchronization response.", e)
            Result.failure(workDataOf("error" to "Invalid synchronization response."))
        }
    }
}
