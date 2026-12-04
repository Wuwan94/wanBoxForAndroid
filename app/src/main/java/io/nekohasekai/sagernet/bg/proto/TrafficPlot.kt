// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet.bg.proto

internal enum class TrafficChannel(val rate: (TrafficRates) -> Long) {
    ProxyUp(TrafficRates::proxyUp), ProxyDown(TrafficRates::proxyDown),
    DirectUp(TrafficRates::directUp), DirectDown(TrafficRates::directDown),
}

internal data class TrafficPlotPoint(val timeMs: Long, val rate: Long)

/** Presentation data for confirmed samples. Missing intervals remain blank. */
internal class TrafficPlot private constructor(
    val maximum: Long,
    val switches: List<Long>,
    private val series: Map<TrafficChannel, List<List<TrafficPlotPoint>>>,
) {
    fun segments(channel: TrafficChannel): List<List<TrafficPlotPoint>> = series[channel].orEmpty()

    companion object {
        fun from(samples: List<TimedTrafficRates>, visible: Set<TrafficChannel>, gapMs: Long): TrafficPlot {
            require(gapMs > 0)
            val continuous = mutableListOf<MutableList<TimedTrafficRates>>()
            for (sample in samples) {
                val last = continuous.lastOrNull()?.lastOrNull()
                if (last == null || sample.timeMs - last.timeMs > gapMs) continuous.add(mutableListOf())
                continuous.last().add(sample)
            }
            val series = visible.associateWith { channel ->
                continuous.map { segment -> segment.map { TrafficPlotPoint(it.timeMs, channel.rate(it.rates).coerceAtLeast(0)) } }
            }
            val max = series.values.maxOfOrNull { segments -> segments.maxOfOrNull { it.maxOf(TrafficPlotPoint::rate) } ?: 0 } ?: 0
            return TrafficPlot(max, samples.filter(TimedTrafficRates::carrierChanged).map(TimedTrafficRates::timeMs), series)
        }
    }
}
