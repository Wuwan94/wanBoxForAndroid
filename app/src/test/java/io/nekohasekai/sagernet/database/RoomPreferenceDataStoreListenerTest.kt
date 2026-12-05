// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet.database

import androidx.preference.PreferenceDataStore
import io.nekohasekai.sagernet.database.preference.KeyValuePair
import io.nekohasekai.sagernet.database.preference.OnPreferenceDataStoreChangeListener
import io.nekohasekai.sagernet.database.preference.RoomPreferenceDataStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.AbstractExecutorService
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit

/**
 * P2-15：变更回调经主线程执行器派发（后台线程写入不再在写入线程直接回调 UI），
 * 且单个监听器抛异常不影响其他监听器，也不会让写入调用本身失败。
 * 真实 Looper/Handler 的投递（主线程上同步执行、非主线程 post）需要 Android 运行时，本机未验证。
 */
class RoomPreferenceDataStoreListenerTest {

    private class MemoryDao : KeyValuePair.Dao {
        val rows = LinkedHashMap<String, KeyValuePair>()
        override fun all(): List<KeyValuePair> = rows.values.toList()
        override fun get(key: String): KeyValuePair? = rows[key]
        override suspend fun getAsync(key: String): KeyValuePair? = get(key)
        override suspend fun allAsync(): List<KeyValuePair> = all()
        override fun put(value: KeyValuePair): Long { rows[value.key] = value; return 1L }
        override suspend fun putAsync(value: KeyValuePair): Long = put(value)
        override fun delete(key: String): Int = if (rows.remove(key) != null) 1 else 0
        override suspend fun deleteAsync(key: String): Int = delete(key)
        override fun reset(): Int { val n = rows.size; rows.clear(); return n }
        override fun insert(list: List<KeyValuePair>) = list.forEach { put(it) }
    }

    private class DirectExecutorService : AbstractExecutorService() {
        override fun execute(command: Runnable) = command.run()
        override fun shutdown() = Unit
        override fun shutdownNow(): MutableList<Runnable> = mutableListOf()
        override fun isShutdown() = false
        override fun isTerminated() = false
        override fun awaitTermination(timeout: Long, unit: TimeUnit) = true
    }

    /** Stands in for the main looper: tasks run only when the test drains them. */
    private class QueuedMainExecutor : Executor {
        val queue = ArrayDeque<Runnable>()
        override fun execute(command: Runnable) { queue.addLast(command) }
        fun drain() { while (queue.isNotEmpty()) queue.removeFirst().run() }
    }

    private class Recorder : OnPreferenceDataStoreChangeListener {
        val keys = ArrayList<String>()
        override fun onPreferenceDataStoreChanged(store: PreferenceDataStore, key: String) { keys += key }
    }

    @Test
    fun callbacksRunOnTheMainExecutorNotTheWritingThread() {
        val main = QueuedMainExecutor()
        val store = RoomPreferenceDataStore(MemoryDao(), null, DirectExecutorService(), isMainThread = { false }, postToMain = main::execute)
        val recorder = Recorder()
        store.registerChangeListener(recorder)

        store.putLong("a", 1L)
        store.remove("a")
        assertTrue(recorder.keys.isEmpty())

        main.drain()
        assertEquals(listOf("a", "a"), recorder.keys)
    }

    @Test
    fun throwingListenerDoesNotAffectOtherListenersOrTheWrite() {
        val dao = MemoryDao()
        val store = RoomPreferenceDataStore(dao, null, DirectExecutorService(), isMainThread = { true }, postToMain = { error("must not post on main") })
        val before = Recorder()
        val after = Recorder()
        store.registerChangeListener(before)
        store.registerChangeListener(object : OnPreferenceDataStoreChangeListener {
            override fun onPreferenceDataStoreChanged(store: PreferenceDataStore, key: String) {
                throw IllegalStateException("boom")
            }
        })
        store.registerChangeListener(after)

        store.putLong("k", 2L)

        assertEquals(2L, dao.rows["k"]?.long)
        assertEquals(listOf("k"), before.keys)
        assertEquals(listOf("k"), after.keys)
    }

    @Test
    fun mainThreadWritesNotifyInline() {
        val store = RoomPreferenceDataStore(MemoryDao(), null, DirectExecutorService(), isMainThread = { true }, postToMain = { error("must not post on main") })
        val recorder = Recorder()
        store.registerChangeListener(recorder)

        store.putString("s", "v")

        assertEquals(listOf("s"), recorder.keys)
    }

    @Test
    fun listenerUnregisteredBeforeDispatchIsNotCalled() {
        val main = QueuedMainExecutor()
        val store = RoomPreferenceDataStore(MemoryDao(), null, DirectExecutorService(), isMainThread = { false }, postToMain = main::execute)
        val recorder = Recorder()
        store.registerChangeListener(recorder)

        store.putLong("a", 1L)
        store.unregisterChangeListener(recorder)
        main.drain()

        assertTrue(recorder.keys.isEmpty())
    }
}
