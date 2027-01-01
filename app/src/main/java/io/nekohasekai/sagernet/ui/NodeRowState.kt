// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet.ui

/**
 * UI 全面重设计（批次 3）：节点切换的用户可见状态。
 *
 * 数据来源是 [io.nekohasekai.sagernet.bg.ProfileSelection] 的串行切换通道：
 * 点按只产生「切换中」，模块确认后才写 `DataStore.selectedProxy`；
 * 未确认或失败时保留原节点并显示「切换失败」，不提前标成已选择。
 */
sealed interface ProfileSwitchState {
    data object Idle : ProfileSwitchState
    data class Switching(val target: Long) : ProfileSwitchState
    /** [target] 未被模块确认；[kept] 是仍然生效的已确认节点（可能为 0）。 */
    data class Failed(val target: Long, val kept: Long) : ProfileSwitchState
}

enum class NodeSelectionMark { NONE, SELECTED, ACTIVE, SWITCHING, SWITCH_FAILED }

/**
 * 节点行上测速结果的展示归类。结果一律是历史值（「上次测速」）；
 * [stale] 为 true 表示超过 [NodeRowState.STALE_AFTER_MS] 或时间未知（v11 升级来的旧行、时钟回拨），显示「已过期」。
 */
sealed interface NodeTestLabel {
    data object Untested : NodeTestLabel
    data class LastOk(val ms: Int, val stale: Boolean) : NodeTestLabel
    data class LastFailed(val reason: String?, val stale: Boolean) : NodeTestLabel
}

object NodeRowState {
    /**
     * @param confirmedSelected 已由模块确认并持久化的选择（`DataStore.selectedProxy` 快照）。
     * @param currentProfile 模块确认正在使用的节点（`DataStore.currentProfile` 快照）。
     */
    fun mark(
        id: Long,
        confirmedSelected: Long,
        currentProfile: Long,
        connected: Boolean,
        switch: ProfileSwitchState,
    ): NodeSelectionMark {
        if (id <= 0L) return NodeSelectionMark.NONE
        if (switch is ProfileSwitchState.Switching && switch.target == id) return NodeSelectionMark.SWITCHING
        if (switch is ProfileSwitchState.Failed && switch.target == id && id != confirmedSelected) {
            return NodeSelectionMark.SWITCH_FAILED
        }
        if (id != confirmedSelected) return NodeSelectionMark.NONE
        return if (connected && currentProfile == id) NodeSelectionMark.ACTIVE else NodeSelectionMark.SELECTED
    }

    /** 测速结果超过 30 分钟视为「已过期」。 */
    const val STALE_AFTER_MS = 30 * 60_000L

    fun isStale(testedAt: Long?, now: Long): Boolean =
        testedAt == null || testedAt > now || now - testedAt > STALE_AFTER_MS

    /**
     * 该结果从何时起变为「已过期」：`testedAt + STALE_AFTER_MS + 1`（跨过这一毫秒后 [isStale] 为 true）。
     * [testedAt] 为 null、≤ 0 或晚于 [now] 时无法预定，返回 null（这些情况下 [isStale] 本就为 true 或无时间可言）。
     * 已过期的旧结果返回过去的时刻，调用方用「now ≥ 边界且该边界未渲染过」只翻转一次（preview.6 复审 P3-3）。
     */
    fun nextStaleAt(testedAt: Long?, now: Long): Long? =
        if (testedAt == null || testedAt <= 0L || testedAt > now) null else testedAt + STALE_AFTER_MS + 1

    /**
     * Room `ProxyEntity.status`：1 成功、2 错误、3 不可用、其余未测。
     * @param testedAt `ProxyEntity.lastTestedAt`，NULL 表示时间未知。
     */
    fun testLabel(status: Int, ping: Int, error: String?, testedAt: Long?, now: Long): NodeTestLabel = when (status) {
        1 -> if (ping > 0) NodeTestLabel.LastOk(ping, isStale(testedAt, now)) else NodeTestLabel.Untested
        2, 3 -> NodeTestLabel.LastFailed(error?.takeIf { it.isNotBlank() }, isStale(testedAt, now))
        else -> NodeTestLabel.Untested
    }

    /** 切换结束后的结果：只有最新意图被模块确认才算成功。 */
    fun settle(target: Long, ok: Boolean, confirmedAfter: Long): ProfileSwitchState =
        if (ok && confirmedAfter == target) ProfileSwitchState.Idle
        else ProfileSwitchState.Failed(target, confirmedAfter)
}
