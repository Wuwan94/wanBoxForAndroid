// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet.database

import io.nekohasekai.sagernet.database.preference.KeyValuePair
import io.nekohasekai.sagernet.database.preference.OnPreferenceDataStoreChangeListener
import io.nekohasekai.sagernet.database.preference.RoomPreferenceDataStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * P2-12：三个 Room 库去掉 allowMainThreadQueries 后，偏好存储在主线程上
 * 不得直接碰 DAO（Room 会抛 IllegalStateException）。主线程的写/删/未命中
 * 查询改到持久化线程同步执行并等待：返回时已落库（进程被杀不丢、其它进程
 * 与直连 DAO 的读者立即可见），监听器仍在调用线程触发。
 */
class RoomPreferenceDataStoreMainThreadTest {

    /** Records which thread every DAO call ran on. */
    private class ThreadRecordingDao : KeyValuePair.Dao {
        val rows = LinkedHashMap<String, KeyValuePair>()
        val callThreads = java.util.Collections.synchronizedList(ArrayList<Thread>())
        var getCalls = 0
        var putFailure: RuntimeException? = null

        private fun record() {
            callThreads += Thread.currentThread()
        }

        override fun all(): List<KeyValuePair> = synchronized(rows) {
            record(); rows.values.map { copy(it) }
        }

        override fun get(key: String): KeyValuePair? = synchronized(rows) {
            record(); getCalls++; rows[key]?.let { copy(it) }
        }

        override suspend fun allAsync(): List<KeyValuePair> = all()
        override suspend fun getAsync(key: String): KeyValuePair? = get(key)
        override fun put(value: KeyValuePair): Long = synchronized(rows) {
            record()
            putFailure?.let { throw it }
            rows[value.key] = copy(value); 1L
        }

        override suspend fun putAsync(value: KeyValuePair): Long = put(value)
        override fun delete(key: String): Int = synchronized(rows) {
            record(); if (rows.remove(key) != null) 1 else 0
        }

        override suspend fun deleteAsync(key: String): Int = delete(key)
        override fun reset(): Int = synchronized(rows) {
            record(); val n = rows.size; rows.clear(); n
        }

        override fun insert(list: List<KeyValuePair>) = list.forEach { put(it) }

        private fun copy(pair: KeyValuePair) = KeyValuePair(pair.key).also {
            it.valueType = pair.valueType
            it.value = pair.value.copyOf()
        }
    }

    private fun pair(key: String, value: Long) = KeyValuePair(key).put(value)

    private val testThread: Thread = Thread.currentThread()
    private val onTestThread: () -> Boolean = { Thread.currentThread() === testThread }

    private fun persistenceExecutor() = Executors.newSingleThreadExecutor { r ->
        Thread(r, "test-persistence").apply { isDaemon = true }
    }

    private fun waitWarmUp(store: RoomPreferenceDataStore) = store.invalidateCacheAndWait()

    @Test
    fun mainThreadPutIsPersistedOffCallerThreadBeforeReturning() {
        val dao = ThreadRecordingDao()
        val executor = persistenceExecutor()
        try {
            val store = RoomPreferenceDataStore(dao, null, executor, onTestThread)
            waitWarmUp(store)
            val notified = ArrayList<Pair<String, Thread>>()
            store.registerChangeListener(object : OnPreferenceDataStoreChangeListener {
                override fun onPreferenceDataStoreChanged(
                    store: androidx.preference.PreferenceDataStore, key: String
                ) {
                    notified += key to Thread.currentThread()
                }
            })
            dao.callThreads.clear()

            store.putLong("k", 7L)

            // Durable when the call returns (no deferred write to lose on a process kill).
            assertEquals(7L, dao.rows["k"]?.long)
            assertEquals(7L, store.getLong("k"))
            // Listener fires synchronously on the caller, after persistence.
            assertEquals(listOf("k" to testThread), notified)
            assertTrue(dao.callThreads.isNotEmpty())
            assertTrue(dao.callThreads.none { it === testThread })
        } finally {
            executor.shutdownNow()
        }
    }

    @Test
    fun mainThreadRemoveIsPersistedOffCallerThreadBeforeReturning() {
        val dao = ThreadRecordingDao()
        dao.rows["k"] = pair("k", 1L)
        val executor = persistenceExecutor()
        try {
            val store = RoomPreferenceDataStore(dao, null, executor, onTestThread)
            waitWarmUp(store)
            dao.callThreads.clear()

            store.remove("k")
            assertFalse(dao.rows.containsKey("k"))
            assertNull(store.getLong("k"))
            assertTrue(dao.callThreads.none { it === testThread })
        } finally {
            executor.shutdownNow()
        }
    }

    @Test
    fun mainThreadMissQueriesOffCallerThread() {
        val dao = ThreadRecordingDao()
        val executor = persistenceExecutor()
        try {
            val store = RoomPreferenceDataStore(dao, null, executor, onTestThread)
            waitWarmUp(store)
            // A row written outside this store (direct DAO) is still found on a miss.
            dao.rows["late"] = pair("late", 4L)
            dao.callThreads.clear()

            assertEquals(4L, store.getLong("late"))
            assertNull(store.getLong("missing"))
            assertTrue(dao.getCalls >= 2)
            assertTrue(dao.callThreads.none { it === testThread })
        } finally {
            executor.shutdownNow()
        }
    }

    @Test
    fun mainThreadReadBeforeWarmUpWaitsForSnapshotOffTheCallerThread() {
        val dao = ThreadRecordingDao()
        dao.rows["a"] = pair("a", 3L)
        val executor = persistenceExecutor()
        try {
            val store = RoomPreferenceDataStore(dao, null, executor, onTestThread)
            assertEquals(3L, store.getLong("a"))
            assertTrue(dao.callThreads.none { it === testThread })
        } finally {
            executor.shutdownNow()
        }
    }

    @Test
    fun failedMainThreadWritePropagatesAndKeepsPersistedValue() {
        val dao = ThreadRecordingDao()
        dao.rows["k"] = pair("k", 1L)
        val executor = persistenceExecutor()
        try {
            val store = RoomPreferenceDataStore(dao, null, executor, onTestThread)
            waitWarmUp(store)
            dao.putFailure = IllegalStateException("disk full")

            val error = runCatching { store.putLong("k", 2L) }.exceptionOrNull()
            // Same contract as a background write: the caller sees the failure,
            // and the cache never claims a value that was not persisted.
            assertTrue(error is IllegalStateException)
            assertEquals(1L, store.getLong("k"))
            assertEquals(1L, dao.rows["k"]?.long)
        } finally {
            executor.shutdownNow()
        }
    }

    @Test
    fun listenerWritingFromMainThreadDoesNotDeadlock() {
        val dao = ThreadRecordingDao()
        val executor = persistenceExecutor()
        try {
            lateinit var fakeMain: Thread
            val store = RoomPreferenceDataStore(dao, null, executor, { Thread.currentThread() === fakeMain })
            waitWarmUp(store)
            store.registerChangeListener(object : OnPreferenceDataStoreChangeListener {
                override fun onPreferenceDataStoreChanged(
                    store: androidx.preference.PreferenceDataStore, key: String
                ) {
                    // A listener reacting to a write with another write (and a read).
                    if (key == "a") {
                        val self = store as RoomPreferenceDataStore
                        self.putLong("b", (self.getLong("a") ?: 0L) + 1L)
                    }
                }
            })
            fakeMain = Thread { store.putLong("a", 1L) }
            fakeMain.start()
            fakeMain.join(5000)
            assertFalse("main-thread write deadlocked", fakeMain.isAlive)
            assertEquals(2L, dao.rows["b"]?.long)
            assertTrue(dao.callThreads.none { it === fakeMain })
        } finally {
            executor.shutdownNow()
        }
    }

    @Test
    fun backgroundPutIsSerializedOnPersistenceThreadBeforeReturning() {
        val dao = ThreadRecordingDao()
        val executor = persistenceExecutor()
        try {
            val store = RoomPreferenceDataStore(dao, null, executor, { false })
            waitWarmUp(store)
            dao.callThreads.clear()
            store.putLong("k", 9L)
            assertEquals(9L, dao.rows["k"]?.long)
            // Writes now share the single persistence queue with sync/reset;
            // the call still waits for durability before returning.
            assertTrue(dao.callThreads.isNotEmpty())
            assertTrue(dao.callThreads.none { it === testThread })
        } finally {
            executor.shutdownNow()
        }
    }
}
