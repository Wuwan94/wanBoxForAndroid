// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet.database

import io.nekohasekai.sagernet.database.preference.KeyValuePair
import io.nekohasekai.sagernet.database.preference.RoomPreferenceDataStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.concurrent.AbstractExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * L6 第一阶段：RoomPreferenceDataStore 内存读缓存的读写一致性。
 * 用 fake DAO + 可控 executor 确定性地覆盖预热、未命中回退、写穿缓存、
 * 预热竞态、外部变更刷新与 reset 顺序；真实 Room/多进程行为由 CI 与手工验证。
 */
class RoomPreferenceDataStoreCacheTest {

    private class FakeDao : KeyValuePair.Dao {
        val rows = LinkedHashMap<String, KeyValuePair>()
        var getCalls = 0
        var allCalls = 0
        var duringAll: (() -> Unit)? = null

        override fun all(): List<KeyValuePair> {
            allCalls++
            val snapshot = rows.values.map { copy(it) }
            duringAll?.invoke()
            return snapshot
        }

        override fun get(key: String): KeyValuePair? {
            getCalls++
            return rows[key]?.let { copy(it) }
        }

        override suspend fun getAsync(key: String): KeyValuePair? = get(key)
        // Implements the base branch's DAO addition.
        override suspend fun allAsync(): List<KeyValuePair> = all()
        override fun put(value: KeyValuePair): Long {
            rows[value.key] = copy(value)
            return 1L
        }

        override suspend fun putAsync(value: KeyValuePair): Long = put(value)
        override fun delete(key: String): Int = if (rows.remove(key) != null) 1 else 0
        override suspend fun deleteAsync(key: String): Int = delete(key)
        override fun reset(): Int {
            val n = rows.size
            rows.clear()
            return n
        }

        override fun insert(list: List<KeyValuePair>) = list.forEach { put(it) }

        private fun copy(pair: KeyValuePair) = KeyValuePair(pair.key).also {
            it.valueType = pair.valueType
            it.value = pair.value.copyOf()
        }
    }

    /** Runs every task inline on the caller thread. */
    private class DirectExecutorService : AbstractExecutorService() {
        private var shutdown = false
        override fun execute(command: Runnable) = command.run()
        override fun shutdown() {
            shutdown = true
        }

        override fun shutdownNow(): MutableList<Runnable> = mutableListOf()
        override fun isShutdown() = shutdown
        override fun isTerminated() = shutdown
        override fun awaitTermination(timeout: Long, unit: TimeUnit) = true
    }

    /** Queues tasks until the test drains them, to stage warm-up races. */
    private class QueuedExecutorService : AbstractExecutorService() {
        private val queue = ArrayDeque<Runnable>()
        private var shutdown = false
        override fun execute(command: Runnable) {
            queue.addLast(command)
        }

        fun runAll() {
            while (queue.isNotEmpty()) queue.removeFirst().run()
        }

        override fun shutdown() {
            shutdown = true
        }

        override fun shutdownNow(): MutableList<Runnable> = mutableListOf()
        override fun isShutdown() = shutdown
        override fun isTerminated() = shutdown
        override fun awaitTermination(timeout: Long, unit: TimeUnit) = true
    }

    private fun pair(key: String, value: Long) = KeyValuePair(key).put(value)

    @Test
    fun warmUpServesGettersFromCacheWithoutDaoReads() {
        val dao = FakeDao()
        dao.rows["a"] = pair("a", 1L)
        val store = RoomPreferenceDataStore(dao, null, DirectExecutorService())

        assertEquals(1L, store.getLong("a"))
        assertEquals(0, dao.getCalls)
        assertTrue(dao.allCalls >= 1)
    }

    @Test
    fun missBeforeWarmUpFallsBackToSyncQueryAndBackfills() {
        val dao = FakeDao()
        dao.rows["a"] = pair("a", 5L)
        val executor = QueuedExecutorService()
        val store = RoomPreferenceDataStore(dao, null, executor)

        // 预热任务还压在队列里：getter 必须同步查一次并回填，不能返回假缺失
        assertEquals(5L, store.getLong("a"))
        assertEquals(1, dao.getCalls)
        assertEquals(5L, store.getLong("a"))
        assertEquals(1, dao.getCalls)

        executor.runAll()
        assertEquals(5L, store.getLong("a"))
    }

    @Test
    fun putUpdatesCacheImmediatelyAndPersistsSerially() {
        val dao = FakeDao()
        val executor = QueuedExecutorService()
        val store = RoomPreferenceDataStore(dao, null, executor)
        executor.runAll() // 预热完成

        store.putLong("k", 7L)
        assertEquals(7L, store.getLong("k"))
        assertFalse(dao.rows.containsKey("k"))

        executor.runAll()
        assertEquals(7L, dao.rows["k"]?.long)
    }

    @Test
    fun removeDeletesFromCacheAndDatabase() {
        val dao = FakeDao()
        dao.rows["a"] = pair("a", 1L)
        val store = RoomPreferenceDataStore(dao, null, DirectExecutorService())

        store.remove("a")
        assertNull(store.getLong("a"))
        assertFalse(dao.rows.containsKey("a"))
    }

    @Test
    fun localWriteDuringWarmUpSnapshotIsNotClobbered() {
        val dao = FakeDao()
        dao.rows["k"] = pair("k", 1L)
        val executor = QueuedExecutorService()
        val store = RoomPreferenceDataStore(dao, null, executor)
        // 预热的 all() 执行期间发生本地写入：缓存已是新值、落库任务排在预热之后，
        // 预热合并不得用快照里的旧值覆盖它
        dao.duringAll = { store.putLong("k", 2L) }

        executor.runAll()
        assertEquals(2L, store.getLong("k"))
        assertEquals(2L, dao.rows["k"]?.long)
    }

    @Test
    fun externalChangeBecomesVisibleAfterInvalidationRefresh() {
        val dao = FakeDao()
        dao.rows["keep"] = pair("keep", 1L)
        dao.rows["gone"] = pair("gone", 1L)
        val store = RoomPreferenceDataStore(dao, null, DirectExecutorService())
        assertEquals(1L, store.getLong("gone"))

        // 模拟另一进程/直连 DAO 的外部变更
        dao.rows["keep"] = pair("keep", 9L)
        dao.rows.remove("gone")
        dao.rows["fresh"] = pair("fresh", 3L)
        store.invalidateCache()

        assertEquals(9L, store.getLong("keep"))
        assertNull(store.getLong("gone"))
        assertEquals(3L, store.getLong("fresh"))
    }

    @Test
    fun resetClearsCacheAndDatabaseAndQueuedPutDoesNotResurrect() {
        val dao = FakeDao()
        val executor = Executors.newSingleThreadExecutor()
        try {
            val store = RoomPreferenceDataStore(dao, null, executor)
            store.putLong("k", 1L)
            store.reset()

            assertNull(store.getLong("k"))
            assertTrue(dao.rows.isEmpty())
        } finally {
            executor.shutdownNow()
        }
    }

    @Test
    fun stringAndBooleanRoundTripThroughCache() {
        val dao = FakeDao()
        val store = RoomPreferenceDataStore(dao, null, DirectExecutorService())

        store.putString("s", "value")
        store.putBoolean("b", true)
        assertEquals("value", store.getString("s"))
        assertEquals(true, store.getBoolean("b"))
        assertEquals("value", dao.rows["s"]?.string)
        assertEquals(true, dao.rows["b"]?.boolean)
    }

    @Test
    fun publicDatabaseKeepsTruncateAndMainThreadQueriesThisPhase() {
        val source = File(
            "src/main/java/io/nekohasekai/sagernet/database/preference/PublicDatabase.kt"
        ).readText()
        // WAL 与 BackupRestore 的 ATTACH + journal_mode=TRUNCATE 校验不兼容，本阶段保留
        assertTrue(source.contains(".setJournalMode(JournalMode.TRUNCATE)"))
        // 仍有未被缓存覆盖的同步 DAO 调用点，本阶段保留主线程查询许可（见类注释）
        assertTrue(source.contains(".allowMainThreadQueries()"))
        assertTrue(source.contains(".enableMultiInstanceInvalidation()"))
    }

    @Test
    fun configurationStoreIsWiredToDatabaseInvalidation() {
        val dataStore = File("src/main/java/io/nekohasekai/sagernet/database/DataStore.kt")
            .readText()
        assertTrue(
            dataStore.contains(
                "RoomPreferenceDataStore(PublicDatabase.kvPairDao, PublicDatabase.instance)"
            )
        )
        val storeSource = File(
            "src/main/java/io/nekohasekai/sagernet/database/preference/RoomPreferenceDataStore.kt"
        ).readText()
        assertTrue(storeSource.contains("InvalidationTracker"))
        assertTrue(storeSource.contains("ConcurrentHashMap"))
    }
}
