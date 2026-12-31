// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet.ui

import io.nekohasekai.sagernet.core.contracts.SubscriptionUpdateOutcome
import io.nekohasekai.sagernet.core.contracts.SubscriptionUpdateRecord

/**
 * UI 全面重设计批次 4：订阅行「上次更新结果」。
 *
 * 数据只来自 `SubscriptionUpdateHistory` 已持久化的最近一次结果（时间、计数、分类码，
 * 不含 URL／凭据／异常原文）。整体失败时更新器不提交任何节点，因此行上明确写
 * 「已保留现有 N 个节点」；成功不加额外行，避免噪音。
 */
sealed interface SubscriptionRowResult {
    data object None : SubscriptionRowResult
    data object Updating : SubscriptionRowResult
    data class Failed(val reasonCode: String?, val keptNodes: Long) : SubscriptionRowResult
    data class Partial(val failed: Int, val reasonCode: String?) : SubscriptionRowResult
}

object SubscriptionRowStatus {
    fun resolve(record: SubscriptionUpdateRecord?, updating: Boolean, nodeCount: Long): SubscriptionRowResult = when {
        updating -> SubscriptionRowResult.Updating
        record == null -> SubscriptionRowResult.None
        record.outcome == SubscriptionUpdateOutcome.FAILED ->
            SubscriptionRowResult.Failed(record.reasons.firstOrNull()?.code, nodeCount.coerceAtLeast(0))
        record.outcome == SubscriptionUpdateOutcome.PARTIAL ->
            SubscriptionRowResult.Partial(record.failed, record.reasons.firstOrNull()?.code)
        else -> SubscriptionRowResult.None
    }
}

/**
 * 订阅链接默认掩码：只露出协议与主机，去掉用户信息、端口外的路径、查询与片段（token 常在这里）。
 * 解析不了时整体掩码，绝不回退显示原文。
 */
object SubscriptionLinkMask {
    private const val DOTS = "•••"

    fun mask(link: String?): String? {
        val raw = link?.trim().orEmpty()
        if (raw.isEmpty()) return null
        val scheme = raw.substringBefore("://", missingDelimiterValue = "")
        if (scheme.isEmpty() || !scheme.all { it.isLetterOrDigit() || it == '+' || it == '-' || it == '.' }) return DOTS
        if (scheme.equals("content", ignoreCase = true)) return "content://$DOTS"
        val afterScheme = raw.substringAfter("://")
        val authority = afterScheme.takeWhile { it != '/' && it != '?' && it != '#' }
        val hostPort = authority.substringAfterLast('@')
        if (hostPort.isEmpty()) return "$scheme://$DOTS"
        val hasMore = afterScheme.length > authority.length || authority.contains('@')
        return if (hasMore) "$scheme://$hostPort/$DOTS" else "$scheme://$hostPort"
    }
}
