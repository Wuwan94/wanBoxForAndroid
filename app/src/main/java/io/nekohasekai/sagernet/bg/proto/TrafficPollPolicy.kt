// @author 雾晚
package io.nekohasekai.sagernet.bg.proto

import kotlinx.coroutines.delay

/** Sampling only: never throttles the core or changes service ownership. @author 雾晚 */
internal object TrafficPollPolicy {
    suspend fun ready(initialized: Boolean, foreground: Boolean, foregroundIntervalMs: Long): Boolean {
        if (initialized) return true
        // A missing box must suspend, including cancellation, instead of occupying a worker in a busy loop.
        delay(if (foreground) foregroundIntervalMs.coerceAtLeast(1000L) else 3000L)
        return false
    }

    fun intervalMs(foreground: Boolean, interactive: Boolean, notification: Boolean,
                   foregroundIntervalMs: Long): Long = when {
        foreground -> foregroundIntervalMs.coerceAtLeast(1L)
        !interactive -> 30000L
        notification -> 6000L
        else -> 15000L
    }
}
