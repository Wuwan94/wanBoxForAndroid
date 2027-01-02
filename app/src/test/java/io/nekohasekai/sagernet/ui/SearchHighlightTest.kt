// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class SearchHighlightTest {
    @Test fun singleWordHitsAllOccurrences() {
        assertEquals(
            listOf(0..2, 8..10),
            SearchHighlight.highlightRanges("MTU and mtu again", "mtu"),
        )
    }

    @Test fun multipleWordsAreAllHighlighted() {
        assertEquals(
            listOf(0..1, 3..4, 6..7),
            SearchHighlight.highlightRanges("ab cd ab", "ab cd"),
        )
    }

    @Test fun caseInsensitiveWithLocaleRoot() {
        val previous = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("tr-TR"))
            // 土耳其语默认 locale 下 I 不应被当成 ı；Locale.ROOT 语义里 I 只匹配 I/i。
            assertEquals(listOf(0..0), SearchHighlight.highlightRanges("Istanbul", "i"))
            assertEquals(listOf(0..0), SearchHighlight.highlightRanges("istanbul", "I"))
            assertEquals(listOf(0..0), SearchHighlight.highlightRanges("Istanbul", "I"))
            assertTrue(SearchHighlight.highlightRanges("ıstanbul", "I").isEmpty())
        } finally {
            Locale.setDefault(previous)
        }
    }

    @Test fun overlappingAndAdjacentRangesMerge() {
        // query "ab b" 对 "abc"：ab=0..1 与 b=1..1 重叠 → 0..1。
        assertEquals(listOf(0..1), SearchHighlight.highlightRanges("abc", "ab b"))
        // 相邻区间（0..0 与 1..1）合并为 0..1。
        assertEquals(listOf(0..1), SearchHighlight.highlightRanges("ab", "a b"))
        // 重复词只算一次；相邻命中（0..1 与 2..3）合并。
        assertEquals(listOf(0..3), SearchHighlight.highlightRanges("abab", "ab ab"))
    }

    @Test fun noHitReturnsEmpty() {
        assertTrue(SearchHighlight.highlightRanges("MTU", "xyz").isEmpty())
        assertTrue(SearchHighlight.highlightRanges("", "mtu").isEmpty())
        assertTrue(SearchHighlight.highlightRanges("MTU", "mtuu").isEmpty())
    }

    @Test fun blankQueryReturnsEmpty() {
        assertTrue(SearchHighlight.highlightRanges("MTU", "").isEmpty())
        assertTrue(SearchHighlight.highlightRanges("MTU", "   ").isEmpty())
        assertTrue(SearchHighlight.highlightRanges("MTU", "\t\n").isEmpty())
    }

    @Test fun chineseSubstringIsHighlighted() {
        assertEquals(
            listOf(2..3),
            SearchHighlight.highlightRanges("启用日志诊断", "日志"),
        )
    }

    @Test fun extraWhitespaceInQueryIsIgnored() {
        assertEquals(
            listOf(0..2, 4..5),
            SearchHighlight.highlightRanges("MTU 日志", "  MTU   日志  "),
        )
    }

    @Test fun tokensTrimSplitAndDedupe() {
        assertEquals(listOf("ab", "cd"), SearchHighlight.tokens("  ab   cd ab "))
        assertTrue(SearchHighlight.tokens("   ").isEmpty())
    }

    @Test fun rangesAreSortedAndWithinTextBounds() {
        val text = "Logcat 日志 logcat LOG"
        val ranges = SearchHighlight.highlightRanges(text, "log logcat")
        assertEquals(ranges.sortedBy { it.first }, ranges)
        assertTrue(ranges.isNotEmpty())
        for (r in ranges) {
            assertTrue(r.first >= 0 && r.last < text.length && r.first <= r.last)
        }
        for (i in 1 until ranges.size) {
            assertTrue(ranges[i].first > ranges[i - 1].last + 1)
        }
    }
}
