// @author 雾晚
package io.nekohasekai.sagernet.ui

import io.nekohasekai.sagernet.core.contracts.SubscriptionUpdateOutcome
import io.nekohasekai.sagernet.core.contracts.SubscriptionUpdateRecord
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * M1: GroupSettingsActivity's "last update" read must degrade to null on any
 * storage failure instead of crashing, log only the group id and exception
 * class, and never swallow cancellation.
 */
class LastUpdateReadTest {

    private val record = SubscriptionUpdateRecord(
        groupId = 7L,
        startedAtMillis = 100L,
        finishedAtMillis = 200L,
        outcome = SubscriptionUpdateOutcome.SUCCESS,
        updated = 3,
        failed = 0,
        skipped = 0,
        reasons = emptyList(),
    )

    @Test
    fun storedRecordIsReturned() = runBlocking {
        val logs = mutableListOf<String>()
        val result = readLastUpdateOrNull(7L, read = { record }, logFailure = { logs += it })

        assertEquals(record, result)
        assertTrue(logs.isEmpty())
    }

    @Test
    fun missingRecordIsNullWithoutLogging() = runBlocking {
        val logs = mutableListOf<String>()
        val result = readLastUpdateOrNull(7L, read = { null }, logFailure = { logs += it })

        assertNull(result)
        assertTrue(logs.isEmpty())
    }

    @Test
    fun storageFailureDegradesToNullAndLogsClassOnly() = runBlocking {
        val logs = mutableListOf<String>()
        val result = readLastUpdateOrNull(
            7L,
            read = { throw IllegalStateException("secret-db-path-marker") },
            logFailure = { logs += it },
        )

        assertNull(result)
        assertEquals(1, logs.size)
        assertTrue(logs.single().contains("group=7"))
        assertTrue(logs.single().contains("IllegalStateException"))
        // Privacy: the exception message must never reach the log.
        assertFalse(logs.single().contains("secret-db-path-marker"))
    }

    @Test
    fun cancellationIsRethrown() = runBlocking {
        try {
            readLastUpdateOrNull(
                7L,
                read = { throw CancellationException("cancelled") },
                logFailure = { fail("cancellation must not be logged as a failure") },
            )
            fail("CancellationException must propagate")
        } catch (expected: CancellationException) {
            // expected
        }
    }
}
