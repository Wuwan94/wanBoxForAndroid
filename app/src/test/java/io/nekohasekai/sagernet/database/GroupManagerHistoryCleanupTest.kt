// @author 雾晚
package io.nekohasekai.sagernet.database

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * L2: deleting a group must still finish (groupRemoved + reconfigureUpdater)
 * when removing its "last update" history record fails. The cleanup helper is
 * best-effort per group: a failure is reported through the log lambda (the
 * call site logs group id + exception class only) and the remaining groups
 * are still cleaned; cancellation is never swallowed.
 */
class GroupManagerHistoryCleanupTest {

    @Test
    fun singleFailureIsLoggedAndDoesNotThrow() = runBlocking {
        val logged = mutableListOf<Pair<Long, Exception>>()
        removeHistoryBestEffort(
            groupIds = listOf(7L),
            delete = { throw IllegalStateException("kv locked") },
            logFailure = { id, e -> logged += id to e },
        )
        assertEquals(1, logged.size)
        assertEquals(7L, logged[0].first)
        assertTrue(logged[0].second is IllegalStateException)
    }

    @Test
    fun batchPartialFailureStillCleansTheRest() = runBlocking {
        val deleted = mutableListOf<Long>()
        val logged = mutableListOf<Long>()
        removeHistoryBestEffort(
            groupIds = listOf(1L, 2L, 3L),
            delete = { id -> if (id == 2L) throw RuntimeException("io") else deleted += id },
            logFailure = { id, _ -> logged += id },
        )
        assertEquals(listOf(1L, 3L), deleted)
        assertEquals(listOf(2L), logged)
    }

    @Test
    fun cancellationIsRethrownAndStopsCleanup() = runBlocking {
        val attempted = mutableListOf<Long>()
        val logged = mutableListOf<Long>()
        try {
            removeHistoryBestEffort(
                groupIds = listOf(1L, 2L, 3L),
                delete = { id ->
                    attempted += id
                    if (id == 2L) throw CancellationException("cancelled")
                },
                logFailure = { id, _ -> logged += id },
            )
            fail("CancellationException must be rethrown")
        } catch (cancelled: CancellationException) {
            // expected: the helper must not swallow cancellation
        }
        assertEquals(listOf(1L, 2L), attempted)
        assertTrue(logged.isEmpty())
    }
}
