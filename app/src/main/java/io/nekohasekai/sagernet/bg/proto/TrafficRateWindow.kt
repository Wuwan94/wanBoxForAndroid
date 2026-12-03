// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet.bg.proto

internal data class TrafficRates(val proxyUp: Long, val proxyDown: Long, val directUp: Long, val directDown: Long)
internal data class TimedTrafficRates(val timeMs: Long, val rates: TrafficRates)

/** In-memory graph history; callers provide monotonic elapsed times, not wall-clock dates. */
internal class TrafficRateWindow {
    private val samples = ArrayDeque<TimedTrafficRates>()

    @Synchronized fun add(timeMs: Long, rates: TrafficRates) {
        require(timeMs >= 0)
        val last = samples.lastOrNull()
        if (last != null) {
            if (last.timeMs > timeMs) return
            if (last.timeMs / 1000 == timeMs / 1000) samples.removeLast()
        }
        samples.addLast(TimedTrafficRates(timeMs, rates))
        val oldest = timeMs - 600_000L
        while (samples.first().timeMs < oldest) samples.removeFirst()
    }

    @Synchronized fun points(nowMs: Long, minutes: Int): List<TimedTrafficRates> {
        require(nowMs >= 0)
        require(minutes == 1 || minutes == 2 || minutes == 5 || minutes == 10)
        val oldest = nowMs - minutes * 60_000L
        return samples.filter { it.timeMs in oldest..nowMs }
    }
}
