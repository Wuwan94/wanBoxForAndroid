// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet.fmt.internal

import io.nekohasekai.sagernet.database.DataStore

/**
 * preview.9 复审 P1-4：策略组编辑页「自动择优」编辑项的表单模型。
 *
 * 空 selectionMode 沿用旧 strategy 生成路径；显式 latency / priority / fallback 时
 * ConfigBuilder 生成 autoselect 出站。countryFilter / countryMatchMode 目前没有任何
 * 配置生成或核心侧消费者，暴露出来只会是死设置，故不进入表单（字段与备份格式保持不变）。
 */
data class BalancerAutoSelectForm(
    val selectionMode: String,
    val balanceEnabled: Boolean,
    val balanceMode: String,
    val balanceIntervalSec: Int,
    val interruptOnSwitch: Boolean,
    val learnFromConnections: Boolean,
    val fallbackAutoRevert: Boolean,
    val fallbackMaxFails: Int,
) {
    fun normalized(): BalancerAutoSelectForm = copy(
        selectionMode = selectionMode.takeIf { it in MODES }.orEmpty(),
        balanceMode = balanceMode.takeIf { it == BalancerBean.BALANCE_PER_CONNECTION } ?: BalancerBean.BALANCE_TIMED_ROTATION,
        balanceIntervalSec = balanceIntervalSec.coerceIn(1, 3600),
        fallbackMaxFails = fallbackMaxFails.coerceIn(1, 20),
    )

    fun applyTo(bean: BalancerBean) {
        val form = normalized()
        bean.selectionMode = form.selectionMode
        bean.balanceEnabled = form.balanceEnabled
        bean.balanceMode = form.balanceMode
        bean.balanceIntervalSec = form.balanceIntervalSec
        bean.interruptOnSwitch = form.interruptOnSwitch
        bean.learnFromConnections = form.learnFromConnections
        bean.fallbackAutoRevert = form.fallbackAutoRevert
        bean.fallbackMaxFails = form.fallbackMaxFails
    }

    fun writeToDataStore() {
        val form = normalized()
        DataStore.balancerSelectionMode = form.selectionMode.ifEmpty { LEGACY_VALUE }
        DataStore.balancerBalanceEnabled = form.balanceEnabled
        DataStore.balancerBalanceMode = form.balanceMode
        DataStore.balancerBalanceIntervalSec = form.balanceIntervalSec
        DataStore.balancerInterruptOnSwitch = form.interruptOnSwitch
        DataStore.balancerLearnFromConnections = form.learnFromConnections
        DataStore.balancerFallbackAutoRevert = form.fallbackAutoRevert
        DataStore.balancerFallbackMaxFails = form.fallbackMaxFails
    }

    companion object {
        /** 菜单里「沿用旧策略」项的取值；归一化后即空 selectionMode。 */
        const val LEGACY_VALUE = "legacy"
        const val KEY_SELECTION_MODE = "balancerSelectionMode"
        const val KEY_BALANCE_ENABLED = "balancerBalanceEnabled"
        const val KEY_BALANCE_MODE = "balancerBalanceMode"
        const val KEY_BALANCE_INTERVAL = "balancerBalanceIntervalSec"
        const val KEY_INTERRUPT = "balancerInterruptOnSwitch"
        const val KEY_LEARN = "balancerLearnFromConnections"
        const val KEY_FALLBACK_AUTO_REVERT = "balancerFallbackAutoRevert"
        const val KEY_FALLBACK_MAX_FAILS = "balancerFallbackMaxFails"

        val ALL_KEYS = listOf(
            KEY_SELECTION_MODE, KEY_BALANCE_ENABLED, KEY_BALANCE_MODE, KEY_BALANCE_INTERVAL,
            KEY_INTERRUPT, KEY_LEARN, KEY_FALLBACK_AUTO_REVERT, KEY_FALLBACK_MAX_FAILS,
        )

        private val MODES = setOf(BalancerBean.SELECTION_LATENCY, BalancerBean.SELECTION_PRIORITY, BalancerBean.SELECTION_FALLBACK)

        fun of(bean: BalancerBean) = BalancerAutoSelectForm(
            selectionMode = bean.selectionMode.orEmpty(),
            balanceEnabled = bean.balanceEnabled,
            balanceMode = bean.balanceMode.orEmpty(),
            balanceIntervalSec = bean.balanceIntervalSec,
            interruptOnSwitch = bean.interruptOnSwitch,
            learnFromConnections = bean.learnFromConnections,
            fallbackAutoRevert = bean.fallbackAutoRevert,
            fallbackMaxFails = bean.fallbackMaxFails,
        ).normalized()

        fun fromDataStore() = BalancerAutoSelectForm(
            selectionMode = DataStore.balancerSelectionMode,
            balanceEnabled = DataStore.balancerBalanceEnabled,
            balanceMode = DataStore.balancerBalanceMode,
            balanceIntervalSec = DataStore.balancerBalanceIntervalSec,
            interruptOnSwitch = DataStore.balancerInterruptOnSwitch,
            learnFromConnections = DataStore.balancerLearnFromConnections,
            fallbackAutoRevert = DataStore.balancerFallbackAutoRevert,
            fallbackMaxFails = DataStore.balancerFallbackMaxFails,
        ).normalized()

        /** 各模式下可见的自动择优编辑项。fallback 强制关闭负载均衡（见 buildAutoSelectOutbound）。 */
        fun visibleKeys(selectionMode: String): Set<String> = when (selectionMode) {
            BalancerBean.SELECTION_LATENCY, BalancerBean.SELECTION_PRIORITY ->
                setOf(KEY_SELECTION_MODE, KEY_BALANCE_ENABLED, KEY_BALANCE_MODE, KEY_BALANCE_INTERVAL, KEY_INTERRUPT, KEY_LEARN)
            BalancerBean.SELECTION_FALLBACK ->
                setOf(KEY_SELECTION_MODE, KEY_INTERRUPT, KEY_LEARN, KEY_FALLBACK_AUTO_REVERT, KEY_FALLBACK_MAX_FAILS)
            else -> setOf(KEY_SELECTION_MODE)
        }

        /** 显式 autoselect 模式下旧 strategy 菜单不再参与配置生成，隐藏以免误导。 */
        fun legacyStrategyVisible(selectionMode: String): Boolean = selectionMode !in MODES
    }
}
