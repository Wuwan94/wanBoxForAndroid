// @author 雾晚
package io.nekohasekai.sagernet.database.preference

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PreferenceTransactionScopeTest {

    @Test(timeout = 5000)
    fun outerCommitRunsCallbacksOncePerKeyAfterOutermostEndOnly() {
        val scope = PreferenceTransactionScope()
        val events = mutableListOf<String>()
        scope.begin()
        scope.deferKeyed("k", { events.add("commit-k-1") }, { events.add("rb-k-1") })
        scope.deferKeyed("k", { events.add("commit-k-final") }, { events.add("rb-k-final") })
        scope.begin()
        scope.deferKeyed("j", { events.add("commit-j") }, { events.add("rb-j") })
        scope.setSuccessful()
        scope.end()
        assertEquals("nested inner end must not fire callbacks before outer commit", emptyList<String>(), events)
        scope.setSuccessful()
        scope.end()
        assertEquals(listOf("commit-k-final", "commit-j"), events)
        assertFalse(scope.isInTransaction())
    }

    @Test(timeout = 5000)
    fun innerRollbackIsStickyEvenWhenOuterCatchesAndMarksSuccessful() {
        val scope = PreferenceTransactionScope()
        val committed = mutableListOf<String>()
        val rolledBack = mutableListOf<String>()
        scope.begin()
        scope.deferKeyed("outerK", { committed.add("outerK") }, { rolledBack.add("outerK") })
        scope.begin()
        scope.deferKeyed("innerK", { committed.add("innerK") }, { rolledBack.add("innerK") })
        // Inner transaction did not call setSuccessful -> rollback at inner end.
        scope.end()
        // Outer catches error and still marks outer successful: inner rollback must NOT publish.
        scope.setSuccessful()
        scope.end()

        assertEquals("inner rolled-back key must never run onCommit", emptyList<String>(), committed)
        assertEquals(setOf("outerK", "innerK"), rolledBack.toSet())
        assertFalse(scope.isInTransaction())
    }

    @Test(timeout = 5000)
    fun runInTransactionExceptionRollsBackAndClearsThreadLocal() {
        val scope = PreferenceTransactionScope()
        var commitCalled = false
        var rollbackCalled = false
        try {
            scope.runInTransaction {
                scope.deferKeyed("k", { commitCalled = true }, { rollbackCalled = true })
                throw IllegalStateException("boom")
            }
        } catch (_: IllegalStateException) {
        }
        assertFalse(commitCalled)
        assertTrue(rollbackCalled)
        assertFalse(scope.isInTransaction())
    }
}
