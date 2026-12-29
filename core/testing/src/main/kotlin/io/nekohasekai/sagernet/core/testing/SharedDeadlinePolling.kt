// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet.core.testing

/**
 * 一次等待的唯一截止时间。外层重试与内层采样都只读同一个 [deadlineAt]，
 * 内层用 [child] 继承剩余预算，不会各自重新获得完整预算。
 *
 * 适用边界：这是被测流程「愿意等待」的上限，不是实时保证。最后一次采样可能跨过截止时间，
 * 总耗时上限 = 预算 + 一次采样耗时（窗口枚举、主线程同步）；设备调度、GC 或模拟器卡顿
 * 只会让采样本身变慢，不会延长预算。
 */
class PollDeadline private constructor(
    private val clock: () -> Long,
    private val startedAt: Long,
    val budgetMs: Long,
) {
    constructor(clock: () -> Long, budgetMs: Long) : this(clock, clock(), budgetMs.coerceAtLeast(0))

    val deadlineAt: Long get() = startedAt + budgetMs

    fun remainingMs(): Long = (deadlineAt - clock()).coerceAtLeast(0)

    fun expired(): Boolean = clock() >= deadlineAt

    fun elapsedMs(): Long = clock() - startedAt

    /** 内层等待：至多 [maxBudgetMs]，且不超过外层剩余预算。 */
    fun child(maxBudgetMs: Long): PollDeadline {
        val now = clock()
        return PollDeadline(clock, now, minOf(maxBudgetMs, (deadlineAt - now).coerceAtLeast(0)))
    }
}

/** 单次非阻塞采样：看到了（可能不完整的）窗口，或没看到并给出原因。 */
sealed interface Sample<out T> {
    data class Seen<T>(val value: T) : Sample<T>
    data class Absent(val detail: String) : Sample<Nothing>
}

sealed interface PollOutcome<out T> {
    val samples: Int
    val elapsedMs: Long

    data class Satisfied<T>(val value: T, override val samples: Int, override val elapsedMs: Long) : PollOutcome<T>

    /** 超时：[lastSeen] 是最后一次真正看到的窗口，不会被之后的「未找到」覆盖。 */
    data class TimedOut<T>(
        val lastSeen: T?,
        val lastAbsent: String?,
        val budgetMs: Long,
        override val samples: Int,
        override val elapsedMs: Long,
    ) : PollOutcome<T> {
        fun describe(): String =
            "timed out after ${elapsedMs}ms (budget=${budgetMs}ms, samples=$samples); " +
                "lastSeen=${lastSeen ?: "none"}; lastAbsent=${lastAbsent ?: "none"}"
    }
}

/**
 * 在 [deadline] 内反复调用 [sample]，直到 [accept] 接受某次看到的值。至少采样一次；
 * 两次采样之间睡 [pauseMs]，但绝不睡过截止时间。
 */
fun <T> pollUntil(
    deadline: PollDeadline,
    pauseMs: Long,
    sleep: (Long) -> Unit,
    sample: () -> Sample<T>,
    accept: (T) -> Boolean,
): PollOutcome<T> {
    var lastSeen: T? = null
    var lastAbsent: String? = null
    var samples = 0
    while (true) {
        when (val current = sample()) {
            is Sample.Seen -> {
                samples++
                lastSeen = current.value
                if (accept(current.value)) return PollOutcome.Satisfied(current.value, samples, deadline.elapsedMs())
            }
            is Sample.Absent -> {
                samples++
                lastAbsent = current.detail
            }
        }
        val remaining = deadline.remainingMs()
        if (remaining <= 0) {
            return PollOutcome.TimedOut(lastSeen, lastAbsent, deadline.budgetMs, samples, deadline.elapsedMs())
        }
        sleep(minOf(pauseMs, remaining))
    }
}
