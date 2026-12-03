// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet.bg.proto

import org.junit.Assert.assertEquals
import org.junit.Test

class TrafficPlotTest {
    @Test fun onlyVisibleChannelsDriveTheScaleAndGapsAreNotBridged() {
        val history = listOf(
            TimedTrafficRates(15_000, TrafficRates(20, 10, 800, 5)),
            TimedTrafficRates(17_000, TrafficRates(30, 16, 600, 7)),
            TimedTrafficRates(38_000, TrafficRates(12, 11, 700, 6), carrierChanged = true),
        )
        val plot = TrafficPlot.from(history, setOf(TrafficChannel.ProxyUp), gapMs = 5_000)
        assertEquals(30L, plot.maximum)
        assertEquals(listOf(38_000L), plot.switches)
        assertEquals(listOf(listOf(20L, 30L), listOf(12L)), plot.segments(TrafficChannel.ProxyUp).map { segment -> segment.map { it.rate } })
        assertEquals(emptyList<List<TrafficPlotPoint>>(), plot.segments(TrafficChannel.DirectUp))
    }
}
