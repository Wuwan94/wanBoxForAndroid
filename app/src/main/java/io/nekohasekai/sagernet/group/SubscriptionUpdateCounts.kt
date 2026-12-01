// @author 雾晚
package io.nekohasekai.sagernet.group

import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext

/**
 * E：一次订阅更新在事务提交后的计数。
 * 已更新 = 新增 + 变更/重排 + 删除；跳过 = 未变化 + 去重 + 被过滤 + 熔断保留未删；
 * 失败 = 单节点解析失败。[reasons] 为逐条安全分类码。
 */
data class SubscriptionUpdateCounts(
    val updated: Int,
    val failed: Int,
    val skipped: Int,
    val reasons: List<String>,
) {
    companion object {
        fun of(
            inserted: Int,
            changed: Int,
            deleted: Int,
            unchanged: Int,
            duplicates: Int,
            filteredOut: Int,
            deletionSkipped: Int,
            parseFailures: Int,
        ): SubscriptionUpdateCounts = SubscriptionUpdateCounts(
            updated = inserted + changed + deleted,
            failed = parseFailures,
            skipped = unchanged + duplicates + filteredOut + deletionSkipped,
            reasons = List(parseFailures) { SubscriptionFailureReason.NODE_PARSE_FAILED } +
                (if (deletionSkipped > 0) listOf(SubscriptionFailureReason.DELETION_SKIPPED) else emptyList()),
        )
    }
}

/**
 * 订阅刷新期间放进协程上下文的单节点解析失败计数。手动导入不安装它，
 * 因而不受影响；解析器只在某个解析策略最终被采用时 [commit] 该策略的失败数。
 */
class SubscriptionParseFailures : AbstractCoroutineContextElement(Key) {
    companion object Key : CoroutineContext.Key<SubscriptionParseFailures>

    @Volatile
    var count = 0
        private set

    @Synchronized
    fun commit(failures: Int) {
        if (failures > 0) count += failures
    }
}
