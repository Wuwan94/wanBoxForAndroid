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
}
