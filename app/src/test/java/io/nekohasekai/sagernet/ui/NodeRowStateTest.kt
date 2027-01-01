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
        val now = 10_000_000L
        val recent = now - 60_000L
        assertEquals(NodeTestLabel.LastOk(28, stale = false), NodeRowState.testLabel(1, 28, null, recent, now))
        assertEquals(NodeTestLabel.Untested, NodeRowState.testLabel(1, 0, null, recent, now))
        assertEquals(NodeTestLabel.Untested, NodeRowState.testLabel(0, 99, null, recent, now))
        assertEquals(NodeTestLabel.LastFailed("timeout", stale = false), NodeRowState.testLabel(2, 0, "timeout", recent, now))
        assertEquals(NodeTestLabel.LastFailed(null, stale = false), NodeRowState.testLabel(3, 0, " ", recent, now))
    }

    @Test fun resultsOlderThanThirtyMinutesOrUndatedAreStale() {
        val now = 10_000_000L
        // 30 分钟整仍算「上次测速」，超过才「已过期」。
        assertEquals(NodeTestLabel.LastOk(28, stale = false), NodeRowState.testLabel(1, 28, null, now - 1_800_000L, now))
        assertEquals(NodeTestLabel.LastOk(28, stale = true), NodeRowState.testLabel(1, 28, null, now - 1_800_001L, now))
        // v11 升级来的旧行没有时间（NULL）：时间未知，不当作新鲜结果。
        assertEquals(NodeTestLabel.LastOk(28, stale = true), NodeRowState.testLabel(1, 28, null, null, now))
        assertEquals(NodeTestLabel.LastFailed("timeout", stale = true), NodeRowState.testLabel(2, 0, "timeout", null, now))
        // 时钟回拨导致时间戳在未来：同样不可信。
        assertEquals(NodeTestLabel.LastOk(28, stale = true), NodeRowState.testLabel(1, 28, null, now + 120_000L, now))
    }
    // preview.6 复审 P3-3：页面停留时「已过期」要能在跨过 30 分钟边界后翻转，先算出边界时刻。
    @Test fun nextStaleAtIsTheFirstMillisecondAfterThirtyMinutes() {
        val now = 1_800_000_000_000L
        val testedAt = now - 30 * 60_000L + 5_000L
        val boundary = NodeRowState.nextStaleAt(testedAt, now)
        assertEquals(now + 5_001L, boundary)
        assertEquals(false, NodeRowState.isStale(testedAt, boundary!! - 1))
        assertEquals(true, NodeRowState.isStale(testedAt, boundary))
        // 边界整 30 分钟不算过期（既有语义）。
        assertEquals(false, NodeRowState.isStale(testedAt, testedAt + NodeRowState.STALE_AFTER_MS))
        // 无法预定：未知、未来、0 或负数时间本就立即显示为过期或无时间。
        assertEquals(null, NodeRowState.nextStaleAt(null, now))
        assertEquals(null, NodeRowState.nextStaleAt(now + 1, now))
        assertEquals(null, NodeRowState.nextStaleAt(0L, now))
        assertEquals(null, NodeRowState.nextStaleAt(-5L, now))
        // 已过期的旧结果：边界在过去，调用方据此只翻转一次。
        assertEquals(now - 60_000L + 1, NodeRowState.nextStaleAt(now - 31 * 60_000L, now))
    }
}
