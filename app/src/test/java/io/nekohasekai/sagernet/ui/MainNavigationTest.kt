// @author 雾晚
package io.nekohasekai.sagernet.ui

import io.nekohasekai.sagernet.R
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * UI 全面重设计（批次 1）：主导航五个一级目的地与返回语义。
 * 旧目的地 id（nav_configuration / nav_group / nav_route 及设置下的二级页）必须继续可达且高亮正确的栏。
 */
class MainNavigationTest {
    @Test fun topLevelTabsAreOverviewNodesSubscriptionsRulesSettingsInThisOrder() {
        assertEquals(
            listOf(R.id.nav_dashboard, R.id.nav_nodes, R.id.nav_subscriptions, R.id.nav_rules, R.id.nav_settings),
            MainNavigation.tabs,
        )
    }

    @Test fun legacyDestinationsHighlightTheTabThatNowOwnsThem() {
        assertEquals(R.id.nav_nodes, MainNavigation.tabFor(R.id.nav_configuration))
        assertEquals(R.id.nav_subscriptions, MainNavigation.tabFor(R.id.nav_group))
        // 规则从设置二级提升为一级栏：旧 nav_route（出站引用弹窗、设置行仍在用）高亮「规则」。
        assertEquals(R.id.nav_rules, MainNavigation.tabFor(R.id.nav_route))
        listOf(R.id.nav_tools, R.id.nav_logcat, R.id.nav_docs, R.id.nav_about).forEach {
            assertEquals(R.id.nav_settings, MainNavigation.tabFor(it))
        }
        MainNavigation.tabs.forEach { assertEquals(it, MainNavigation.tabFor(it)) }
    }

    @Test fun rulesAliasesOpenTheSameScreen() {
        assertEquals(R.id.nav_route, MainNavigation.screenFor(R.id.nav_rules))
        assertEquals(R.id.nav_route, MainNavigation.screenFor(R.id.nav_route))
        assertEquals(R.id.nav_configuration, MainNavigation.screenFor(R.id.nav_nodes))
        assertEquals(R.id.nav_group, MainNavigation.screenFor(R.id.nav_subscriptions))
        assertEquals(R.id.nav_tools, MainNavigation.screenFor(R.id.nav_tools))
    }

    @Test fun backFromOverviewLeavesTheAppRunningInTheBackground() {
        assertEquals(MainNavigation.Back.ToBackground, MainNavigation.backFrom(R.id.nav_dashboard))
    }

    @Test fun backFromAnyOtherTopLevelTabReturnsToOverview() {
        listOf(R.id.nav_nodes, R.id.nav_subscriptions, R.id.nav_rules, R.id.nav_settings,
            R.id.nav_configuration, R.id.nav_group, R.id.nav_route).forEach {
            assertEquals(MainNavigation.Back.Navigate(R.id.nav_dashboard), MainNavigation.backFrom(it))
        }
    }

    @Test fun backFromAdvancedPagesUnderSettingsReturnsToSettings() {
        listOf(R.id.nav_tools, R.id.nav_logcat, R.id.nav_docs, R.id.nav_about).forEach {
            assertEquals(MainNavigation.Back.Navigate(R.id.nav_settings), MainNavigation.backFrom(it))
        }
    }

    @Test fun onlyTopLevelScreensHideTheToolbarBackArrow() {
        listOf(R.id.nav_dashboard, R.id.nav_configuration, R.id.nav_group, R.id.nav_route, R.id.nav_settings).forEach {
            assertEquals(true, MainNavigation.isTopLevelScreen(it))
        }
        listOf(R.id.nav_tools, R.id.nav_logcat, R.id.nav_docs, R.id.nav_about).forEach {
            assertEquals(false, MainNavigation.isTopLevelScreen(it))
        }
    }
}
