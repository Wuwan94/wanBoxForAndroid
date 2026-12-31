// @author 雾晚
package io.nekohasekai.sagernet.ui

import io.nekohasekai.sagernet.R

/**
 * UI 全面重设计（批次 1）：主导航的唯一映射表。
 *
 * - 一级栏：概览／节点／订阅／规则／设置（底栏或 ≥600dp 的导航轨共用）。
 * - 「屏幕 id」沿用旧目的地（nav_configuration / nav_group / nav_route），
 *   让深链、快捷开关、出站引用弹窗等既有调用方无需改动。
 * - 返回：概览 → 退到后台；其它一级 → 概览；设置下的高级页 → 设置。
 *
 * 纯 id 映射，不触碰 Fragment，便于 JVM 测试（[MainNavigationTest]）。
 */
internal object MainNavigation {
    val tabs: List<Int> = listOf(
        R.id.nav_dashboard, R.id.nav_nodes, R.id.nav_subscriptions, R.id.nav_rules, R.id.nav_settings,
    )

    sealed interface Back {
        object ToBackground : Back
        data class Navigate(val destination: Int) : Back
    }

    /** 该目的地在导航里高亮哪一栏。 */
    fun tabFor(destination: Int): Int = when (destination) {
        R.id.nav_dashboard -> R.id.nav_dashboard
        R.id.nav_nodes, R.id.nav_configuration -> R.id.nav_nodes
        R.id.nav_subscriptions, R.id.nav_group -> R.id.nav_subscriptions
        R.id.nav_rules, R.id.nav_route -> R.id.nav_rules
        else -> R.id.nav_settings
    }

    /** 栏 id 与旧目的地 id 归一成「屏幕 id」，同一屏幕只有一个 id。 */
    fun screenFor(destination: Int): Int = when (destination) {
        R.id.nav_nodes -> R.id.nav_configuration
        R.id.nav_subscriptions -> R.id.nav_group
        R.id.nav_rules -> R.id.nav_route
        else -> destination
    }

    fun isTopLevelScreen(destination: Int): Boolean =
        screenFor(destination) in setOf(
            R.id.nav_dashboard, R.id.nav_configuration, R.id.nav_group, R.id.nav_route, R.id.nav_settings,
        )

    fun backFrom(destination: Int): Back = when {
        tabFor(destination) == R.id.nav_dashboard -> Back.ToBackground
        isTopLevelScreen(destination) -> Back.Navigate(R.id.nav_dashboard)
        else -> Back.Navigate(R.id.nav_settings)
    }
}
