// @author 雾晚
package io.nekohasekai.sagernet.database.preference

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.fail
import org.junit.Test

/** preview.8 复审 #4：endTransaction() 提交失败（实际已回滚）时不得执行提交回调。 */
class RoomTransactionTrackerEndTest {
    /** 纯 JVM 单测不能构造 android.jar 里的 SQLiteException（Stub!），用等价的运行时异常。 */
    private class SQLiteException(message: String) : RuntimeException(message)


    @Test(timeout = 5000)
    fun endTransactionFailureRunsRollbackOnlyAndKeepsOriginalException() {
        val scope = PreferenceTransactionScope()
        val events = mutableListOf<String>()
        scope.begin()
        scope.deferKeyed("k", { events.add("commit") }, { events.add("rollback") })
        scope.deferReset({ events.add("reset-commit") }, { events.add("reset-rollback") })
        scope.setSuccessful()
        val boom = SQLiteException("disk I/O error during commit")
        try {
            RoomTransactionTracker.endTracked(scope) { throw boom }
            fail("original database exception must propagate")
        } catch (e: SQLiteException) {
            assertSame(boom, e)
        }
        assertEquals(listOf("rollback", "reset-rollback"), events)
        assertFalse(scope.isInTransaction())
    }

    @Test(timeout = 5000)
    fun normalCommitPathUnchanged() {
        val scope = PreferenceTransactionScope()
        val events = mutableListOf<String>()
        scope.begin()
        scope.deferKeyed("k", { events.add("commit") }, { events.add("rollback") })
        scope.setSuccessful()
        RoomTransactionTracker.endTracked(scope) { }
        assertEquals(listOf("commit"), events)
    }

    @Test(timeout = 5000)
    fun innerEndFailureMarksOuterFailedAndNotifiesOnce() {
        val scope = PreferenceTransactionScope()
        val events = mutableListOf<String>()
        scope.begin()
        scope.begin()
        scope.deferKeyed("k", { events.add("commit") }, { events.add("rollback") })
        scope.setSuccessful()
        runCatching { RoomTransactionTracker.endTracked(scope) { throw SQLiteException("inner") } }
        scope.setSuccessful()
        RoomTransactionTracker.endTracked(scope) { }
        // 重复结束：栈已空，不得再次触发任何回调。
        RoomTransactionTracker.endTracked(scope) { }
        scope.end()
        assertEquals(listOf("rollback"), events)
    }

    @Test(timeout = 5000)
    fun scopeEndIsCalledExactlyOncePerEndTransaction() {
        var callbacks = 0
        val scope = PreferenceTransactionScope()
        scope.begin()
        scope.deferKeyed("k", { callbacks++ }, { callbacks++ })
        scope.setSuccessful()
        runCatching { RoomTransactionTracker.endTracked(scope) { throw IllegalStateException("x") } }
        assertEquals(1, callbacks)
        assertFalse(scope.isInTransaction())
    }
}
