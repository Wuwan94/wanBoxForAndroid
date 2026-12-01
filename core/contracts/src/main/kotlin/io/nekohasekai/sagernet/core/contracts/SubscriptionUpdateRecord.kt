// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet.core.contracts

/** 订阅组最近一次实际执行的更新结果（E）。 */
enum class SubscriptionUpdateOutcome { SUCCESS, PARTIAL, FAILED }

/** 一类安全原因（`[a-z_]{1,80}` 分类码）及其次数。 */
data class SubscriptionReasonCount(val code: String, val count: Int)

/**
 * 每组只保留一条。只含时间、计数与分类码：不含订阅文本、URL、凭据或异常消息。
 * [startedAtMillis] 用于判定同组请求的新旧，[finishedAtMillis] 用于展示。
 */
data class SubscriptionUpdateRecord(
    val groupId: Long,
    val startedAtMillis: Long,
    val finishedAtMillis: Long,
    val outcome: SubscriptionUpdateOutcome,
    val updated: Int,
    val failed: Int,
    val skipped: Int,
    val reasons: List<SubscriptionReasonCount>,
)

/** 一次更新尝试的终态，由适配层在真实刷新结束后报告。 */
sealed interface SubscriptionUpdateAttempt {
    val groupId: Long
    val startedAtMillis: Long

    /** 已提交：[updated]/[skipped] 只计真正提交或保留的节点，[failed] 为单节点失败，[reasons] 为逐条分类码。 */
    data class Completed(
        override val groupId: Long,
        override val startedAtMillis: Long,
        val finishedAtMillis: Long,
        val updated: Int,
        val failed: Int,
        val skipped: Int,
        val reasons: List<String>,
    ) : SubscriptionUpdateAttempt

    /** 整体失败，未提交任何节点。 */
    data class Failed(
        override val groupId: Long,
        override val startedAtMillis: Long,
        val finishedAtMillis: Long,
        val reason: String,
    ) : SubscriptionUpdateAttempt

    /** 被取消：不是一次有效结果。 */
    data class Cancelled(
        override val groupId: Long,
        override val startedAtMillis: Long,
    ) : SubscriptionUpdateAttempt
}

/** 每组最新结果的持久化。[update] 必须在一次原子读-改-写内调用 transform。 */
interface SubscriptionUpdateRecordStore {
    suspend fun read(groupId: Long): SubscriptionUpdateRecord?

    suspend fun update(
        groupId: Long,
        transform: (SubscriptionUpdateRecord?) -> SubscriptionUpdateRecord?,
    ): SubscriptionUpdateRecord?
}
