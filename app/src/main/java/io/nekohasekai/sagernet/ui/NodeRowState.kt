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

/** 节点行上「上次测速」的展示归类；数据库只有结果没有时间戳，因此一律标为历史值。 */
sealed interface NodeTestLabel {
    data object Untested : NodeTestLabel
    data class LastOk(val ms: Int) : NodeTestLabel
    data class LastFailed(val reason: String?) : NodeTestLabel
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

    /** Room `ProxyEntity.status`：1 成功、2 错误、3 不可用、其余未测。 */
    fun testLabel(status: Int, ping: Int, error: String?): NodeTestLabel = when (status) {
        1 -> if (ping > 0) NodeTestLabel.LastOk(ping) else NodeTestLabel.Untested
        2, 3 -> NodeTestLabel.LastFailed(error?.takeIf { it.isNotBlank() })
        else -> NodeTestLabel.Untested
    }

    /** 切换结束后的结果：只有最新意图被模块确认才算成功。 */
    fun settle(target: Long, ok: Boolean, confirmedAfter: Long): ProfileSwitchState =
        if (ok && confirmedAfter == target) ProfileSwitchState.Idle
        else ProfileSwitchState.Failed(target, confirmedAfter)
}
