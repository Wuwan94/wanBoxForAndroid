// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet.bg.proto

internal data class TrafficRates(val proxyUp: Long, val proxyDown: Long, val directUp: Long, val directDown: Long)
internal data class TimedTrafficRates(
    val timeMs: Long,
    val rates: TrafficRates,
    val carrierChanged: Boolean = false,
)

/** In-memory graph history; callers provide monotonic elapsed times, not wall-clock dates. */
internal class TrafficRateWindow {
    private val samples = ArrayDeque<TimedTrafficRates>()

    private var lastCarrier: String? = null

    @Synchronized fun add(timeMs: Long, rates: TrafficRates, carrier: String? = null) {
        require(timeMs >= 0)
        val last = samples.lastOrNull()
        if (last != null && last.timeMs > timeMs) return
        var switched = false
        if (!carrier.isNullOrBlank()) {
            switched = lastCarrier != null && lastCarrier != carrier
            lastCarrier = carrier
        }
        if (last != null && last.timeMs / 1000 == timeMs / 1000) {
            switched = samples.removeLast().carrierChanged || switched
        }
        samples.addLast(TimedTrafficRates(timeMs, rates, switched))
        val oldest = timeMs - 600_000L
        while (samples.first().timeMs < oldest) samples.removeFirst()
    }

    @Synchronized fun clear() {
        samples.clear()
        lastCarrier = null
    }

    @Synchronized fun points(nowMs: Long, minutes: Int): List<TimedTrafficRates> {
        require(nowMs >= 0)
        require(minutes == 1 || minutes == 2 || minutes == 5 || minutes == 10)
        val oldest = nowMs - minutes * 60_000L
        return samples.filter { it.timeMs in oldest..nowMs }
    }
}
