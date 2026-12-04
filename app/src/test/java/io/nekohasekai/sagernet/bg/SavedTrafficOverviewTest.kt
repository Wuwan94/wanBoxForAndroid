// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet.bg

import org.junit.Assert.*
import org.junit.Test

class SavedTrafficOverviewTest {
    @Test fun readsWindowsAndDatesWithoutSubstitutingMissingBytes() {
        val raw = """{"today":{"tx":17,"rx":39},"last7Days":{"tx":50,"rx":60},"last30Days":{"tx":70,"rx":80},"lifetime":{"tx":90,"rx":100},"dates":[{"date":"2026-12-04","bytes":{"tx":17,"rx":39}}]}"""
        val result = SavedTrafficOverview.parse(raw)
        assertEquals(SavedTrafficBytes(17, 39), result.today)
        assertEquals(SavedTrafficBytes(50, 60), result.last7Days)
        assertEquals(SavedTrafficBytes(70, 80), result.last30Days)
        assertEquals(SavedTrafficBytes(90, 100), result.lifetime)
        assertEquals(listOf(SavedTrafficDay("2026-12-04", SavedTrafficBytes(17,39))), result.dates)
        assertThrows(Exception::class.java) { SavedTrafficOverview.parse(raw.replace("\"rx\":39", "\"wrong\":39")) }
        assertThrows(Exception::class.java) { SavedTrafficOverview.parse(raw.replace("\"rx\":39", "\"rx\":-1")) }
    }

    @Test fun readsNodeAndAppBreakdownsWhenPresent() {
        val raw = """{"today":{"tx":1,"rx":2},"last7Days":{"tx":3,"rx":4},"last30Days":{"tx":5,"rx":6},"lifetime":{"tx":7,"rx":8},"dates":[],"nodes":[{"name":"node-a","bytes":{"tx":10,"rx":20}}],"apps":[{"name":"com.example.chat","bytes":{"tx":30,"rx":40}}]}"""
        val result = SavedTrafficOverview.parse(raw)
        assertEquals(listOf(SavedTrafficBreakdown("node-a", SavedTrafficBytes(10, 20))), result.nodes)
        assertEquals(listOf(SavedTrafficBreakdown("com.example.chat", SavedTrafficBytes(30, 40))), result.apps)
        assertThrows(Exception::class.java) { SavedTrafficOverview.parse(raw.replace("\"rx\":20", "\"rx\":-1")) }
    }
}
