// @author 雾晚
package io.nekohasekai.sagernet.database

import androidx.preference.PreferenceDataStore
import androidx.test.runner.AndroidJUnit4
import io.nekohasekai.sagernet.database.preference.OnPreferenceDataStoreChangeListener
import java.util.Collections
import moe.matsuri.nb4a.TempDatabase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith

/**
 * R11 integration on a real Room DB (TempDatabase / DataStore.profileCacheStore):
 * writing profileCacheStore inside a Room transaction must not deadlock on main/IO
 * executor hops, must not publish phantom cache/listeners on rollback, must publish
 * once per key after commit, and invalidateCacheAndWait inside tx is rejected fast.
 */
@RunWith(AndroidJUnit4::class)
class ProfileCacheTransactionInstrumentedTest {

    @Test(timeout = 20000)
    fun profileCacheStoreTransactionWriteRollbackAndCommitAreConsistent() {
        val store = DataStore.profileCacheStore
        val db = TempDatabase.roomDatabase()
        val key = "r11_profile_cache_probe_${System.nanoTime()}"
        val events = Collections.synchronizedList(mutableListOf<String>())
        val listener = object : OnPreferenceDataStoreChangeListener {
            override fun onPreferenceDataStoreChanged(store: PreferenceDataStore, changedKey: String) {
                if (changedKey == key) events.add(changedKey)
            }
        }
        store.registerChangeListener(listener)
        try {
            // 1) Rollback path: no phantom cache, no listener callback, no deadlock.
            val rollbackResult = runCatching {
                db.runInTransaction {
                    store.putString(key, "uncommitted")
                    assertEquals("uncommitted", store.getString(key, null))
                    throw IllegalStateException("intentional rollback")
                }
            }
            assertTrue("rollback must propagate IllegalStateException", rollbackResult.exceptionOrNull() is IllegalStateException)
            assertNull("rolled-back key must not leave phantom cache", store.getString(key, null))
            Thread.sleep(200) // give main thread a chance to post any (wrong) pending callbacks
            assertEquals("rolled-back write must not trigger listener", emptyList<String>(), events.toList())

            // 2) Commit path: two writes to same key coalesce to one listener after commit.
            db.runInTransaction {
                store.putString(key, "v1")
                store.putString(key, "v2")
                assertEquals("v2", store.getString(key, null))
                assertEquals("listeners must not fire before commit", emptyList<String>(), events.toList())
            }
            val deadline = System.currentTimeMillis() + 3000
            while (events.isEmpty() && System.currentTimeMillis() < deadline) {
                Thread.sleep(25)
            }
            Thread.sleep(100)
            assertEquals("v2", store.getString(key, null))
            assertEquals("committed write must notify exactly once per key", listOf(key), events.toList())

            // 3) invalidateCacheAndWait inside tx is rejected immediately without blocking.
            db.runInTransaction {
                try {
                    store.invalidateCacheAndWait()
                    fail("invalidateCacheAndWait inside transaction must throw IllegalStateException")
                } catch (_: IllegalStateException) {
                    // expected
                }
            }
        } finally {
            store.unregisterChangeListener(listener)
            store.remove(key)
        }
    }
}
