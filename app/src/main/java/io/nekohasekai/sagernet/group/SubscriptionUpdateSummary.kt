// @author 雾晚
package io.nekohasekai.sagernet.group

import io.nekohasekai.sagernet.core.contracts.SubscriptionUpdateOutcome
import io.nekohasekai.sagernet.core.contracts.SubscriptionUpdateRecord
import io.nekohasekai.sagernet.core.domain.SubscriptionUpdateRecords

/**
 * E：分组设置页「上次更新」摘要文本。纯 JVM：标签由界面从字符串资源传入，
 * 未翻译的分类回落到 unknown 的文案，绝不显示分类码以外的内容。
 */
object SubscriptionUpdateSummary {

    /** 每个分类都必须在 values / values-zh-rCN 里有 `subscription_reason_<code>`。 */
    val REASON_CODES = listOf(
        SubscriptionFailureReason.NETWORK_TIMEOUT,
        SubscriptionFailureReason.NETWORK_UNREACHABLE,
        SubscriptionFailureReason.TLS_ERROR,
        SubscriptionFailureReason.INSECURE_LINK,
        SubscriptionFailureReason.INVALID_LINK,
        SubscriptionFailureReason.NO_NODES,
        SubscriptionFailureReason.INVALID_FILTER,
        SubscriptionFailureReason.DATA_UPDATE_PENDING,
        SubscriptionFailureReason.SUBSCRIPTION_CHANGED,
        SubscriptionFailureReason.STORAGE_ERROR,
        SubscriptionFailureReason.PROXY_UNTRUSTED,
        SubscriptionFailureReason.HTTP_AUTH,
        SubscriptionFailureReason.HTTP_NOT_FOUND,
        SubscriptionFailureReason.HTTP_RATE_LIMITED,
        SubscriptionFailureReason.HTTP_SERVER,
        SubscriptionFailureReason.HTTP_CLIENT,
        SubscriptionFailureReason.HTTP_ERROR,
        SubscriptionFailureReason.RESPONSE_TOO_LARGE,
        SubscriptionFailureReason.NODE_PARSE_FAILED,
        SubscriptionFailureReason.DELETION_SKIPPED,
        SubscriptionFailureReason.UNKNOWN,
    )

    data class Labels(
        val notUpdated: String,
        val success: String,
        val partial: String,
        val failed: String,
        /** `%1$s` 时间，`%2$s` 结果 */
        val headline: String,
        /** `%1$d` 已更新，`%2$d` 失败，`%3$d` 跳过 */
        val counts: String,
        /** `%1$d` 原因类数 */
        val expandHint: String,
        /** `%1$s` 原因文案，`%2$d` 次数 */
        val reasonLine: String,
        val reasonText: Map<String, String>,
    )

    fun text(
        record: SubscriptionUpdateRecord?,
        expanded: Boolean,
        labels: Labels,
        formatTime: (Long) -> String,
    ): String {
        if (record == null) return labels.notUpdated
        val outcome = when (record.outcome) {
            SubscriptionUpdateOutcome.SUCCESS -> labels.success
            SubscriptionUpdateOutcome.PARTIAL -> labels.partial
            SubscriptionUpdateOutcome.FAILED -> labels.failed
        }
        val lines = mutableListOf(
            labels.headline.format(formatTime(record.finishedAtMillis), outcome),
            labels.counts.format(record.updated, record.failed, record.skipped),
        )
        val reasons = record.reasons.take(SubscriptionUpdateRecords.MAX_REASONS)
        if (reasons.isNotEmpty()) {
            if (expanded) {
                val unknown = labels.reasonText[SubscriptionFailureReason.UNKNOWN] ?: SubscriptionFailureReason.UNKNOWN
                reasons.forEach { reason ->
                    lines += labels.reasonLine.format(labels.reasonText[reason.code] ?: unknown, reason.count)
                }
            } else {
                lines += labels.expandHint.format(reasons.size)
            }
        }
        return lines.joinToString("\n")
    }
}
