// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet.ui

import io.nekohasekai.sagernet.bg.BaseService

/**
 * UI 全面重设计批次 6：设置首页的「诊断」分层——Root、模块协议与版本、服务、配置各一行。
 *
 * 输入与概览同源（服务状态 + 模块健康上报 + 模块版本流），只用已知的稳定错误码；
 * 读不到的一律 UNKNOWN（显示「未知」），绝不由推测给出「正常」。
 */
object DiagnosticsSummary {
    enum class Kind { ROOT, MODULE, SERVICE, CONFIG }
    enum class Level { OK, NEUTRAL, WARN, ERROR, UNKNOWN }

    /** [code] 是可交给 RootModuleErrors 渲染的安全码；[detail] 是该行的细分原因。 */
    data class Line(val kind: Kind, val level: Level, val detail: Detail, val code: String? = null, val versionCode: Int = 0)

    enum class Detail {
        AUTHORIZED, DENIED, UNREACHABLE, NOT_REPORTED,
        VERSION_OK, MISSING, MISMATCH,
        RUNNING, STARTING, STOPPING, SUSPENDED, STOPPED,
        CONFIG_OK, CONFIG_FAILED, CONFIG_DEGRADED, NOT_RUNNING,
    }

    private val MISMATCH_CODES = setOf(
        "module_bundle_mismatch", "module_protocol_mismatch", "package_bundle_metadata_missing",
        "package_version_mismatch", "package_build_metadata_invalid",
    )
    private val FAILED_PHASES = setOf("failed", "cleanup_required")

    fun resolve(input: OverviewStatus.Input, moduleVersionCode: Int): List<Line> {
        val unreachable = input.commFailures >= input.unreachableAfter
        val code = listOf(input.moduleError, input.moduleLastReason).map { it.trim() }.firstOrNull { it.isNotEmpty() }
        val reported = input.modulePhase.isNotBlank() || input.moduleHealth.isNotBlank() || moduleVersionCode > 0

        val root = when {
            code == "root_required" -> Line(Kind.ROOT, Level.ERROR, Detail.DENIED, code)
            unreachable -> Line(Kind.ROOT, Level.UNKNOWN, Detail.UNREACHABLE)
            reported -> Line(Kind.ROOT, Level.OK, Detail.AUTHORIZED)
            else -> Line(Kind.ROOT, Level.UNKNOWN, Detail.NOT_REPORTED)
        }
        val module = when {
            unreachable -> Line(Kind.MODULE, Level.ERROR, Detail.UNREACHABLE)
            code == "module_disabled_or_missing" -> Line(Kind.MODULE, Level.ERROR, Detail.MISSING, code)
            code in MISMATCH_CODES -> Line(Kind.MODULE, Level.ERROR, Detail.MISMATCH, code, moduleVersionCode)
            moduleVersionCode > 0 -> Line(Kind.MODULE, Level.OK, Detail.VERSION_OK, versionCode = moduleVersionCode)
            else -> Line(Kind.MODULE, Level.UNKNOWN, Detail.NOT_REPORTED)
        }
        val service = when (input.state) {
            BaseService.State.Connected -> Line(Kind.SERVICE, Level.OK, Detail.RUNNING)
            BaseService.State.Connecting -> Line(Kind.SERVICE, Level.WARN, Detail.STARTING)
            BaseService.State.Stopping -> Line(Kind.SERVICE, Level.WARN, Detail.STOPPING)
            BaseService.State.Suspended -> Line(Kind.SERVICE, Level.NEUTRAL, Detail.SUSPENDED)
            BaseService.State.Idle, BaseService.State.Stopped -> Line(Kind.SERVICE, Level.NEUTRAL, Detail.STOPPED)
        }
        val config = when {
            unreachable -> Line(Kind.CONFIG, Level.UNKNOWN, Detail.UNREACHABLE)
            input.modulePhase in FAILED_PHASES -> Line(Kind.CONFIG, Level.ERROR, Detail.CONFIG_FAILED, code ?: input.modulePhase)
            input.state == BaseService.State.Connected && input.moduleHealth == "degraded" ->
                Line(Kind.CONFIG, Level.WARN, Detail.CONFIG_DEGRADED)
            input.state == BaseService.State.Connected && input.moduleHealth.isNotBlank() ->
                Line(Kind.CONFIG, Level.OK, Detail.CONFIG_OK)
            !input.state.started -> Line(Kind.CONFIG, Level.UNKNOWN, Detail.NOT_RUNNING)
            else -> Line(Kind.CONFIG, Level.UNKNOWN, Detail.NOT_REPORTED)
        }
        return listOf(root, module, service, config)
    }

    /** 整卡的最高严重度，用于卡片的形状与标题。 */
    fun worst(lines: List<Line>): Level = when {
        lines.any { it.level == Level.ERROR } -> Level.ERROR
        lines.any { it.level == Level.WARN } -> Level.WARN
        lines.any { it.level == Level.UNKNOWN } -> Level.UNKNOWN
        lines.any { it.level == Level.NEUTRAL } -> Level.NEUTRAL
        else -> Level.OK
    }
}
