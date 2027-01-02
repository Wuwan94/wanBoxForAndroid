// @author 雾晚
package io.nekohasekai.sagernet.ui

import io.nekohasekai.sagernet.bg.BaseService

/**
 * UI 全面重设计（批次 2）：概览页的唯一状态归约。
 *
 * 输入只来自既有通道：服务状态（SagerConnection → TelemetrySession）与模块健康上报
 * （modulePhase / moduleHealth / moduleError / moduleLastReason / commFailures）。
 * 输出一个展示状态（[tone] + [reason]）和一个主操作（[action]）；[DashboardFragment] 只负责渲染。
 *
 * 规则（优先级自上而下，见 docs/ui-redesign-console-2026-12-31.zh-CN.md §8）：
 * 1. 读模块连续失败 ≥ [Input.unreachableAfter] → 失联；
 * 2. 服务未运行时，模块给出的安装/授权/配套错误码 → 对应原因；阶段 failed/cleanup_required → 异常；
 * 3. 运行中且模块报 degraded → 降级（可切备用节点）；
 * 4. 其余按服务状态。
 * 主操作只由服务状态决定：启动中/停止中一律不可点（不因错误码变成可点的「重试」造成重复提交）。
 */
data class OverviewStatus(
    val tone: Tone,
    val reason: Reason,
    val action: Action,
    /** 安全的稳定错误码（`[a-z_]` 形式，来自模块），交给 RootModuleErrors 渲染；无错误时为 null。 */
    val errorCode: String? = null,
    val showFailover: Boolean = false,
    /** 服务处于停止中（含停止中又判定模块失联）：主操作不可点，按钮文字为「正在停止…」。 */
    val busyStopping: Boolean = false,
) {
    enum class Tone { RUNNING, BUSY, STOPPED, ERROR }

    enum class Reason {
        CONNECTED, CONNECTING, STOPPING, STOPPED, SUSPENDED,
        MODULE_UNREACHABLE, ROOT_DENIED, MODULE_MISSING, BUNDLE_MISMATCH, MODULE_FAILED, DEGRADED,
    }

    enum class Action { CONNECT, DISCONNECT, RESUME, RETRY, NONE }

    val actionEnabled: Boolean get() = action != Action.NONE

    data class Input(
        val state: BaseService.State,
        val modulePhase: String = "",
        val moduleHealth: String = "",
        val moduleError: String = "",
        val moduleLastReason: String = "",
        val commFailures: Int = 0,
        /** 与 RootTunService.FAILURES_BEFORE_UNKNOWN 一致；由调用方传入真实常量。 */
        val unreachableAfter: Int = 3,
    )

    companion object {
        private val FAILED_PHASES = setOf("failed", "cleanup_required")
        private val MISMATCH_CODES = setOf(
            "module_bundle_mismatch", "module_protocol_mismatch", "package_bundle_metadata_missing",
            "package_version_mismatch", "package_build_metadata_invalid",
        )

        fun resolve(input: Input): OverviewStatus {
            val state = input.state
            val action = actionFor(state)
            // 未运行且处于异常：同一个「启动」请求，以「重试」呈现（语义与旧首页一致）。
            val retry = if (action == Action.CONNECT) Action.RETRY else action
            if (input.commFailures >= input.unreachableAfter) {
                return OverviewStatus(Tone.ERROR, Reason.MODULE_UNREACHABLE, retry,
                    busyStopping = state == BaseService.State.Stopping)
            }
            if (!state.started && state != BaseService.State.Stopping) {
                val code = listOf(input.moduleError, input.moduleLastReason)
                    .map { it.trim() }.firstOrNull { it.isNotEmpty() }
                val setupReason = when {
                    code == null -> null
                    code == "root_required" -> Reason.ROOT_DENIED
                    code == "module_disabled_or_missing" -> Reason.MODULE_MISSING
                    code in MISMATCH_CODES -> Reason.BUNDLE_MISMATCH
                    else -> null
                }
                if (setupReason != null) return OverviewStatus(Tone.ERROR, setupReason, retry, code)
                if (input.modulePhase in FAILED_PHASES) {
                    return OverviewStatus(Tone.ERROR, Reason.MODULE_FAILED, retry, code ?: input.modulePhase)
                }
            }
            if (state == BaseService.State.Connected && input.moduleHealth == "degraded") {
                return OverviewStatus(Tone.ERROR, Reason.DEGRADED, action, showFailover = true)
            }
            return when (state) {
                BaseService.State.Connected -> OverviewStatus(Tone.RUNNING, Reason.CONNECTED, action)
                BaseService.State.Connecting -> OverviewStatus(Tone.BUSY, Reason.CONNECTING, action)
                BaseService.State.Stopping -> OverviewStatus(Tone.BUSY, Reason.STOPPING, action, busyStopping = true)
                BaseService.State.Suspended -> OverviewStatus(Tone.STOPPED, Reason.SUSPENDED, action)
                BaseService.State.Idle, BaseService.State.Stopped -> OverviewStatus(Tone.STOPPED, Reason.STOPPED, action)
            }
        }

        private fun actionFor(state: BaseService.State): Action = when (state) {
            BaseService.State.Connecting, BaseService.State.Stopping -> Action.NONE
            BaseService.State.Suspended -> Action.RESUME
            BaseService.State.Connected -> Action.DISCONNECT
            BaseService.State.Idle, BaseService.State.Stopped -> Action.CONNECT
        }
    }
}
