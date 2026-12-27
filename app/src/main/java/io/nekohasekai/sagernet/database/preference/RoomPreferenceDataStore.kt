// @author 雾晚
package io.nekohasekai.sagernet.database.preference

import android.os.Handler
import android.os.Looper
import androidx.preference.PreferenceDataStore
import androidx.room.InvalidationTracker
import androidx.room.RoomDatabase
import io.nekohasekai.sagernet.database.DatabaseThreads
import io.nekohasekai.sagernet.ktx.Logs
import java.util.concurrent.Callable
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutionException
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Preference store backed by Room with an in-memory read cache (L6 phase 1).
 *
 * Reads: after the IO warm-up snapshot lands, getters are served from a
 * [ConcurrentHashMap]; a miss falls back to one synchronous DAO query and
 * backfills the cache, so a getter can never observe a false "missing" while
 * warm-up is still running. Absent keys are never cached (no null values).
 *
 * Writes: rows are persisted synchronously on the calling thread before the
 * cache is updated. Editor rollback and the draft journal depend on this
 * write-then-read-via-DAO ordering. The read cache is the phase-1 performance
 * change; writes remain durable when the call returns. [reset] also waits for
 * persistence because its caller restarts the process immediately afterwards.
 *
 * Main thread (P2-12, no Room database allows main-thread queries): every
 * DAO call a main-thread caller needs (write, delete, cache-miss query) runs
 * on the persistence executor while the caller waits, then the cache is
 * updated and listeners fire on the caller, exactly as off the main thread.
 * Writes therefore stay durable (and visible to other processes and
 * direct-DAO readers) when the call returns; nothing is deferred, so a
 * process kill cannot drop an acknowledged write. The persistence executor
 * never waits for the main thread, so the hop cannot deadlock.
 *
 * Transaction consistency (R11): when running inside a transaction tracked by
 * [PreferenceTransactionScope] (or [database].inTransaction), DAO writes stay on
 * the transaction thread (never hop executors), getters read the DAO directly
 * instead of the shared cache, and neither cache nor change listeners publish
 * mid-transaction values. On commit, affected keys are evicted from the cache and
 * listeners fire once per changed key (reads then see committed values). On
 * rollback, affected keys are only evicted from the cache — no phantom cached
 * values and no spurious listener callbacks. [invalidateCacheAndWait] inside a
 * transaction throws [IllegalStateException] instead of blocking on a DB
 * connection the transaction already holds.
 *
 * Cross-process freshness: when the owning [RoomDatabase] is provided, an
 * [InvalidationTracker] observer (backed by Room's multi-instance
 * invalidation) enqueues a cache refresh whenever the table changes in any
 * process. Merges never overwrite a key that was mutated locally after the
 * snapshot was taken (per-key version guard), and never resurrect a key a
 * local write already removed.
 */
@Suppress("MemberVisibilityCanBePrivate", "unused")
open class RoomPreferenceDataStore(
    private val kvPairDao: KeyValuePair.Dao,
    private val database: RoomDatabase? = null,
    private val persistenceExecutor: ExecutorService = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "RoomPreferenceDataStore").apply { isDaemon = true }
    },
    private val isMainThread: () -> Boolean = DatabaseThreads::isMainThread,
    private val postToMain: (Runnable) -> Unit = ::postToMainLooper,
    private val txScope: PreferenceTransactionScope? = RoomTransactionTracker.forDatabase(database),
) : PreferenceDataStore() {

    private val cache = ConcurrentHashMap<String, KeyValuePair>()
    private val cacheLock = Any()
    // Serializes DAO write + cache publish across writers so two concurrent
    // puts/removes for the same key cannot leave the cache older than the DB.
    private val writeLock = Any()
    private val keyVersions = ConcurrentHashMap<String, Long>()

    private val onPersistenceThread = ThreadLocal<Boolean>()

    @Volatile
    private var storeGeneration = 0L

    @Volatile
    private var warmedUp = false

    init {
        // Capture at enqueue time so a task queued before reset() cannot resurrect cleared rows.
        val gen = storeGeneration
        enqueue { syncFromDatabase(warmUp = true, generation = gen) }
        database?.invalidationTracker?.addObserver(
            object : InvalidationTracker.Observer(TABLE) {
                override fun onInvalidated(tables: Set<String>) {
                    if (TABLE in tables) invalidateCache()
                }
            }
        )
    }

    /** True once the warm-up snapshot has been merged; before that, getters
     * may fall back to a synchronous query on a cache miss. */
    internal fun isWarmedUp(): Boolean = warmedUp

    /** Enqueues a re-read that reconciles the cache with the database, so
     * external writes/deletes (another process, a direct DAO writer, or a
     * backup restore that bypassed Room's invalidation) become visible. */
    fun invalidateCache() {
        if (isInRoomTx()) {
            // Never read the table mid-transaction from another thread; refresh after commit.
            if (txScope?.isInTransaction() == true) {
                txScope.deferKeyed("\u0000cache-sync", { invalidateCache() }, {})
            }
            return
        }
        // Capture at enqueue time so a task queued before reset() cannot resurrect cleared rows.
        val gen = storeGeneration
        enqueue { syncFromDatabase(warmUp = false, generation = gen) }
    }

    private fun isInRoomTx(): Boolean = txScope?.isInTransaction() == true || database?.inTransaction() == true

    private fun enqueue(task: () -> Unit) {
        persistenceExecutor.execute { markPersistence(task) }
    }

    private fun <T> markPersistence(task: () -> T): T {
        val previous = onPersistenceThread.get()
        onPersistenceThread.set(true)
        try {
            return task()
        } finally {
            onPersistenceThread.set(previous)
        }
    }

    /** Runs [task] on the persistence executor and waits; inline when already there. */
    private fun <T> onPersistence(task: () -> T): T {
        if (onPersistenceThread.get() == true) return task()
        return try {
            persistenceExecutor.submit(Callable { markPersistence(task) }).get()
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            throw e
        } catch (e: ExecutionException) {
            throw e.cause ?: e
        }
    }

    /** Main-thread callers hop to the persistence executor for DAO access. */
    private fun <T> dao(task: () -> T): T =
        if (onPersistenceThread.get() != true && isMainThread()) onPersistence(task) else task()

    /**
     * For direct-DAO writers that must publish their changes to cached readers before returning.
     * Must not be called on the persistence executor thread.
     */
    fun invalidateCacheAndWait() {
        check(!isInRoomTx()) {
            "invalidateCacheAndWait() must not be called inside a database transaction"
        }
        // Capture at enqueue time so a task queued before reset() cannot resurrect cleared rows.
        val gen = storeGeneration
        onPersistence { syncFromDatabase(warmUp = false, generation = gen) }
    }

    private fun syncFromDatabase(warmUp: Boolean, generation: Long): Unit = synchronized(writeLock) {
        val versionsAtStart = HashMap(keyVersions)
        val rows = try {
            kvPairDao.all()
        } catch (e: Exception) {
            Logs.w("Preference cache sync failed (${e.javaClass.simpleName})")
            return
        }
        synchronized(cacheLock) {
            if (generation != storeGeneration) return // reset() raced us; its state wins
            val seen = HashSet<String>(rows.size)
            for (row in rows) {
                seen += row.key
                if (keyVersions[row.key] == versionsAtStart[row.key]) {
                    cache[row.key] = snapshot(row)
                }
            }
            // Keys that vanished externally disappear locally too, unless a
            // local mutation touched them after the snapshot was taken.
            for (key in cache.keys) {
                if (key !in seen && keyVersions[key] == versionsAtStart[key]) {
                    cache.remove(key)
                }
            }
            if (warmUp) warmedUp = true
        }
    }

    private fun snapshot(pair: KeyValuePair): KeyValuePair = KeyValuePair(pair.key).also {
        it.valueType = pair.valueType
        it.value = pair.value.copyOf()
    }

    private fun bumpLocked(key: String) {
        keyVersions[key] = (keyVersions[key] ?: 0L) + 1L
    }

    private fun cachedPair(key: String): KeyValuePair? {
        // Inside a transaction, read our own uncommitted DAO state directly (never
        // serve pre-transaction cache and never cache uncommitted values). Must run
        // inline on the transaction thread — do not hop to persistenceExecutor.
        if (isInRoomTx()) return kvPairDao[key]?.let(::snapshot)
        cache[key]?.let { return snapshot(it) }
        // Miss (not warmed up yet, or a key written outside this store):
        // one synchronous query + backfill; absence is not cached.
        val row = dao { kvPairDao[key] } ?: return null
        synchronized(cacheLock) {
            if (!cache.containsKey(key)) {
                cache[key] = snapshot(row)
                bumpLocked(key)
            }
        }
        return snapshot(row)
    }

    fun getBoolean(key: String) = cachedPair(key)?.boolean
    fun getFloat(key: String) = cachedPair(key)?.float
    fun getInt(key: String) = cachedPair(key)?.long?.toInt()
    fun getLong(key: String) = cachedPair(key)?.long
    fun getString(key: String) = cachedPair(key)?.string
    fun getStringSet(key: String) = cachedPair(key)?.stringSet

    /**
     * Serializes writes with sync/reset on the persistence executor, except when
     * already inside a Room transaction on this same database: hopping to another
     * thread there would wait forever for the connection the transaction holds.
     * In that case the DAO call stays on the transaction thread and cache updates
     * use cacheLock/keyVersions so a racing snapshot cannot clobber them.
     */
    private fun <T> runWrite(task: () -> T): T {
        // Inside a Room transaction the caller already owns the database connection.
        // Waiting on writeLock here deadlocks on real SQLite (JournalMode.TRUNCATE):
        // the persistence executor can hold writeLock inside syncFromDatabase while
        // blocked in SQLiteConnectionPool waiting for the connection this transaction
        // holds. Transaction writes go straight to the DAO on this thread; cache and
        // listener publication is deferred to commit/rollback via txScope/cacheLock.
        if (isInRoomTx()) return task()
        if (onPersistenceThread.get() == true) return synchronized(writeLock) { task() }
        return onPersistence { synchronized(writeLock) { task() } }
    }

    private fun evictLocal(key: String) {
        synchronized(cacheLock) {
            cache.remove(key)
            bumpLocked(key)
        }
    }

    fun reset(): Int {
        if (txScope?.isInTransaction() == true) {
            val rows = runWrite { kvPairDao.reset() }
            txScope.deferReset(
                onCommit = {
                    synchronized(cacheLock) {
                        storeGeneration++
                        cache.clear()
                        keyVersions.clear()
                    }
                },
                onRollback = {
                    synchronized(cacheLock) {
                        storeGeneration++
                        cache.clear()
                        keyVersions.clear()
                    }
                },
            )
            return rows
        }
        // Wait for queued refreshes and the reset itself: the caller restarts
        // the process right after, so an async reset could be lost.
        return runWrite {
            synchronized(cacheLock) {
                storeGeneration++
                cache.clear()
                keyVersions.clear()
            }
            kvPairDao.reset()
        }
    }

    override fun getBoolean(key: String, defValue: Boolean) = getBoolean(key) ?: defValue
    override fun getFloat(key: String, defValue: Float) = getFloat(key) ?: defValue
    override fun getInt(key: String, defValue: Int) = getInt(key) ?: defValue
    override fun getLong(key: String, defValue: Long) = getLong(key) ?: defValue
    override fun getString(key: String, defValue: String?) = getString(key) ?: defValue
    override fun getStringSet(key: String, defValue: MutableSet<String>?) =
        getStringSet(key) ?: defValue

    fun putBoolean(key: String, value: Boolean?) =
        if (value == null) remove(key) else putBoolean(key, value)

    fun putFloat(key: String, value: Float?) =
        if (value == null) remove(key) else putFloat(key, value)

    fun putInt(key: String, value: Int?) =
        if (value == null) remove(key) else putLong(key, value.toLong())

    fun putLong(key: String, value: Long?) = if (value == null) remove(key) else putLong(key, value)

    private fun putPair(pair: KeyValuePair) {
        val scope = txScope
        if (scope != null && scope.isInTransaction()) {
            runWrite { kvPairDao.put(snapshot(pair)) }
            scope.deferKeyed(
                pair.key,
                onCommit = {
                    evictLocal(pair.key)
                    fireChangeListener(pair.key)
                },
                onRollback = { evictLocal(pair.key) },
            )
            return
        }
        if (isInRoomTx()) {
            // Untracked Room transaction fallback: never leave phantom cache values.
            runWrite { kvPairDao.put(snapshot(pair)) }
            evictLocal(pair.key)
            return
        }
        runWrite {
            kvPairDao.put(snapshot(pair))
            synchronized(cacheLock) {
                cache[pair.key] = snapshot(pair)
                bumpLocked(pair.key)
            }
        }
        fireChangeListener(pair.key)
    }

    override fun putBoolean(key: String, value: Boolean) {
        putPair(KeyValuePair(key).put(value))
    }

    override fun putFloat(key: String, value: Float) {
        putPair(KeyValuePair(key).put(value))
    }

    override fun putInt(key: String, value: Int) {
        putPair(KeyValuePair(key).put(value.toLong()))
    }

    override fun putLong(key: String, value: Long) {
        putPair(KeyValuePair(key).put(value))
    }

    override fun putString(key: String, value: String?) = if (value == null) remove(key) else {
        putPair(KeyValuePair(key).put(value))
    }

    override fun putStringSet(key: String, values: MutableSet<String>?) =
        if (values == null) remove(key) else {
            putPair(KeyValuePair(key).put(values))
        }

    fun remove(key: String) {
        val scope = txScope
        if (scope != null && scope.isInTransaction()) {
            runWrite { kvPairDao.delete(key) }
            scope.deferKeyed(
                key,
                onCommit = {
                    evictLocal(key)
                    fireChangeListener(key)
                },
                onRollback = { evictLocal(key) },
            )
            return
        }
        if (isInRoomTx()) {
            runWrite { kvPairDao.delete(key) }
            evictLocal(key)
            return
        }
        runWrite {
            kvPairDao.delete(key)
            synchronized(cacheLock) {
                cache.remove(key)
                bumpLocked(key)
            }
        }
        fireChangeListener(key)
    }

    private val listeners = HashSet<OnPreferenceDataStoreChangeListener>()
    /** Callbacks touch UI: run inline on the main thread, otherwise post there (P2-15). */
    private fun fireChangeListener(key: String) {
        if (synchronized(listeners) { listeners.isEmpty() }) return
        if (isMainThread()) dispatchChange(key) else postToMain(Runnable { dispatchChange(key) })
    }

    private fun dispatchChange(key: String) {
        // Snapshot at dispatch time: a listener unregistered before the post runs is skipped.
        val listeners = synchronized(listeners) {
            listeners.toList()
        }
        for (listener in listeners) {
            try {
                listener.onPreferenceDataStoreChanged(this, key)
            } catch (e: Exception) {
                // One faulty listener must not starve the others or fail the write.
                Logs.w("Preference listener failed for $key (${e.javaClass.simpleName})")
            }
        }
    }

    fun registerChangeListener(listener: OnPreferenceDataStoreChangeListener) {
        synchronized(listeners) {
            listeners.add(listener)
        }
    }

    fun unregisterChangeListener(listener: OnPreferenceDataStoreChangeListener) {
        synchronized(listeners) {
            listeners.remove(listener)
        }
    }

    private companion object {
        const val TABLE = "KeyValuePair"

        val mainHandler by lazy { Handler(Looper.getMainLooper()) }

        fun isMainLooper(): Boolean = Looper.myLooper() == Looper.getMainLooper()

        fun postToMainLooper(runnable: Runnable) {
            mainHandler.post(runnable)
        }
    }
}
