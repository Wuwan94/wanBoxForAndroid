// @author 雾晚
package io.nekohasekai.sagernet.group

import io.nekohasekai.sagernet.SubscriptionFilterMode
import io.nekohasekai.sagernet.fmt.AbstractBean

/**
 * Pure subscription filter + shrink-breaker policy so filter edge cases (F3) are
 * verifiable on plain JVM without touching network or Room.
 */
object SubscriptionFilterPolicy {

    data class Outcome(
        val nodes: List<AbstractBean>,
        val filterApplied: Boolean,
        val filteredOut: Int,
    )

    fun apply(nodes: List<AbstractBean>, filterMode: Int?, filterRegex: String?): Outcome {
        val mode = filterMode ?: SubscriptionFilterMode.DISABLED
        val raw = filterRegex.orEmpty()
        if (mode == SubscriptionFilterMode.DISABLED || raw.isBlank()) {
            return Outcome(nodes, filterApplied = false, filteredOut = 0)
        }
        val regex = try {
            raw.trim().toRegex(RegexOption.IGNORE_CASE)
        } catch (_: Exception) {
            throw SubscriptionUpdateException(SubscriptionFailureReason.INVALID_FILTER)
        }
        val kept = when (mode) {
            SubscriptionFilterMode.INCLUDE -> nodes.filter { regex.containsMatchIn(it.displayName()) }
            SubscriptionFilterMode.EXCLUDE -> nodes.filterNot { regex.containsMatchIn(it.displayName()) }
            else -> nodes
        }
        if (kept.isEmpty()) {
            throw SubscriptionUpdateException(SubscriptionFailureReason.NO_NODES)
        }
        return Outcome(kept, filterApplied = true, filteredOut = nodes.size - kept.size)
    }

    /** Shrink breaker is active only when filter did NOT run, so filtered shrink is never masked. */
    fun isShrunkTooMuch(filterApplied: Boolean, beforeCount: Int, afterCount: Int): Boolean =
        !filterApplied && beforeCount >= 10 && afterCount < beforeCount * 0.70
}
