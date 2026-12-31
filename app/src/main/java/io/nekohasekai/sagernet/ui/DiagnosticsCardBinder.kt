// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet.ui

import android.content.res.ColorStateList
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.bg.RootModuleErrors
import io.nekohasekai.sagernet.ui.DiagnosticsSummary.Detail
import io.nekohasekai.sagernet.ui.DiagnosticsSummary.Kind
import io.nekohasekai.sagernet.ui.DiagnosticsSummary.Level

/** UI 全面重设计批次 6：把 [DiagnosticsSummary] 画到设置首页的诊断卡上（形状 + 文字 + 颜色）。 */
object DiagnosticsCardBinder {
    private fun color(level: Level) = when (level) {
        Level.OK -> R.color.wb_status_running
        Level.WARN -> R.color.wb_status_busy
        Level.ERROR -> R.color.wb_status_error
        Level.NEUTRAL, Level.UNKNOWN -> R.color.wb_status_stopped
    }

    private fun glyph(level: Level) = when (level) {
        Level.OK -> R.drawable.ic_status_running
        Level.WARN -> R.drawable.ic_status_busy
        Level.ERROR -> R.drawable.ic_status_error
        Level.NEUTRAL, Level.UNKNOWN -> R.drawable.ic_status_stopped
    }

    private fun label(kind: Kind) = when (kind) {
        Kind.ROOT -> R.string.diag_root
        Kind.MODULE -> R.string.diag_module
        Kind.SERVICE -> R.string.diag_service
        Kind.CONFIG -> R.string.diag_config
    }

    private fun detailText(view: View, line: DiagnosticsSummary.Line): String {
        val ctx = view.context
        val base = when (line.detail) {
            Detail.AUTHORIZED -> ctx.getString(R.string.diag_root_ok)
            Detail.DENIED -> ctx.getString(R.string.diag_root_denied)
            Detail.UNREACHABLE -> ctx.getString(R.string.diag_unreachable)
            Detail.NOT_REPORTED -> ctx.getString(R.string.diag_not_reported)
            Detail.VERSION_OK -> ctx.getString(R.string.diag_module_ok, line.versionCode)
            Detail.MISSING -> ctx.getString(R.string.diag_module_missing)
            Detail.MISMATCH -> ctx.getString(R.string.diag_module_mismatch)
            Detail.RUNNING -> ctx.getString(R.string.diag_service_running)
            Detail.STARTING -> ctx.getString(R.string.diag_service_starting)
            Detail.STOPPING -> ctx.getString(R.string.diag_service_stopping)
            Detail.SUSPENDED -> ctx.getString(R.string.diag_service_suspended)
            Detail.STOPPED -> ctx.getString(R.string.diag_service_stopped)
            Detail.CONFIG_OK -> ctx.getString(R.string.diag_config_ok)
            Detail.CONFIG_FAILED -> ctx.getString(R.string.diag_config_failed)
            Detail.CONFIG_DEGRADED -> ctx.getString(R.string.diag_config_degraded)
            Detail.NOT_RUNNING -> ctx.getString(R.string.diag_config_not_running)
        }
        // 只渲染模块给出的稳定错误码（RootModuleErrors 自行校验格式），不显示原文。
        val code = line.code?.takeIf { line.level == Level.ERROR && it.isNotBlank() }
            ?.let { RootModuleErrors.message(ctx, it) }
        return if (code.isNullOrBlank() || code == base) base else ctx.getString(R.string.diag_with_reason, base, code)
    }

    fun bind(card: View, lines: List<DiagnosticsSummary.Line>) {
        val ctx = card.context
        val worst = DiagnosticsSummary.worst(lines)
        card.findViewById<ImageView>(R.id.diag_glyph).apply {
            setImageResource(glyph(worst))
            imageTintList = ColorStateList.valueOf(ctx.getColor(color(worst)))
        }
        val ids = mapOf(Kind.ROOT to R.id.diag_root, Kind.MODULE to R.id.diag_module,
            Kind.SERVICE to R.id.diag_service, Kind.CONFIG to R.id.diag_config)
        val spoken = StringBuilder(ctx.getString(R.string.diag_title))
        for (line in lines) {
            val text = ctx.getString(R.string.diag_line, ctx.getString(label(line.kind)), detailText(card, line))
            card.findViewById<TextView>(ids.getValue(line.kind)).apply {
                this.text = text
                setTextColor(ctx.getColor(if (line.level == Level.OK || line.level == Level.NEUTRAL)
                    R.color.minimal_secondary else color(line.level)))
            }
            spoken.append(". ").append(text)
        }
        card.contentDescription = spoken.toString()
    }
}
