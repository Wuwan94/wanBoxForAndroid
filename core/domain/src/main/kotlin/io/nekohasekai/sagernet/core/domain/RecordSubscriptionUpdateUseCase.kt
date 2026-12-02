// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet.core.domain

import io.nekohasekai.sagernet.core.contracts.SubscriptionReasonCount
import io.nekohasekai.sagernet.core.contracts.SubscriptionUpdateAttempt
import io.nekohasekai.sagernet.core.contracts.SubscriptionUpdateOutcome
import io.nekohasekai.sagernet.core.contracts.SubscriptionUpdateRecord
import io.nekohasekai.sagernet.core.contracts.SubscriptionUpdateRecordStore

/**
 * E：把一次订阅更新尝试折叠成该组的「上次更新」记录。
 *
 * - 取消不是有效结果：不写入，返回原记录。
 * - 同组以开始时间判新旧：开始更早的请求较晚结束时不覆盖已存结果。
 * - 原因只保留安全分类码，按次数聚合、从多到少，最多 [MAX_REASONS] 条。
 * 判定在 [SubscriptionUpdateRecordStore.update] 的原子读-改-写里执行，跨进程也不会交错。
 *
 * L2：[groupExists] 为假时直接返回 null 且不访问存储——更新在组被删除后才
 * 完成时，不得把已删组的历史键写回（孤儿键）；默认 `{ true }` 保持旧行为。
 */
class RecordSubscriptionUpdateUseCase(
    private val store: SubscriptionUpdateRecordStore,
    private val groupExists: suspend (Long) -> Boolean = { true },
) {

    suspend operator fun invoke(attempt: SubscriptionUpdateAttempt): SubscriptionUpdateRecord? {
        if (!groupExists(attempt.groupId)) return null
        val incoming = SubscriptionUpdateRecords.fromAttempt(attempt)
            ?: return store.read(attempt.groupId)
        return store.update(attempt.groupId) { current -> SubscriptionUpdateRecords.newer(current, incoming) }
    }
}

object SubscriptionUpdateRecords {
    const val MAX_REASONS = 10
    const val UNKNOWN = "unknown"
    private val safeCode = Regex("[a-z_]{1,80}")

    fun isSafeCode(code: String): Boolean = safeCode.matches(code)

    fun fromAttempt(attempt: SubscriptionUpdateAttempt): SubscriptionUpdateRecord? = when (attempt) {
        is SubscriptionUpdateAttempt.Cancelled -> null
        is SubscriptionUpdateAttempt.Failed -> SubscriptionUpdateRecord(
            attempt.groupId, attempt.startedAtMillis, attempt.finishedAtMillis,
            SubscriptionUpdateOutcome.FAILED, 0, 0, 0, aggregate(listOf(attempt.reason)),
        )
        is SubscriptionUpdateAttempt.Completed -> {
            val updated = attempt.updated.coerceAtLeast(0)
            val failed = attempt.failed.coerceAtLeast(0)
            val skipped = attempt.skipped.coerceAtLeast(0)
            val outcome = when {
                failed == 0 -> SubscriptionUpdateOutcome.SUCCESS
                updated + skipped > 0 -> SubscriptionUpdateOutcome.PARTIAL
                else -> SubscriptionUpdateOutcome.FAILED
            }
            SubscriptionUpdateRecord(
                attempt.groupId, attempt.startedAtMillis, attempt.finishedAtMillis,
                outcome, updated, failed, skipped, aggregate(attempt.reasons),
            )
        }
    }

    /** 返回应保存的记录；null 表示保留 [current]。 */
    fun newer(current: SubscriptionUpdateRecord?, incoming: SubscriptionUpdateRecord): SubscriptionUpdateRecord? =
        if (current == null || incoming.startedAtMillis >= current.startedAtMillis) incoming else null

    private fun aggregate(codes: List<String>): List<SubscriptionReasonCount> {
        val counts = LinkedHashMap<String, Int>()
        for (code in codes) {
            val safe = if (isSafeCode(code)) code else UNKNOWN
            counts[safe] = (counts[safe] ?: 0) + 1
        }
        return counts.entries
            .sortedByDescending { it.value } // stable: ties keep first-seen order
            .take(MAX_REASONS)
            .map { SubscriptionReasonCount(it.key, it.value) }
    }
}

/**
 * 紧凑文本编码：`v1|组|开始|结束|结果|更新|失败|跳过|码:次,码:次`。
 * 只含数字与分类码；任何字段不合法都解码为 null（界面显示「未更新」）。
 */
object SubscriptionUpdateRecordCodec {
    private const val VERSION = "v1"

    fun encode(record: SubscriptionUpdateRecord): String = listOf(
        VERSION,
        record.groupId.toString(),
        record.startedAtMillis.toString(),
        record.finishedAtMillis.toString(),
        record.outcome.name.lowercase(),
        record.updated.toString(),
        record.failed.toString(),
        record.skipped.toString(),
        record.reasons.joinToString(",") { "${it.code}:${it.count}" },
    ).joinToString("|")

    fun decode(text: String?): SubscriptionUpdateRecord? {
        val parts = text?.split('|') ?: return null
        if (parts.size != 9 || parts[0] != VERSION) return null
        val outcome = SubscriptionUpdateOutcome.values().firstOrNull { it.name.lowercase() == parts[4] } ?: return null
        val reasons = if (parts[8].isEmpty()) emptyList() else parts[8].split(',').map { entry ->
            val code = entry.substringBeforeLast(':', "")
            val count = entry.substringAfterLast(':', "").toIntOrNull()
            if (!SubscriptionUpdateRecords.isSafeCode(code) || count == null || count < 1) return null
            SubscriptionReasonCount(code, count)
        }
        if (reasons.size > SubscriptionUpdateRecords.MAX_REASONS) return null
        val counts = parts.subList(5, 8).map { it.toIntOrNull()?.takeIf { value -> value >= 0 } ?: return null }
        return SubscriptionUpdateRecord(
            groupId = parts[1].toLongOrNull() ?: return null,
            startedAtMillis = parts[2].toLongOrNull() ?: return null,
            finishedAtMillis = parts[3].toLongOrNull() ?: return null,
            outcome = outcome,
            updated = counts[0],
            failed = counts[1],
            skipped = counts[2],
            reasons = reasons,
        )
    }
}
