package app.flourish.prayer

import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.flourish.prayer.data.*
import app.flourish.prayer.domain.Content
import app.flourish.prayer.domain.Passage
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.net.HttpURLConnection
import java.net.URI
import java.time.LocalDate
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class OfflineTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun offlineScriptureIncludesAllCuratedReferencesAndSearch() = runBlocking {
        val scripture = Scripture(context)
        val version = BibleVersion.WEB
        assertEquals(81, scripture.books(version).size)
        assertTrue(scripture.read(Passage("GEN", 1, 1), version).single().text.contains("God created"))
        assertTrue(scripture.search("loved world", version).any { it.reference == "John 3:16" })
        val curated = Content.devotionals + Content.categories.flatMap { Content.recommend(it, "") }
        for (reflection in curated) assertTrue(reflection.title, scripture.read(reflection.scripture, version).isNotEmpty())
        val daily = DevotionalStore(context).load()
        val leapYear = LocalDate.of(2024, 1, 1)
        for (offset in 0L..365L) {
            val devotional = daily[leapYear.plusDays(offset)]
            assertTrue(devotional.title, scripture.read(devotional.scripture, version).isNotEmpty())
        }
    }

    @Test fun privateJournalAndAccountScopedOutboxSurviveReopening() = runBlocking {
        val name = "instrumentation-offline.db"
        context.deleteDatabase(name)
        fun open() = Room.databaseBuilder(context, FlourishDatabase::class.java, name).build()
        try {
            val original = open()
            try {
                original.withTransaction {
                    original.store().save(Journal("j", "A private prayer", "hope", true, 4))
                    original.store().enqueue(Outbox("post", "alice", "post", "", "Please pray", 1))
                    original.store().enqueue(Outbox("pray", "alice", "pray", "post", "", 2))
                    original.store().error("pray", "Needs review")
                }
            } finally { original.close() }
            val db = open()
            try {
                assertTrue(db.store().journal().first().single().answered)
                assertEquals(listOf("post"), db.store().waiting("alice").map { it.id })
                assertTrue(db.store().waiting("bob").isEmpty())
                db.store().error("pray", "")
                assertEquals(listOf("post", "pray"), db.store().waiting("alice").map { it.id })
            } finally { db.close() }
        } finally {
            context.deleteDatabase(name)
        }
        Unit
    }

    @Test fun offlinePostIsQueuedAndSentAutomaticallyAfterReconnecting() = runBlocking {
        assumeTrue(BuildConfig.USE_EMULATORS)
        val app = context.applicationContext as FlourishApp
        val community = app.community
        val email = "android-${UUID.randomUUID()}@example.test"
        val password = "demo-password"
        val endpoint = URI("http://10.0.2.2:9099/identitytoolkit.googleapis.com/v1/projects/demo-flourish/accounts").toURL()
        val request = endpoint.openConnection() as HttpURLConnection
        try {
            request.requestMethod = "POST"
            request.setRequestProperty("Authorization", "Bearer owner")
            request.setRequestProperty("Content-Type", "application/json")
            request.connectTimeout = 10_000
            request.readTimeout = 10_000
            request.doOutput = true
            request.outputStream.use { it.write(JSONObject().put("email", email).put("password", password).put("emailVerified", true).toString().toByteArray()) }
            assertEquals(200, request.responseCode)
        } finally {
            request.disconnect()
        }

        val auth = requireNotNull(community.auth)
        val uid = requireNotNull(auth.signInWithEmailAndPassword(email, password).await().user).uid
        val connectivity = context.getSystemService(android.net.ConnectivityManager::class.java)
        val store = app.database.store()
        try {
            community.profile("Alex R.", "", "")
            shell("cmd connectivity airplane-mode enable")
            shell("svc wifi disable")
            withTimeout(15_000) { while (connectivity.activeNetwork != null) delay(100) }
            community.post("Please pray for my family.")
            assertEquals("Queued", store.wall(uid).first().single().status)
            assertEquals(1, store.waiting(uid).size)
            shell("cmd connectivity airplane-mode disable")
            shell("svc wifi enable")
            withTimeout(60_000) { store.wall(uid).first { rows -> rows.singleOrNull()?.status == "Awaiting review" } }
            assertTrue(store.waiting(uid).isEmpty())
        } finally {
            shell("cmd connectivity airplane-mode disable")
            shell("svc wifi enable")
            withTimeout(30_000) {
                while (connectivity.activeNetwork == null) delay(100)
                community.deleteAccount()
            }
        }
    }

    @Test fun optimisticCommunityEditsRevertOrQueueWhenTheServerIsInvolved() = runBlocking {
        assumeTrue(BuildConfig.USE_EMULATORS)
        val app = context.applicationContext as FlourishApp
        val community = app.community
        val store = app.database.store()
        val email = "android-${UUID.randomUUID()}@example.test"
        val endpoint = URI("http://10.0.2.2:9099/identitytoolkit.googleapis.com/v1/projects/demo-flourish/accounts").toURL()
        val request = endpoint.openConnection() as HttpURLConnection
        try {
            request.requestMethod = "POST"
            request.setRequestProperty("Authorization", "Bearer owner")
            request.setRequestProperty("Content-Type", "application/json")
            request.doOutput = true
            request.outputStream.use { it.write(JSONObject().put("email", email).put("password", "demo-password").put("emailVerified", true).toString().toByteArray()) }
            assertEquals(200, request.responseCode)
        } finally { request.disconnect() }
        val uid = requireNotNull(requireNotNull(community.auth).signInWithEmailAndPassword(email, "demo-password").await().user).uid
        try {
            community.profile("Alex R.", "", "")

            community.profile("Alex Q.", "Lagos", "Nigeria", Community.PHOTO_KEEP)
            assertEquals(Triple("Alex Q.", "Lagos", "Nigeria"), store.currentMember(uid)!!.let { Triple(it.alias, it.city, it.country) })

            try {
                community.profile("", "", "", Community.PHOTO_KEEP)
                fail("the server must refuse a blank name")
            } catch (_: CommunityException) {}
            assertEquals(Triple("Alex Q.", "Lagos", "Nigeria"), store.currentMember(uid)!!.let { Triple(it.alias, it.city, it.country) })

            val postId = UUID.randomUUID().toString()
            store.save(WallPost(uid, postId, "Alex Q.", "Pray for us", 1, "Published", false))
            try {
                community.moderatorDelete(postId)
                fail("a member must not delete for everyone")
            } catch (_: CommunityException) {}
            assertEquals("Published", store.currentPost(uid, postId)?.status)

            val commentId = "a".repeat(64)
            community.reportComment(postId, commentId, "Unkind words")
            community.reportComment(postId, commentId, "Unkind words")
            val queued = withTimeout(30_000) { store.outbox(uid).first { rows -> rows.any { it.error.isNotEmpty() } } }
            val report = queued.single { it.kind == "commentReport" }
            assertEquals("$postId/$commentId", report.target)
            assertEquals("This testimony is no longer visible.", report.error)
        } finally {
            withTimeout(30_000) { community.deleteAccount() }
        }
    }

    private fun shell(command: String) {
        val device = InstrumentationRegistry.getInstrumentation().uiAutomation
        android.os.ParcelFileDescriptor.AutoCloseInputStream(device.executeShellCommand(command)).use { it.readBytes() }
    }
}
