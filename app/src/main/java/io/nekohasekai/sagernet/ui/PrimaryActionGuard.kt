// @author 雾晚
package io.nekohasekai.sagernet.ui

/**
 * UI 全面重设计（批次 2）：概览主操作的防重复提交。
 *
 * 点按后在同一服务状态下 [windowMs] 内忽略再次点按；服务状态一变化（模块已响应）立即放行，
 * 窗口到期也放行——绝不形成无法恢复的假忙碌。真正的「进行中」由服务状态（启动中/停止中）表达。
 */
class PrimaryActionGuard(private val windowMs: Long = 5_000) {
    private var lockedState: Any? = null
    private var lockedUntil = Long.MIN_VALUE

    fun tryAcquire(nowMs: Long, state: Any): Boolean {
        if (nowMs < lockedUntil && lockedState == state) return false
        lockedState = state
        lockedUntil = nowMs + windowMs
        return true
    }

    fun reset() {
        lockedState = null
        lockedUntil = Long.MIN_VALUE
    }
}
