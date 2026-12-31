// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet.bg.proto

import io.nekohasekai.sagernet.database.ProxyEntity
import java.util.concurrent.ConcurrentHashMap

/**
 * In-memory TTL cache for URL latency results. Batch re-tests within the TTL
 * reuse the cached ping instead of re-probing, saving time and battery.
 * Single-node manual tests always probe fresh (and refresh the cache).
 *
 * Cold-start policy: freshness is process-local and intentionally not persisted.
 * After a restart hasFresh() is false, so autoselect starts unseeded and waits
 * for live measurements instead of trusting pre-restart pings.
 */
object UrlTestCache {
    private const val TTL_MS = 5 * 60_000L
    internal const val MAX_ENTRIES = 256
    internal data class Key(val profileId: Long, val link: String, val fingerprint: Int)
    private data class FreshKey(val profileId: Long, val fingerprint: Int)
    private val entries = ConcurrentHashMap<Key, Pair<Long, Int>>()
    // Secondary index for hasFresh(): FreshKey -> latest expiry timestamp in ms.
    private val freshIndex = ConcurrentHashMap<FreshKey, Long>()

    /** Config content fingerprint: ignores volatile counters and identity columns. */
    internal fun fingerprint(profile: ProxyEntity): Int = profile.copy(
        id = 0L, groupId = 0L, userOrder = 0L, tx = 0L, rx = 0L,
        status = 0, ping = 0, error = null, uuid = "",
        speedTestMode = "", speedTestDownloadBitsPerSecond = 0L, speedTestUploadBitsPerSecond = 0L,
        lastTestedAt = null,
    ).hashCode()

    private fun freshKey(profileId: Long, fingerprint: Int) = FreshKey(profileId, fingerprint)

    fun get(profileId: Long, link: String, fingerprint: Int, now: Long = System.currentTimeMillis()): Int? {
        val key = Key(profileId, link, fingerprint)
        val entry = entries[key] ?: return null
        if (now - entry.first > TTL_MS) {
            entries.remove(key, entry)
            pruneFresh(profileId, fingerprint, now)
            return null
        }
        return entry.second
    }

    fun put(profileId: Long, link: String, fingerprint: Int, ping: Int, now: Long = System.currentTimeMillis()) {
        if (ping <= 0) return
        val key = Key(profileId, link, fingerprint)
        entries[key] = now to ping
        freshIndex.merge(freshKey(profileId, fingerprint), now + TTL_MS, ::maxOf)
        if (entries.size > MAX_ENTRIES) evict(now)
    }

    fun hasFresh(profile: ProxyEntity, now: Long = System.currentTimeMillis()): Boolean {
        val fk = freshKey(profile.id, fingerprint(profile))
        val until = freshIndex[fk] ?: return false
        if (until < now) {
            freshIndex.remove(fk, until)
            return false
        }
        return entries.entries.any { (key, entry) ->
            key.profileId == fk.profileId && key.fingerprint == fk.fingerprint && now - entry.first <= TTL_MS
        }
    }

    fun invalidate(profileId: Long) {
        entries.keys.removeIf { it.profileId == profileId }
        freshIndex.keys.removeIf { it.profileId == profileId }
    }

    internal fun clearForTest() {
        entries.clear()
        freshIndex.clear()
    }

    internal fun sizeForTest(): Int = entries.size

    private fun pruneFresh(profileId: Long, fingerprint: Int, now: Long) {
        val fk = freshKey(profileId, fingerprint)
        val until = freshIndex[fk] ?: return
        if (until < now || entries.keys.none { it.profileId == profileId && it.fingerprint == fingerprint }) {
            freshIndex.remove(fk, until)
        }
    }

    private fun evict(now: Long) {
        // Drop expired entries first, then oldest entries until under the cap.
        entries.entries.removeIf { now - it.value.first > TTL_MS }
        if (entries.size <= MAX_ENTRIES) {
            rebuildIndex(now)
            return
        }
        entries.entries.sortedBy { it.value.first }
            .take(entries.size - MAX_ENTRIES)
            .forEach { (key, _) -> entries.remove(key) }
        rebuildIndex(now)
    }

    private fun rebuildIndex(now: Long) {
        freshIndex.clear()
        entries.forEach { (key, entry) ->
            if (now - entry.first <= TTL_MS) {
                freshIndex.merge(freshKey(key.profileId, key.fingerprint), entry.first + TTL_MS, ::maxOf)
            }
        }
    }
}
