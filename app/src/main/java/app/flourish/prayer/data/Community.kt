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
import kotlinx.coroutines.NonCancellable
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
    private val commentsFetchedAt = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private val store get() = db.store()
    val enabled get() = FirebaseApp.getApps(context).isNotEmpty()
    val auth get() = if (enabled) FirebaseAuth.getInstance() else null
    val uid get() = auth?.currentUser?.takeIf { it.isEmailVerified }?.uid
    val accountPhoto get() = auth?.currentUser?.photoUrl?.toString()?.takeIf { it.startsWith("https://") }
    val accountAlias get() = suggestedAlias(auth?.currentUser?.displayName)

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
        return withContext(Dispatchers.IO) {
            val url = URI("http://10.0.2.2:5001/demo-flourish/us-central1/$name").toURL()
            val request = url.openConnection() as HttpURLConnection
            try {
                request.requestMethod = "POST"
                request.connectTimeout = 10_000
                request.readTimeout = 20_000
                request.doOutput = true
                request.setRequestProperty("Content-Type", "application/json")
                token?.let { request.setRequestProperty("Authorization", "Bearer $it") }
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
        // Name and place show at once and revert if the server refuses. The photo waits for the server, which validates it.
        val previous = store.currentMember(owner)
        if (previous != null) showProfile(owner, previous.copy(alias = alias, city = city, country = country))
        val result = try {
            call("profile", mapOf("alias" to alias, "city" to city, "country" to country, "photo" to photo))
        } catch (e: Exception) {
            if (previous != null) withContext(NonCancellable) { showProfile(owner, previous) }
            throw e
        }
        check(owner == uid) { "Account changed while saving." }
        val saved = result.member(owner)
        showProfile(owner, saved)
        schedule(owner)
        check(photo == PHOTO_NONE || photo == PHOTO_KEEP || saved.photo.isNotBlank()) {
            "Your photo could not be saved. Please try again."
        }
    }

    private suspend fun showProfile(owner: String, member: Member) = db.withTransaction {
        store.save(member)
        // Show the new photo and name everywhere on this device now instead of waiting for the next sync.
        store.setOwnAuthorPhoto(owner, member.photo)
        store.publishedIds(owner).forEach { post ->
            store.updatePreview(owner, post, sha256("$post:$owner"), member.alias, member.photo)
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

    suspend fun post(text: String, testimony: Boolean = false) {
        val owner = activeUser()
        val member = store.currentMember(owner) ?: error("Set your community name while connected first.")
        val action = action(owner, if (testimony) "testimony" else "post", text = text)
        db.withTransaction {
            store.save(WallPost(owner, action.id, member.alias, text, action.created, "Queued", true,
                kind = if (testimony) "testimony" else "prayer"))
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

    suspend fun like(post: String) {
        val owner = activeUser()
        val queued = db.withTransaction {
            if (store.hasLiked(owner, post)) return@withTransaction false
            store.save(Liked(owner, post))
            store.adjustLikes(owner, post, 1)
            store.enqueue(action(owner, "like", post))
            true
        }
        if (queued) schedule(owner)
    }

    suspend fun unlike(post: String) {
        val owner = activeUser()
        val queued = db.withTransaction {
            if (!store.hasLiked(owner, post)) return@withTransaction false
            store.unlike(owner, post)
            store.adjustLikes(owner, post, -1)
            store.enqueue(action(owner, "unlike", post))
            true
        }
        if (queued) schedule(owner)
    }

    suspend fun refreshComments(post: String, force: Boolean = false) {
        val owner = activeUser()
        val key = "$owner:$post"
        if (!force && System.currentTimeMillis() - (commentsFetchedAt[key] ?: 0L) < COMMENTS_STALE_MS) return
        val rows = try {
            call("testimonyComments", mapOf("post" to post)).rows("comments")
        } catch (e: CommunityException) {
            // Without access the saved copy must not stay readable.
            if (e.code == FirebaseFunctionsException.Code.PERMISSION_DENIED || e.code == FirebaseFunctionsException.Code.NOT_FOUND) {
                store.clearComments(owner, post)
            }
            throw e
        }
        check(uid == owner) { "Account changed during refresh." }
        db.withTransaction {
            store.clearComments(owner, post)
            store.saveComments(rows.map {
                CommentCache(owner, post, it.string("id"), it.string("name"), it.optString("photo"), it.string("text"),
                    it.number("created"), it.optString("reply"), it.optNumber("repliedAt"), it["mine"] == true)
            })
        }
        commentsFetchedAt[key] = System.currentTimeMillis()
    }

    // Comments and replies join the outbox, so they show as sending at once and go out when the connection returns.
    suspend fun comment(post: String, text: String) {
        val owner = activeUser()
        check((store.currentMember(owner)?.plusUntil ?: 0) > System.currentTimeMillis()) { "Commenting is part of Flourish Supporter." }
        val queued = db.withTransaction {
            if (store.hasQueued(owner, "comment", post)) return@withTransaction false
            store.enqueue(action(owner, "comment", post, text))
            true
        }
        if (queued) schedule(owner, periodic = false)
    }

    suspend fun reply(post: String, comment: String, text: String) {
        val owner = activeUser()
        val target = "$post/$comment"
        val queued = db.withTransaction {
            if (store.hasQueued(owner, "reply", target)) return@withTransaction false
            store.enqueue(action(owner, "reply", target, text))
            true
        }
        if (queued) schedule(owner, periodic = false)
    }

    // A repeated send means an earlier attempt already reached the server, so it counts as delivered.
    private suspend fun sendComment(action: Outbox) {
        val (post, comment) = action.target.split("/").let { it[0] to it.getOrNull(1) }
        val kind = if (action.kind == COMMENT_REPORT) "report" else action.kind
        val data = mutableMapOf<String, Any?>("post" to post, "kind" to kind, "text" to action.body)
        if (comment != null) data["comment"] = comment
        try {
            call("testimonyComment", data)
        } catch (e: CommunityException) {
            if (e.code != FirebaseFunctionsException.Code.ALREADY_EXISTS) throw e
        }
    }

    private suspend fun commentSent(owner: String, action: Outbox) {
        val post = action.target.substringBefore("/")
        if (action.kind == "comment") {
            val member = store.currentMember(owner)
            store.saveComment(CommentCache(owner, post, sha256("$post:$owner"), member?.alias.orEmpty(), member?.photo.orEmpty(),
                action.body, action.created, "", 0, true))
            store.adjustComments(owner, post, 1)
        } else {
            store.setReply(owner, post, action.target.substringAfter("/"), action.body, System.currentTimeMillis())
        }
        commentsFetchedAt.remove("$owner:$post")
    }

    // Queued like post reports, so it sends when online. The server keeps one report per member and comment.
    suspend fun reportComment(post: String, comment: String, reason: String) {
        val owner = activeUser()
        val target = "$post/$comment"
        val queued = db.withTransaction {
            if (store.hasQueued(owner, COMMENT_REPORT, target)) return@withTransaction false
            store.enqueue(action(owner, COMMENT_REPORT, target, reason))
            true
        }
        if (queued) schedule(owner, periodic = false)
    }

    suspend fun report(post: String, reason: String) {
        val owner = activeUser()
        store.enqueue(action(owner, "report", post, reason))
        schedule(owner)
    }

    // The post leaves the wall at once and the server removal is queued so it also works offline.
    suspend fun deletePost(post: String) {
        val owner = activeUser()
        db.withTransaction {
            store.deletePost(owner, post)
            store.clearOrphanReceipts(owner)
            store.clearOrphanPreviews(owner)
            store.clearOrphanComments(owner)
            store.enqueue(action(owner, "delete", post))
        }
        schedule(owner, periodic = false)
    }

    // The post leaves the wall at once and comes back if the server refuses. Cached comments and supporters reload when opened.
    suspend fun moderatorDelete(post: String) {
        val owner = activeUser()
        val removed = db.withTransaction {
            val row = store.currentPost(owner, post)
            store.deletePost(owner, post)
            store.clearOrphanReceipts(owner)
            store.clearOrphanPreviews(owner)
            store.clearOrphanComments(owner)
            row
        }
        try {
            call("moderationAction", mapOf("kind" to "delete", "id" to post))
        } catch (e: Exception) {
            if (removed != null) withContext(NonCancellable) { store.save(removed) }
            throw e
        }
    }

    suspend fun dismissNotice(id: String) = store.dismissNotice(activeUser(), id)

    suspend fun sendFeedback(text: String) {
        activeUser()
        try {
            call("feedback", mapOf("kind" to "send", "text" to text))
        } catch (e: CommunityException) {
            // Feedback is not queued, so the generic "saved on this device" offline message would be wrong here.
            val offline = e.code == FirebaseFunctionsException.Code.UNAVAILABLE || e.code == FirebaseFunctionsException.Code.DEADLINE_EXCEEDED
            if (offline) throw CommunityException(e.code, "No connection right now. Your feedback was not sent, so try again when you are back online.", e)
            throw e
        }
    }

    suspend fun feedbackInbox(): List<Map<*, *>> {
        activeUser()
        return call("feedback", mapOf("kind" to "inbox")).rows("feedback")
    }

    // A null reply closes the item without answering.
    suspend fun answerFeedback(id: String, reply: String?) {
        activeUser()
        call("feedback", mapOf("kind" to if (reply == null) "close" else "reply", "id" to id, "reply" to reply))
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
        val owner = uid
        val result = call("verifyGift", mapOf("productId" to productId, "token" to token))
        if (owner != null) check(uid == owner) { "Account changed during gift verification." }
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
            store.deleteLiked(owner)
            store.deleteComments(owner)
            store.deleteNotices(owner)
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
                    it.number("prayerCount").toInt(), it.optString("authorPhoto"), it.optString("kind").ifBlank { "prayer" },
                    it.optNumber("likeCount").toInt(), it.optNumber("commentCount").toInt())
            })
            store.clearMentorship(owner)
            store.saveMentorship(response.rows("mentorship").map {
                MentorRequest(owner, it.string("id"), it.string("text"), it.string("status"), it.number("created"), it.string("booking"))
            })
            // The server list does not yet include prayers, likes, undos and deletions still waiting in the outbox, so replay them in order.
            val prayed = response.rows("prayed").map { it.string("id") }.toMutableSet()
            // Older servers send no likes.
            val liked = (response["liked"] as? List<*>).orEmpty().mapNotNull { it as? Map<*, *> }.map { it.string("id") }.toMutableSet()
            store.waiting(owner).forEach { action ->
                if (action.kind == "pray" && prayed.add(action.target)) store.adjustPrayers(owner, action.target, 1)
                if (action.kind == "unpray" && prayed.remove(action.target)) store.adjustPrayers(owner, action.target, -1)
                if (action.kind == "like" && liked.add(action.target)) store.adjustLikes(owner, action.target, 1)
                if (action.kind == "unlike" && liked.remove(action.target)) store.adjustLikes(owner, action.target, -1)
                if (action.kind == "delete") store.deletePost(owner, action.target)
            }
            store.deletePrayed(owner)
            prayed.forEach { store.save(Prayed(owner, it)) }
            store.deleteLiked(owner)
            liked.forEach { store.save(Liked(owner, it)) }
            store.clearOrphanReceipts(owner)
            store.clearOrphanPreviews(owner)
            store.clearOrphanComments(owner)
            // Older servers send no notices.
            val notices = (response["notices"] as? List<*>).orEmpty().mapNotNull { it as? Map<*, *> }.map {
                Notice(owner, it.string("id"), it.string("message"), it.number("created"))
            }
            store.saveNotices(notices)
            store.pruneNotices(owner, notices.map { it.id })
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
                if (action.kind == "comment" || action.kind == "reply" || action.kind == COMMENT_REPORT) {
                    sendComment(action)
                    "Sent"
                } else call("submit", mapOf(
                    "id" to action.id, "kind" to action.kind, "target" to action.target, "text" to action.body
                )).string("status")
            } catch (e: CommunityException) {
                if (e.code !in permanentErrors) throw e
                db.withTransaction {
                    when (action.kind) {
                        "post", "testimony" -> store.postStatus(owner, action.id, "Not sent")
                        "mentor" -> store.mentorStatus(owner, action.id, "Not sent")
                        "pray" -> if (store.hasPrayed(owner, action.target)) {
                            store.unpray(owner, action.target)
                            store.adjustPrayers(owner, action.target, -1)
                        }
                        "unpray" -> if (!store.hasPrayed(owner, action.target)) {
                            store.save(Prayed(owner, action.target))
                            store.adjustPrayers(owner, action.target, 1)
                        }
                        "like" -> if (store.hasLiked(owner, action.target)) {
                            store.unlike(owner, action.target)
                            store.adjustLikes(owner, action.target, -1)
                        }
                        "unlike" -> if (!store.hasLiked(owner, action.target)) {
                            store.save(Liked(owner, action.target))
                            store.adjustLikes(owner, action.target, 1)
                        }
                    }
                    store.error(action.id, e.message ?: "The server rejected this action.")
                }
                continue
            }
            db.withTransaction {
                when (action.kind) {
                    "post", "testimony" -> store.postStatus(owner, action.id, status)
                    "mentor" -> store.mentorStatus(owner, action.id, status)
                    "comment", "reply" -> commentSent(owner, action)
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
            optString("photo"), get("owner") == true)

    companion object {
        private val network = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
        const val PHOTO_NONE = "none"
        const val PHOTO_ACCOUNT = "account"
        const val PHOTO_KEEP = "keep"
        private const val COMMENT_REPORT = "commentReport"
        private const val STALE_AFTER_MS = 5 * 60_000L
        private const val COMMENTS_STALE_MS = 2 * 60_000L
        private val permanentErrors = setOf(FirebaseFunctionsException.Code.INVALID_ARGUMENT,
            FirebaseFunctionsException.Code.PERMISSION_DENIED, FirebaseFunctionsException.Code.FAILED_PRECONDITION,
            FirebaseFunctionsException.Code.NOT_FOUND)
    }
}

/** Turns an account name into the community format "First L.", or blank when it has no surname. */
internal fun suggestedAlias(displayName: String?): String {
    val parts = displayName?.trim()?.split(Regex("\\s+")).orEmpty()
    val initial = parts.takeIf { it.size >= 2 }?.last()?.firstOrNull()?.takeIf { it.isLetter() } ?: return ""
    return "${parts.first()} ${initial.uppercaseChar()}."
}

internal class CommunityException(val code: FirebaseFunctionsException.Code, message: String, cause: Throwable? = null) :
    Exception(message, cause)

/**
 * Runs server calls one at a time behind optimistic list edits. Only the last waiting call reloads,
 * so a reload never brings back a row whose call is still queued. [onSynced] receives the reloaded
 * state after a success. [onFailed] receives it after a failure, or null when it could not be loaded,
 * and the error then propagates.
 */
internal class ServerQueue {
    private val lock = Mutex()
    private var waiting = 0

    suspend fun <T : Any> submit(
        send: suspend () -> Unit,
        reload: suspend () -> T,
        onSynced: (T) -> Unit,
        onFailed: (T?) -> Unit
    ) {
        waiting++
        try {
            lock.withLock {
                try {
                    send()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    onFailed(if (waiting == 1) quietly(reload) else null)
                    throw e
                }
                if (waiting == 1) quietly(reload)?.let(onSynced)
            }
        } finally {
            waiting--
        }
    }

    private suspend fun <T : Any> quietly(load: suspend () -> T): T? =
        try { load() } catch (e: CancellationException) { throw e } catch (e: Exception) { null }
}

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
internal fun Map<*, *>.optNumber(key: String): Long = (get(key) as? Number)?.toLong() ?: 0L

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
