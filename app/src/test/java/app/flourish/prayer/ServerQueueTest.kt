package app.flourish.prayer

import app.flourish.prayer.data.ServerQueue
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ServerQueueTest {
    @Test fun `only the last queued call reloads`() = runBlocking {
        val queue = ServerQueue()
        val sent = mutableListOf<Int>()
        val reloads = mutableListOf<Int>()
        val synced = mutableListOf<String>()
        List(3) { index ->
            async {
                queue.submit(
                    send = { sent += index; kotlinx.coroutines.yield() },
                    reload = { reloads += index; "state" },
                    onSynced = { synced += it },
                    onFailed = { fail("unexpected failure") }
                )
            }
        }.awaitAll()
        assertEquals(listOf(0, 1, 2), sent)
        assertEquals(1, reloads.size)
        assertEquals(listOf("state"), synced)
    }

    @Test fun `a refused call reports the reloaded state and rethrows`() = runBlocking {
        val queue = ServerQueue()
        var failed: String? = "untouched"
        try {
            queue.submit(
                send = { throw IllegalStateException("refused") },
                reload = { "server" },
                onSynced = { fail("must not sync") },
                onFailed = { failed = it }
            )
            fail("must rethrow")
        } catch (e: IllegalStateException) {
            assertEquals("refused", e.message)
        }
        assertEquals("server", failed)
    }

    @Test fun `a failed reload keeps the optimistic state`() = runBlocking {
        val queue = ServerQueue()
        var failed: String? = "untouched"
        var synced = false
        try {
            queue.submit(
                send = { throw IllegalStateException("refused") },
                reload = { throw IllegalStateException("offline") },
                onSynced = { synced = true },
                onFailed = { failed = it }
            )
        } catch (_: IllegalStateException) {}
        assertNull(failed)
        queue.submit(send = {}, reload = { throw IllegalStateException("offline") }, onSynced = { synced = true }, onFailed = {})
        assertTrue(!synced)
    }
}
