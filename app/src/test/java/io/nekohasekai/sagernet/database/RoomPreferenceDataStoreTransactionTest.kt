// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet.database

import io.nekohasekai.sagernet.database.preference.KeyValuePair
import io.nekohasekai.sagernet.database.preference.PreferenceTransactionScope
import io.nekohasekai.sagernet.database.preference.RoomPreferenceDataStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.util.Collections
import java.util.concurrent.AbstractExecutorService
import java.util.concurrent.Future
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit

/**
 * R11 behavioral tests for transactional preference writes: cache and listeners are
 * published only after commit; rollback leaves neither phantom cache entries nor
 * spurious listener callbacks. All tests carry wall-clock timeouts (no hangs).
 */
class RoomPreferenceDataStoreTransactionTest {

    /** Simulates transactional table writes backed by begin/end on a private map stack. */
    private class TxFakeDao : KeyValuePair.Dao {
        val committed = LinkedHashMap<String, KeyValuePair>()
        private val stack = ArrayDeque<Map<String, KeyValuePair>>()

        fun begin() {
            stack.addLast(committed.mapValues { (_, v) -> copy(v) })
        }

        fun end(commit: Boolean) {
            val snap = stack.removeLast()
            if (!commit) {
                committed.clear()
                committed.putAll(snap)
            }
        }

        override fun all(): List<KeyValuePair> = committed.values.map { copy(it) }
        override fun get(key: String): KeyValuePair? = committed[key]?.let { copy(it) }
        override suspend fun getAsync(key: String): KeyValuePair? = get(key)
        override suspend fun allAsync(): List<KeyValuePair> = all()
        override fun put(value: KeyValuePair): Long {
            committed[value.key] = copy(value)
            return 1L
        }

        override suspend fun putAsync(value: KeyValuePair): Long = put(value)
        override fun delete(key: String): Int = if (committed.remove(key) != null) 1 else 0
        override suspend fun deleteAsync(key: String): Int = delete(key)
        override fun reset(): Int {
            val n = committed.size
            committed.clear()
            return n
        }

        override fun insert(list: List<KeyValuePair>) = list.forEach { put(it) }

        private fun copy(pair: KeyValuePair) = KeyValuePair(pair.key).also {
            it.valueType = pair.valueType
            it.value = pair.value.copyOf()
        }
    }

    private class DirectExecutorService : AbstractExecutorService() {
        override fun execute(command: Runnable) = command.run()
        override fun <T> submit(task: java.util.concurrent.Callable<T>): Future<T> = FutureTask(task).also { it.run() }
        override fun <T> submit(task: Runnable, value: T): Future<T> = FutureTask(task, value).also { it.run() }
        override fun submit(task: Runnable): Future<*> = FutureTask(task, null).also { it.run() }
        override fun shutdown() {}
        override fun shutdownNow(): MutableList<Runnable> = mutableListOf()
        override fun isShutdown() = true
        override fun isTerminated() = true
        override fun awaitTermination(timeout: Long, unit: TimeUnit) = true
    }

    private fun kv(key: String, v: Long) = KeyValuePair(key).put(v)

    private fun runTx(scope: PreferenceTransactionScope, dao: TxFakeDao, commit: Boolean, body: () -> Unit) {
        scope.begin()
        dao.begin()
        var failure: Throwable? = null
        try {
            body()
            if (commit) scope.setSuccessful()
        } catch (t: Throwable) {
            failure = t
            throw t
        } finally {
            val ok = commit && failure == null
            dao.end(ok)
            scope.end()
        }
    }

    private fun newStore(dao: TxFakeDao, scope: PreferenceTransactionScope, events: MutableList<String>) =
        RoomPreferenceDataStore(
            dao,
            null,
            DirectExecutorService(),
            isMainThread = { false },
            postToMain = { it.run() },
            txScope = scope,
        ).apply {
            registerChangeListener(object : io.nekohasekai.sagernet.database.preference.OnPreferenceDataStoreChangeListener {
                override fun onPreferenceDataStoreChanged(store: androidx.preference.PreferenceDataStore, key: String) {
                    events.add(key)
                }
            })
        }

    @Test(timeout = 10_000)
    fun transactionWriteThenRollbackLeavesNoPhantomCacheAndNoListenerCallback() {
        val dao = TxFakeDao()
        dao.committed["k"] = kv("k", 1L)
        dao.committed["other"] = kv("other", 5L)
        val scope = PreferenceTransactionScope()
        val events = Collections.synchronizedList(mutableListOf<String>())
        val store = newStore(dao, scope, events)

        // Warm cache before transaction.
        assertEquals(1L, store.getLong("k"))
        assertEquals(5L, store.getLong("other"))

        runTx(scope, dao, commit = false) {
            store.putLong("k", 99L)
            store.putLong("newK", 42L)
            store.remove("other")
            // Inside the same transaction, write-then-read sees the uncommitted write via DAO.
            assertEquals(99L, store.getLong("k"))
        }

        assertEquals("rolled back update must not leave phantom cache value", 1L, store.getLong("k"))
        assertNull("rolled back insert must not leave phantom cache entry", store.getLong("newK"))
        assertEquals("rolled back delete must not lose value", 5L, store.getLong("other"))
        assertEquals("listeners must never be notified for rolled back writes", emptyList<String>(), events.toList())
        assertEquals(1L, dao.committed["k"]?.long)
    }

    @Test(timeout = 10_000)
    fun transactionCommitPublishesOnlyAfterCommitAndNotifiesOncePerKey() {
        val dao = TxFakeDao()
        dao.committed["k"] = kv("k", 1L)
        val scope = PreferenceTransactionScope()
        val events = Collections.synchronizedList(mutableListOf<String>())
        val store = newStore(dao, scope, events)
        assertEquals(1L, store.getLong("k"))

        var eventsBeforeEnd: List<String> = emptyList()
        runTx(scope, dao, commit = true) {
            store.putLong("k", 2L)
            store.putLong("k", 3L)
            assertEquals(3L, store.getLong("k"))
            eventsBeforeEnd = events.toList()
        }

        assertEquals("listeners must not fire before commit", emptyList<String>(), eventsBeforeEnd)
        assertEquals(3L, store.getLong("k"))
        assertEquals("commit fires change listener once for touched key", listOf("k"), events.toList())
    }

    @Test(timeout = 5_000)
    fun invalidateCacheAndWaitInsideTransactionIsRejectedWithoutBlocking() {
        val dao = TxFakeDao()
        dao.committed["k"] = kv("k", 1L)
        val scope = PreferenceTransactionScope()
        val events = Collections.synchronizedList(mutableListOf<String>())
        val store = newStore(dao, scope, events)

        scope.begin()
        try {
            store.invalidateCacheAndWait()
            fail("invalidateCacheAndWait inside a transaction must throw IllegalStateException")
        } catch (expected: IllegalStateException) {
            // expected fail-fast guard
        } finally {
            scope.end()
        }

        // Outside transaction it still works normally.
        store.invalidateCacheAndWait()
        assertEquals(1L, store.getLong("k"))
        assertTrue(events.isEmpty())
    }

    /**
     * Regression for real-device deadlock on PublicDatabase (JournalMode.TRUNCATE):
     * persistence executor enters syncFromDatabase() holding writeLock and blocks in DAO
     * waiting for the DB connection held by an open transaction. Transaction thread then
     * writes preferences and must NOT wait on writeLock (it owns the DB lock the sync needs).
     */
    @Test(timeout = 15_000)
    fun blockedCacheSyncDoesNotDeadlockTransactionWrites() {
        val allEntered = java.util.concurrent.CountDownLatch(1)
        val releaseAll = java.util.concurrent.CountDownLatch(1)
        val hookArmed = java.util.concurrent.atomic.AtomicBoolean(false)
        val allCallCount = java.util.concurrent.atomic.AtomicInteger(0)
        val committed = java.util.concurrent.ConcurrentHashMap<String, KeyValuePair>()
        committed["existing"] = kv("existing", 7L)
        val dao = object : KeyValuePair.Dao {
            override fun all(): List<KeyValuePair> {
                if (hookArmed.get()) {
                    allEntered.countDown()
                    releaseAll.await(8, TimeUnit.SECONDS)
                }
                allCallCount.incrementAndGet()
                return committed.values.toList()
            }
            override fun get(key: String): KeyValuePair? = committed[key]
            override suspend fun getAsync(key: String): KeyValuePair? = get(key)
            override suspend fun allAsync(): List<KeyValuePair> = all()
            override fun put(value: KeyValuePair): Long { committed[value.key] = value; return 1L }
            override suspend fun putAsync(value: KeyValuePair): Long = put(value)
            override fun delete(key: String): Int { val had = committed.remove(key) != null; return if (had) 1 else 0 }
            override suspend fun deleteAsync(key: String): Int = delete(key)
            override fun reset(): Int { val n = committed.size; committed.clear(); return n }
            override fun insert(list: List<KeyValuePair>) { list.forEach { put(it) } }
        }
        val executor = java.util.concurrent.Executors.newSingleThreadExecutor { r ->
            Thread(r, "RoomPreferenceDataStore").apply { isDaemon = true }
        }
        try {
            val scope = PreferenceTransactionScope()
            val events = Collections.synchronizedList(mutableListOf<String>())
            val store = RoomPreferenceDataStore(
                dao,
                null,
                executor,
                isMainThread = { false },
                postToMain = { it.run() },
                txScope = scope,
            ).apply {
                registerChangeListener(object : io.nekohasekai.sagernet.database.preference.OnPreferenceDataStoreChangeListener {
                    override fun onPreferenceDataStoreChanged(store: androidx.preference.PreferenceDataStore, key: String) {
                        events.add(key)
                    }
                })
            }
            // Drain init warm-up plus one explicit sync on the real executor before arming hook.
            store.invalidateCacheAndWait()
            assertTrue(allCallCount.get() >= 2)

            hookArmed.set(true)
            store.invalidateCache()
            assertTrue(
                "background sync must enter DAO while holding writeLock",
                allEntered.await(3, TimeUnit.SECONDS),
            )

            val txDone = java.util.concurrent.CountDownLatch(1)
            val txThread = Thread {
                try {
                    scope.begin()
                    try {
                        store.putString("txWritten", "v1")
                        store.remove("existing")
                        scope.setSuccessful()
                    } finally {
                        scope.end()
                    }
                } finally {
                    releaseAll.countDown()
                    txDone.countDown()
                }
            }
            txThread.isDaemon = true
            txThread.start()
            try {
                assertTrue(
                    "transaction thread deadlocked on writeLock held by blocked cache sync",
                    txDone.await(3, TimeUnit.SECONDS),
                )
            } finally {
                releaseAll.countDown()
            }
            txThread.join(3_000)
            store.invalidateCacheAndWait()
            assertEquals("v1", store.getString("txWritten"))
            assertNull(store.getString("existing"))
            assertEquals(listOf("txWritten", "existing"), events.toList())
        } finally {
            releaseAll.countDown()
            executor.shutdownNow()
        }
    }
}
