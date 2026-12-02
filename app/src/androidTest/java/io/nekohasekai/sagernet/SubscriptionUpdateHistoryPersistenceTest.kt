// @author 雾晚
package io.nekohasekai.sagernet

import androidx.room.Room
import io.nekohasekai.sagernet.core.contracts.SubscriptionUpdateAttempt
import io.nekohasekai.sagernet.core.contracts.SubscriptionUpdateOutcome
import io.nekohasekai.sagernet.core.domain.SubscriptionUpdateRecordCodec
import io.nekohasekai.sagernet.database.ProxyGroup
import io.nekohasekai.sagernet.database.SagerDatabase
import io.nekohasekai.sagernet.database.preference.PublicDatabase
import io.nekohasekai.sagernet.group.SubscriptionUpdateHistory
import io.nekohasekai.sagernet.group.SubscriptionUpdateRecordKeys
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

/** E：真实 PublicDatabase 上的「上次更新」持久化（重开数据库后仍在、取消/乱序/跨组、备份与编辑器排除）。 */
class SubscriptionUpdateHistoryPersistenceTest {
    private val groupA = 99_301L
    private val groupB = 99_302L

    @Before
    fun setup() {
        SagerDatabase.groupDao.createGroup(ProxyGroup(id = groupA, name = "fixture A"))
        SagerDatabase.groupDao.createGroup(ProxyGroup(id = groupB, name = "fixture B"))
    }

    @After
    fun cleanup() {
        runBlocking {
            SubscriptionUpdateHistory.delete(groupA)
            SubscriptionUpdateHistory.delete(groupB)
            SagerDatabase.groupDao.deleteById(groupA)
            SagerDatabase.groupDao.deleteById(groupB)
        }
    }

    @Test
    fun lastResultSurvivesReopenAndIgnoresCancelAndLateOlderRequests() = runBlocking {
        assertNull(SubscriptionUpdateHistory.read(groupA))
        SubscriptionUpdateHistory.record(SubscriptionUpdateAttempt.Completed(groupA, 2_000L, 2_500L, 3, 2, 1,
            listOf("node_parse_failed", "node_parse_failed", "deletion_skipped")))
        SubscriptionUpdateHistory.record(SubscriptionUpdateAttempt.Cancelled(groupA, 3_000L))
        SubscriptionUpdateHistory.record(SubscriptionUpdateAttempt.Failed(groupA, 1_000L, 4_000L, "network_timeout"))
        SubscriptionUpdateHistory.record(SubscriptionUpdateAttempt.Failed(groupB, 5_000L, 5_100L, "tls_error"))

        val saved = SubscriptionUpdateHistory.read(groupA)!!
        assertEquals(SubscriptionUpdateOutcome.PARTIAL, saved.outcome)
        assertEquals(2_000L, saved.startedAtMillis)
        assertEquals(SubscriptionUpdateOutcome.FAILED, SubscriptionUpdateHistory.read(groupB)!!.outcome)

        // A second Room instance on the same file stands in for a process restart.
        val reopened = Room.databaseBuilder(SagerNet.application, PublicDatabase::class.java, Key.DB_PUBLIC).build()
        try {
            val raw = reopened.keyValuePairDao()[SubscriptionUpdateRecordKeys.key(groupA)]?.string
            assertEquals(saved, SubscriptionUpdateRecordCodec.decode(raw))
            assertFalse(raw!!.contains("http"))
        } finally {
            reopened.close()
        }
    }

    @Test
    fun recordsAreExcludedFromBackupAndEditorInputVersion() = runBlocking {
        val before = io.nekohasekai.sagernet.group.editor.GroupEditorService.inputVersion()
        SubscriptionUpdateHistory.record(SubscriptionUpdateAttempt.Failed(groupA, 1_000L, 1_100L, "network_timeout"))
        assertEquals(before, io.nekohasekai.sagernet.group.editor.GroupEditorService.inputVersion())
        val backup = String(io.nekohasekai.sagernet.utils.BackupHelper.doBackup(), Charsets.UTF_8)
        assertFalse(backup.contains(SubscriptionUpdateRecordKeys.key(groupA)))
        SubscriptionUpdateHistory.delete(groupA)
        assertNull(SubscriptionUpdateHistory.read(groupA))
    }
}
