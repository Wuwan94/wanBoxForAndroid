// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet.ui

import io.nekohasekai.sagernet.core.contracts.SubscriptionUpdateOutcome
import io.nekohasekai.sagernet.core.contracts.SubscriptionUpdateRecord
import java.util.Locale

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
 *
 * 规则（preview.6 复审 P2-3）：
 * - scheme 为空或含 `[A-Za-z0-9+.-]` 以外字符 → `•••`；scheme 一律小写输出。
 * - `content` → `content://•••`。
 * - `http`/`https` → 取 authority 中 `@` 之后的主机端口；只有它 [looksLikeHostPort] 时才露出
 *   （有用户信息／路径／查询／片段时末尾追加 `/•••`），否则 `scheme://•••`。
 * - 其余所有 scheme（vmess、vless、trojan、ss、ssr、tuic、hysteria、anytls、wireguard …）
 *   常把凭据整段编码在 payload 里，一律 `scheme://•••`，只露协议。
 */
object SubscriptionLinkMask {
    private const val DOTS = "•••"

    fun mask(link: String?): String? {
        val raw = link?.trim().orEmpty()
        if (raw.isEmpty()) return null
        val rawScheme = raw.substringBefore("://", missingDelimiterValue = "")
        if (rawScheme.isEmpty() || !rawScheme.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == '+' || it == '-' || it == '.' }) {
            return DOTS
        }
        val scheme = rawScheme.lowercase(Locale.ROOT)
        if (scheme != "http" && scheme != "https") return "$scheme://$DOTS"
        val afterScheme = raw.substringAfter("://")
        val authority = afterScheme.takeWhile { it != '/' && it != '?' && it != '#' }
        val hostPort = authority.substringAfterLast('@')
        if (!looksLikeHostPort(hostPort)) return "$scheme://$DOTS"
        val hasMore = afterScheme.length > authority.length || authority.contains('@')
        return if (hasMore) "$scheme://$hostPort/$DOTS" else "$scheme://$hostPort"
    }

    /** 主机或 `主机:端口`：长度 1..253，主机只含 `[A-Za-z0-9._~-]` 或方括号 IPv6，端口 1..65535 纯数字。 */
    internal fun looksLikeHostPort(hostPort: String): Boolean {
        if (hostPort.isEmpty() || hostPort.length > 253) return false
        val host: String
        val port: String?
        if (hostPort.startsWith('[')) {
            val end = hostPort.indexOf(']')
            if (end < 2) return false
            val inner = hostPort.substring(1, end)
            if (!inner.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' || it == ':' || it == '.' } || !inner.contains(':')) return false
            val rest = hostPort.substring(end + 1)
            if (rest.isNotEmpty() && !rest.startsWith(':')) return false
            host = hostPort.substring(0, end + 1)
            port = rest.takeIf { it.isNotEmpty() }?.substring(1)
        } else {
            if (hostPort.count { it == ':' } > 1) return false
            host = hostPort.substringBefore(':')
            port = if (hostPort.contains(':')) hostPort.substringAfter(':') else null
            if (host.isEmpty() || !host.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == '.' || it == '_' || it == '~' || it == '-' }) return false
        }
        if (host.isEmpty()) return false
        if (port != null) {
            if (port.isEmpty() || port.length > 5 || !port.all { it in '0'..'9' }) return false
            if (port.toInt() !in 1..65535) return false
        }
        return true
    }
}
