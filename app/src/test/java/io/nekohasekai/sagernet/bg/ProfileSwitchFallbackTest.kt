package io.nekohasekai.sagernet.bg

import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class ProfileSwitchFallbackTest {
    @Test fun `confirmed attempt bypasses rebuild and unconfirmed attempt rebuilds target`() = runBlocking {
        val events = mutableListOf<Long>()
        suspend fun switch(hot: Long) = switchWithRebuild(42L, { hot }, { it == 42L }) { events.add(it); it }
        assertEquals(42L, switch(42L))
        assertTrue(events.isEmpty())
        assertEquals(42L, switch(10L))
        assertEquals(listOf(42L), events)
    }

    @Test fun `only typed switch failures reach rebuild and cancellation is propagated`() = runBlocking {
        var rebuilt = false
        suspend fun switch(error: Exception) = switchWithRebuild(42L, { throw error }, { _: Long -> false }) {
            rebuilt = true; it
        }
        val cancelled = CancellationException("cancelled")
        assertSame(cancelled, runCatching { switch(cancelled) }.exceptionOrNull())
        val rootDenied = IOException("root_required")
        assertSame(rootDenied, runCatching { switch(rootDenied) }.exceptionOrNull())
        assertFalse(rebuilt)
        assertEquals(42L, switch(IOException("node_select_not_confirmed")))
        assertTrue(rebuilt)
    }
}
