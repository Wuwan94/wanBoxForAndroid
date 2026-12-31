// @author 雾晚
package io.nekohasekai.sagernet.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/** 批次 3：节点行状态只以模块确认的选择为准，点按只显示「切换中」。 */
class NodeRowStateTest {
    private val idle = ProfileSwitchState.Idle

    @Test fun clickedNodeIsSwitchingNotSelectedUntilConfirmed() {
        val switching = ProfileSwitchState.Switching(target = 2)
        assertEquals(NodeSelectionMark.SWITCHING, NodeRowState.mark(2, confirmedSelected = 1, currentProfile = 1, connected = true, switch = switching))
        // 原节点在确认前仍是正在使用的节点
        assertEquals(NodeSelectionMark.ACTIVE, NodeRowState.mark(1, confirmedSelected = 1, currentProfile = 1, connected = true, switch = switching))
        assertEquals(NodeSelectionMark.NONE, NodeRowState.mark(3, 1, 1, true, switching))
    }

    @Test fun failedSwitchKeepsOriginalAndMarksTargetFailed() {
        val failed = NodeRowState.settle(target = 2, ok = false, confirmedAfter = 1)
        assertEquals(ProfileSwitchState.Failed(2, 1), failed)
        assertEquals(NodeSelectionMark.SWITCH_FAILED, NodeRowState.mark(2, 1, 1, true, failed))
        assertEquals(NodeSelectionMark.ACTIVE, NodeRowState.mark(1, 1, 1, true, failed))
    }

    @Test fun okWithoutPersistedTargetIsStillAFailure() {
        assertEquals(ProfileSwitchState.Failed(2, 1), NodeRowState.settle(target = 2, ok = true, confirmedAfter = 1))
        assertEquals(ProfileSwitchState.Idle, NodeRowState.settle(target = 2, ok = true, confirmedAfter = 2))
    }

    @Test fun confirmedSelectionIsActiveOnlyWhenModuleRunsIt() {
        assertEquals(NodeSelectionMark.ACTIVE, NodeRowState.mark(1, 1, 1, connected = true, switch = idle))
        assertEquals(NodeSelectionMark.SELECTED, NodeRowState.mark(1, 1, 1, connected = false, switch = idle))
        assertEquals(NodeSelectionMark.SELECTED, NodeRowState.mark(1, 1, currentProfile = 9, connected = true, switch = idle))
        assertEquals(NodeSelectionMark.NONE, NodeRowState.mark(0, 0, 0, true, idle))
    }

    @Test fun staleFailureDoesNotOverrideLaterConfirmedSelection() {
        // 失败后用户又通过别的入口选中了同一节点：已确认的选择优先
        val failed = ProfileSwitchState.Failed(2, 1)
        assertEquals(NodeSelectionMark.ACTIVE, NodeRowState.mark(2, confirmedSelected = 2, currentProfile = 2, connected = true, switch = failed))
    }

    @Test fun testResultsAreHistoricalAndNeverInvented() {
        assertEquals(NodeTestLabel.LastOk(28), NodeRowState.testLabel(1, 28, null))
        assertEquals(NodeTestLabel.Untested, NodeRowState.testLabel(1, 0, null))
        assertEquals(NodeTestLabel.Untested, NodeRowState.testLabel(0, 99, null))
        assertEquals(NodeTestLabel.LastFailed("timeout"), NodeRowState.testLabel(2, 0, "timeout"))
        assertEquals(NodeTestLabel.LastFailed(null), NodeRowState.testLabel(3, 0, " "))
    }
}
