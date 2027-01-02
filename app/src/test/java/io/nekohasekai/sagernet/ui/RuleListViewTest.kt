// @author 雾晚
package io.nekohasekai.sagernet.ui

import org.junit.Assert.*
import org.junit.Test

/** 批次 5：规则搜索只过滤显示，优先级保持完整列表位置，过滤中禁止改顺序。 */
class RuleListViewTest {
    private val rows = listOf(
        RuleListView.Row("广告拦截", "domain: geosite:category-ads", "屏蔽", enabled = true),
        RuleListView.Row("国内直连", "domain: geosite:cn", "直连", enabled = true),
        RuleListView.Row("Netflix", "domain: netflix.com", "代理", enabled = false),
    )

    @Test fun emptyQueryShowsAllInOriginalOrder() {
        assertEquals(listOf(0, 1, 2), RuleListView.visibleIndices("  ", rows))
        assertTrue(RuleListView.reorderAllowed(null))
    }

    @Test fun queryMatchesNameSummaryOrOutboundCaseInsensitivelyAndKeepsPriority() {
        assertEquals(listOf(2), RuleListView.visibleIndices("NETFLIX", rows))
        assertEquals(listOf(1), RuleListView.visibleIndices("直连", rows))
        assertEquals(listOf(0, 1), RuleListView.visibleIndices("geosite", rows))
        assertEquals(listOf(1), RuleListView.visibleIndices("geosite cn", rows))
        assertEquals(emptyList<Int>(), RuleListView.visibleIndices("nothing", rows))
        assertFalse(RuleListView.reorderAllowed("cn"))
    }

    @Test fun summaryCountsEnabledRules() {
        assertEquals(RuleListView.Summary(3, 2), RuleListView.summary(rows))
        assertEquals(RuleListView.Summary(0, 0), RuleListView.summary(emptyList()))
    }
    // preview.6 复审 P3-6：搜索小写化与默认 Locale 无关（土耳其语 I → ı 不得影响匹配）。
    @Test fun matchingIgnoresTurkishDefaultLocale() {
        val old = java.util.Locale.getDefault()
        try {
            java.util.Locale.setDefault(java.util.Locale("tr", "TR"))
            assertTrue(RuleListView.matches("ip", RuleListView.Row("IP 规则", "", "", true)))
            assertTrue(RuleListView.matches("dns-ip", RuleListView.Row("DNS-IP 规则", "", "", true)))
            assertTrue(RuleListView.matches("IP", RuleListView.Row("ip 规则", "", "", true)))
            assertEquals("ip", RuleListView.normalize(" IP "))
            assertEquals("ip", SearchText.lower("IP"))
            assertTrue(SearchText.nodeMatches(SearchText.lower("IP"), "JP-IPLC 01", "VLESS", "node.invalid:443"))
            assertTrue(SearchText.nodeMatches("vless", "node", "VLESS + XHTTP", "a:1"))
            assertTrue(SearchText.nodeMatches("invalid", "node", "VLESS", "NODE.INVALID:443"))
            assertTrue(SearchText.nodeMatches("", "node", "VLESS", "a:1"))
            assertFalse(SearchText.nodeMatches("trojan", "node", "VLESS", "a:1"))
        } finally {
            java.util.Locale.setDefault(old)
        }
    }
    // preview.6 复审 P3-7：过滤中撤销删除不能按全局下标 notifyItemInserted（与过滤后的 itemCount 不一致）。
    @Test fun undoWhileFilteredRefreshesTheWholeList() {
        assertEquals(RuleListView.UndoNotify.INSERT, RuleListView.undoNotifyMode(null))
        assertEquals(RuleListView.UndoNotify.INSERT, RuleListView.undoNotifyMode("   "))
        assertEquals(RuleListView.UndoNotify.DATASET_CHANGED, RuleListView.undoNotifyMode("cn"))
        assertEquals(RuleListView.UndoNotify.DATASET_CHANGED, RuleListView.undoNotifyMode(" 直连 "))
    }
}
