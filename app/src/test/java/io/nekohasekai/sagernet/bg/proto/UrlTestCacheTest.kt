package io.nekohasekai.sagernet.bg.proto

import io.nekohasekai.sagernet.database.ProxyEntity
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UrlTestCacheTest {
    @After fun cleanup() = UrlTestCache.clearForTest()

    private fun entity(id: Long) = ProxyEntity(id = id, groupId = 1L)

    @Test fun cacheEvictsOldestBeyondLimit() {
        val now = 1_000_000L
        for (i in 1..UrlTestCache.MAX_ENTRIES) {
            UrlTestCache.put(i.toLong(), "link", 7, 20 + i, now + i)
        }
        assertEquals(UrlTestCache.MAX_ENTRIES, UrlTestCache.sizeForTest())
        UrlTestCache.put(9999L, "link", 7, 50, now + 10_000)
        assertEquals(UrlTestCache.MAX_ENTRIES, UrlTestCache.sizeForTest())
        assertEquals(null, UrlTestCache.get(1L, "link", 7, now + 10_001))
        assertEquals(50, UrlTestCache.get(9999L, "link", 7, now + 10_001))
    }

    @Test fun hasFreshIsIndexedAndExpires() {
        val now = 2_000_000L
        val profile = entity(42L)
        assertFalse(UrlTestCache.hasFresh(profile, now))
        UrlTestCache.put(42L, "link", UrlTestCache.fingerprint(profile), 30, now)
        assertTrue(UrlTestCache.hasFresh(profile, now + 1))
        assertFalse(UrlTestCache.hasFresh(profile, now + 5 * 60_000L + 1))
    }

    @Test fun testTimestampDoesNotChangeConfigFingerprint() {
        val untested = entity(9L)
        val tested = entity(9L).apply { status = 1; ping = 40; lastTestedAt = 123_456L }
        assertEquals(UrlTestCache.fingerprint(untested), UrlTestCache.fingerprint(tested))
    }

    @Test fun coldStartWithoutSeedsIsNotFresh() {
        UrlTestCache.clearForTest()
        assertFalse(UrlTestCache.hasFresh(entity(7L), 100L))
    }
}
