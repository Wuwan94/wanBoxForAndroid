// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet.bg.proto

import io.nekohasekai.sagernet.database.ProxyEntity
import java.util.concurrent.ConcurrentHashMap

/**
 * In-memory TTL cache for URL latency results. Batch re-tests within the TTL
 * reuse the cached ping instead of re-probing, saving time and battery.
 * Single-node manual tests always probe fresh (and refresh the cache).
 */
object UrlTestCache {
    private const val TTL_MS = 5 * 60_000L
    internal data class Key(val profileId: Long, val link: String, val fingerprint: Int)
    private val entries = ConcurrentHashMap<Key, Pair<Long, Int>>()

    /** Config content fingerprint: ignores volatile counters and identity columns. */
    internal fun fingerprint(profile: ProxyEntity): Int = profile.copy(
        id = 0L, groupId = 0L, userOrder = 0L, tx = 0L, rx = 0L,
        status = 0, ping = 0, error = null, uuid = "",
        speedTestMode = "", speedTestDownloadBitsPerSecond = 0L, speedTestUploadBitsPerSecond = 0L,
    ).hashCode()

    fun get(profileId: Long, link: String, fingerprint: Int, now: Long = System.currentTimeMillis()): Int? {
        val key = Key(profileId, link, fingerprint)
        val entry = entries[key] ?: return null
        if (now - entry.first > TTL_MS) {
            entries.remove(key, entry)
            return null
        }
        return entry.second
    }

    fun put(profileId: Long, link: String, fingerprint: Int, ping: Int, now: Long = System.currentTimeMillis()) {
        if (ping > 0) entries[Key(profileId, link, fingerprint)] = now to ping
    }

    fun hasFresh(profile: ProxyEntity, now: Long = System.currentTimeMillis()): Boolean {
        val fp = fingerprint(profile)
        return entries.any { (key, entry) ->
            key.profileId == profile.id && key.fingerprint == fp && now - entry.first <= TTL_MS
        }
    }

    fun invalidate(profileId: Long) {
        entries.keys.removeIf { it.profileId == profileId }
    }
}
