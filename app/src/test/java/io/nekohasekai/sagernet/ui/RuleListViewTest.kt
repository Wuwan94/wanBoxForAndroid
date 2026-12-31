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
}
