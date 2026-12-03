package io.nekohasekai.sagernet.bg.proto

import org.junit.Assert.assertEquals
import org.junit.Test

class TrafficRateWindowTest {
    @Test fun windowsAreRelativeToNowAndKeepAllFourChannels() {
        val series = TrafficRateWindow()
        for (second in listOf(0L, 70L, 400L, 480L, 540L, 600L)) {
            series.add(second * 1000, TrafficRates(second, 2L, 3L, 4L))
        }
        assertEquals(listOf(540L, 600L), series.points(600_000, 1).map { it.rates.proxyUp })
        assertEquals(listOf(480L, 540L, 600L), series.points(600_000, 2).map { it.rates.proxyUp })
        assertEquals(listOf(400L, 480L, 540L, 600L), series.points(600_000, 5).map { it.rates.proxyUp })
        assertEquals(6, series.points(600_000, 10).size)
        assertEquals(TrafficRates(600L, 2L, 3L, 4L), series.points(600_000, 10).last().rates)
        assertEquals(emptyList<TimedTrafficRates>(), series.points(1_201_000, 10))
    }

    @Test fun boundedOneSecondBucketsPreferLatestAndIgnoreOlderSamples() {
        val series = TrafficRateWindow()
        series.add(60_100, TrafficRates(1, 0, 0, 0))
        series.add(60_900, TrafficRates(2, 0, 0, 0))
        series.add(60_800, TrafficRates(3, 0, 0, 0))
        assertEquals(listOf(TimedTrafficRates(60_900, TrafficRates(2, 0, 0, 0))), series.points(61_000, 1))
        for (index in 61L..700L) series.add(index * 1000, TrafficRates(0, 0, 0, 0))
        assertEquals(601, series.points(700_000, 10).size)
    }
}
