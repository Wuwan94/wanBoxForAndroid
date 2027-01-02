// @author 雾晚
package io.nekohasekai.sagernet.ui

import io.nekohasekai.sagernet.bg.BaseService.State
import io.nekohasekai.sagernet.ui.OverviewStatus.Action
import io.nekohasekai.sagernet.ui.OverviewStatus.Reason
import io.nekohasekai.sagernet.ui.OverviewStatus.Tone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * UI 全面重设计（批次 2）：概览状态机。以服务状态与模块上报为准，归约成一个展示状态与一个主操作。
 * 覆盖工作词要求：未安装、版本不配套、未授权、已停止、启动中、运行中、停止中、异常、断连与恢复。
 */
class OverviewStatusTest {
    private fun resolve(
        state: State,
        phase: String = "",
        health: String = "",
        error: String = "",
        lastReason: String = "",
        commFailures: Int = 0,
    ) = OverviewStatus.resolve(OverviewStatus.Input(state, phase, health, error, lastReason, commFailures))

    @Test fun stoppedServiceOffersConnect() {
        listOf(State.Idle, State.Stopped).forEach {
            val s = resolve(it)
            assertEquals(Reason.STOPPED, s.reason); assertEquals(Tone.STOPPED, s.tone); assertEquals(Action.CONNECT, s.action)
        }
    }

    @Test fun startingAndStoppingAreBusyAndCannotBeTappedAgain() {
        assertEquals(Reason.CONNECTING, resolve(State.Connecting).reason)
        assertEquals(Reason.STOPPING, resolve(State.Stopping).reason)
        listOf(State.Connecting, State.Stopping).forEach {
            val s = resolve(it)
            assertEquals(Tone.BUSY, s.tone); assertEquals(Action.NONE, s.action); assertFalse(s.actionEnabled)
        }
    }

    @Test fun runningServiceOffersDisconnect() {
        val s = resolve(State.Connected, phase = "running", health = "ok")
        assertEquals(Reason.CONNECTED, s.reason); assertEquals(Tone.RUNNING, s.tone); assertEquals(Action.DISCONNECT, s.action)
        assertFalse(s.showFailover)
    }

    @Test fun suspendedServiceOffersResume() {
        val s = resolve(State.Suspended)
        assertEquals(Reason.SUSPENDED, s.reason); assertEquals(Tone.STOPPED, s.tone); assertEquals(Action.RESUME, s.action)
    }

    @Test fun missingRootIsNamedAndRetryable() {
        val s = resolve(State.Stopped, phase = "failed", error = "root_required")
        assertEquals(Reason.ROOT_DENIED, s.reason); assertEquals(Tone.ERROR, s.tone); assertEquals(Action.RETRY, s.action)
        assertEquals("root_required", s.errorCode)
    }

    @Test fun missingOrDisabledModuleIsNamed() {
        val s = resolve(State.Stopped, phase = "failed", lastReason = "module_disabled_or_missing")
        assertEquals(Reason.MODULE_MISSING, s.reason); assertEquals(Action.RETRY, s.action)
    }

    @Test fun apkModuleMismatchIsNamedForEveryMismatchCode() {
        listOf("module_bundle_mismatch", "module_protocol_mismatch", "package_bundle_metadata_missing",
            "package_version_mismatch", "package_build_metadata_invalid").forEach { code ->
            val s = resolve(State.Stopped, error = code)
            assertEquals(code, Reason.BUNDLE_MISMATCH, s.reason); assertEquals(Tone.ERROR, s.tone)
        }
    }

    @Test fun otherModuleFailuresKeepTheirSafeCode() {
        val s = resolve(State.Stopped, phase = "failed", error = "startup_timeout")
        assertEquals(Reason.MODULE_FAILED, s.reason); assertEquals("startup_timeout", s.errorCode)
        assertEquals(Action.RETRY, s.action)
        // 阶段失败但没有码：用阶段本身作为码（与旧首页一致），交给 RootModuleErrors 渲染。
        assertEquals("cleanup_required", resolve(State.Stopped, phase = "cleanup_required").errorCode)
    }

    @Test fun staleSetupErrorsAreIgnoredOnceTheModuleRuns() {
        val s = resolve(State.Connected, phase = "running", error = "root_required")
        assertEquals(Reason.CONNECTED, s.reason); assertNull(s.errorCode)
    }

    @Test fun unreachableModuleWinsOverEverythingAndRecoversWhenReadsSucceedAgain() {
        val lost = resolve(State.Connected, phase = "running", commFailures = 3)
        assertEquals(Reason.MODULE_UNREACHABLE, lost.reason); assertEquals(Tone.ERROR, lost.tone)
        // 服务仍在运行：主操作保留「断开」，不能伪装成可以重新连接。
        assertEquals(Action.DISCONNECT, lost.action)
        assertEquals(Action.RETRY, resolve(State.Stopped, commFailures = 5).action)
        // 两次以内的读失败仍在重试窗口内，不提前报失联。
        assertEquals(Reason.CONNECTED, resolve(State.Connected, phase = "running", commFailures = 2).reason)
        // 恢复：读成功后（commFailures 归零）回到模块确认的真实状态。
        assertEquals(Reason.CONNECTED, resolve(State.Connected, phase = "running", commFailures = 0).reason)
    }

    @Test fun degradedRunningCoreOffersFailoverButStaysDisconnectable() {
        val s = resolve(State.Connected, phase = "running", health = "degraded")
        assertEquals(Reason.DEGRADED, s.reason); assertEquals(Tone.ERROR, s.tone)
        assertEquals(Action.DISCONNECT, s.action); assertTrue(s.showFailover)
        assertFalse(resolve(State.Connecting, health = "degraded").showFailover)
    }

    @Test fun busyStateIsNeverHiddenBehindAnError() {
        // 启动中又收到旧失败阶段：以服务状态为准，仍是忙碌且不可再次点按（不会出现可点的「重试」导致重复提交）。
        val s = resolve(State.Connecting, phase = "failed", error = "startup_timeout")
        assertEquals(Action.NONE, s.action); assertFalse(s.actionEnabled)
    }
    // preview.6 复审 P3-5：停止中且模块失联 → 标题仍是「模块失联」，按钮文字是「正在停止…」而不是「连接中」。
    @Test fun stoppingWhileModuleUnreachableLabelsTheButtonStopping() {
        val s = OverviewStatus.resolve(OverviewStatus.Input(state = State.Stopping, commFailures = 3, unreachableAfter = 3))
        assertEquals(Tone.ERROR, s.tone); assertEquals(Reason.MODULE_UNREACHABLE, s.reason)
        assertEquals(Action.NONE, s.action); assertTrue(s.busyStopping); assertFalse(s.actionEnabled)
        assertEquals(io.nekohasekai.sagernet.R.string.home_action_stopping, OverviewStatusBinder.actionLabelRes(s))
        // 对照：启动中失联仍是「连接中」；已停止失联是可点的「重试」；两者都不是停止中。
        val connecting = OverviewStatus.resolve(OverviewStatus.Input(state = State.Connecting, commFailures = 3, unreachableAfter = 3))
        assertFalse(connecting.busyStopping)
        assertEquals(io.nekohasekai.sagernet.R.string.home_action_connecting, OverviewStatusBinder.actionLabelRes(connecting))
        val stopped = OverviewStatus.resolve(OverviewStatus.Input(state = State.Stopped, commFailures = 3, unreachableAfter = 3))
        assertFalse(stopped.busyStopping); assertEquals(Action.RETRY, stopped.action)
        assertEquals(io.nekohasekai.sagernet.R.string.home_action_retry, OverviewStatusBinder.actionLabelRes(stopped))
        // 普通停止中同样标记 busyStopping。
        val plain = resolve(State.Stopping)
        assertTrue(plain.busyStopping)
        assertEquals(io.nekohasekai.sagernet.R.string.home_action_stopping, OverviewStatusBinder.actionLabelRes(plain))
    }
}
