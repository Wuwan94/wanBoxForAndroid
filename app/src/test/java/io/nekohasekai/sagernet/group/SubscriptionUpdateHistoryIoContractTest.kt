// @author 雾晚
package io.nekohasekai.sagernet.group

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * L7：SubscriptionUpdateHistory 的 suspend API 必须真正走 Room 协程入口
 * （suspend DAO + withTransaction），不能在 Dispatchers.Default 上执行阻塞 DAO。
 * History 依赖 Android 运行时与真实数据库文件，本地无 Robolectric/模拟器，
 * 按仓库惯例（见 SubscriptionUpdateWiringContractTest）以源码契约锁定；
 * 读写合并语义本身由 core-domain 的纯 JVM 单测覆盖。
 */
class SubscriptionUpdateHistoryIoContractTest {

    private fun source(path: String) = File("src/main/java/io/nekohasekai/sagernet/$path").readText()

    @Test
    fun daoExposesSuspendVariantsAndKeepsSyncOnes() {
        val dao = source("database/preference/KeyValuePair.kt")
        assertTrue(dao.contains("suspend fun getAsync("))
        assertTrue(dao.contains("suspend fun putAsync("))
        assertTrue(dao.contains("suspend fun deleteAsync("))
        // L2 孤儿清理枚举全部键也要走 suspend 入口。
        assertTrue(dao.contains("suspend fun allAsync("))
        // 同步方法保留，兼容 RoomPreferenceDataStore 等既有调用。
        assertTrue(dao.contains("operator fun get("))
        assertTrue(dao.contains("fun put("))
        assertTrue(dao.contains("fun delete("))
    }

    @Test
    fun historyReadUpdateDeleteRunOnRoomCoroutineApis() {
        val history = source("group/SubscriptionUpdateHistory.kt")
        assertTrue(history.contains("getAsync("))
        assertTrue(history.contains("putAsync("))
        assertTrue(history.contains("deleteAsync("))
        assertTrue(history.contains("withTransaction"))
        assertTrue(history.contains("suspend fun delete("))
        // 阻塞式事务与经 readNow 的阻塞读不得再出现在 suspend API 实现里。
        assertFalse(history.contains("runInTransaction"))
        assertFalse(history.contains("readNow(groupId)"))
    }

    @Test
    fun orphanSweepEnumeratesKeysThroughTheSuspendDao() {
        val history = source("group/SubscriptionUpdateHistory.kt")
        assertTrue(history.contains("suspend fun sweepOrphanedRecords("))
        assertTrue(history.contains("allAsync()"))
        assertTrue(history.contains("SubscriptionUpdateRecordKeys.groupIdOf("))
    }

    @Test
    fun readNowIsMarkedWorkerThreadOnly() {
        val history = source("group/SubscriptionUpdateHistory.kt")
        assertTrue(history.contains("@WorkerThread"))
    }
}
