// @author 雾晚
package io.nekohasekai.sagernet.ui

import android.content.Context
import android.content.res.ColorStateList
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import androidx.annotation.ColorRes
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import com.google.android.material.card.MaterialCardView
import com.google.android.material.progressindicator.CircularProgressIndicator
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.bg.RootModuleErrors
import io.nekohasekai.sagernet.ui.OverviewStatus.Action
import io.nekohasekai.sagernet.ui.OverviewStatus.Reason
import io.nekohasekai.sagernet.ui.OverviewStatus.Tone
import java.util.Locale

/**
 * UI 全面重设计（批次 2）：把 [OverviewStatus] 画到概览的状态带与主操作上。
 * DashboardFragment 与渲染测试（OverviewRenderTest）共用这一份绑定代码。
 */
object OverviewStatusBinder {
    private class ToneStyle(
        @ColorRes val container: Int,
        @ColorRes val content: Int,
        @DrawableRes val glyph: Int,
    )

    private class ActionStyle(@ColorRes val fill: Int, @ColorRes val on: Int, val outlined: Boolean)

    private fun toneStyle(tone: Tone) = when (tone) {
        Tone.RUNNING -> ToneStyle(R.color.wb_status_running_container, R.color.wb_status_running, R.drawable.ic_status_running)
        Tone.BUSY -> ToneStyle(R.color.wb_status_busy_container, R.color.wb_status_busy, R.drawable.ic_status_busy)
        Tone.STOPPED -> ToneStyle(R.color.wb_status_stopped_container, R.color.wb_status_stopped, R.drawable.ic_status_stopped)
        Tone.ERROR -> ToneStyle(R.color.wb_status_error_container, R.color.wb_status_error, R.drawable.ic_status_error)
    }

    private fun actionStyle(action: Action) = when (action) {
        Action.CONNECT -> ActionStyle(R.color.wb_action_primary, R.color.wb_action_primary_on, outlined = false)
        Action.RETRY -> ActionStyle(R.color.wb_action_error, R.color.wb_action_error_on, outlined = false)
        Action.DISCONNECT, Action.RESUME, Action.NONE ->
            ActionStyle(R.color.wb_action_neutral, R.color.wb_action_neutral_on, outlined = true)
    }

    @StringRes
    fun titleRes(reason: Reason): Int = when (reason) {
        Reason.CONNECTED -> R.string.service_state_connected
        Reason.CONNECTING -> R.string.service_state_connecting
        Reason.STOPPING -> R.string.overview_state_stopping
        Reason.STOPPED -> R.string.service_state_idle
        Reason.SUSPENDED -> R.string.smart_auto_stop_suspended
        Reason.MODULE_UNREACHABLE -> R.string.overview_state_unreachable
        Reason.ROOT_DENIED -> R.string.overview_state_root_denied
        Reason.MODULE_MISSING -> R.string.overview_state_module_missing
        Reason.BUNDLE_MISMATCH -> R.string.overview_state_bundle_mismatch
        Reason.MODULE_FAILED -> R.string.home_state_error
        Reason.DEGRADED -> R.string.overview_state_degraded
    }

    @StringRes
    fun actionLabelRes(status: OverviewStatus): Int = when (status.action) {
        Action.CONNECT -> R.string.home_action_connect
        Action.DISCONNECT -> R.string.home_action_disconnect
        Action.RESUME -> R.string.smart_auto_stop_resume
        Action.RETRY -> R.string.home_action_retry
        Action.NONE -> if (status.reason == Reason.STOPPING || status.busyStopping) {
            R.string.home_action_stopping
        } else {
            R.string.home_action_connecting
        }
    }

    /**
     * 状态带下方的一句话：原因或提示。错误只渲染模块给出的稳定错误码（RootModuleErrors 再次校验格式），
     * 不显示异常原文；[uptimeSeconds] 为模块上报的运行时长（未知为 null）。
     */
    fun detail(context: Context, status: OverviewStatus, uptimeSeconds: Long?, commFailures: Int): CharSequence =
        when (status.reason) {
            Reason.SUSPENDED -> context.getString(R.string.smart_auto_stop_resume_hint)
            Reason.MODULE_UNREACHABLE -> context.getString(R.string.home_hint_unreachable, commFailures)
            Reason.DEGRADED -> context.getString(R.string.home_hint_degraded)
            Reason.ROOT_DENIED, Reason.MODULE_MISSING, Reason.BUNDLE_MISMATCH, Reason.MODULE_FAILED ->
                RootModuleErrors.message(context, status.errorCode.orEmpty())
            Reason.STOPPING -> context.getString(R.string.home_hint_stopping)
            Reason.CONNECTING -> context.getString(R.string.home_hint_connecting)
            Reason.CONNECTED -> uptimeSeconds?.takeIf { it >= 0 }?.let {
                context.getString(R.string.home_hint_connected,
                    String.format(Locale.ROOT, "%02d:%02d:%02d", it / 3600, it % 3600 / 60, it % 60))
            } ?: context.getString(R.string.home_hint_connected_plain)
            Reason.STOPPED -> context.getString(R.string.home_hint_idle)
        }

    /**
     * 状态带的朗读原因：已连接时用不含时长的静态短语 [connectedText]（`home_hint_connected_plain`），
     * 其余状态原样使用 [detail]（这些分支不含每秒变化的内容）。
     */
    fun a11yDetail(status: OverviewStatus, detail: CharSequence, connectedText: CharSequence): CharSequence =
        if (status.reason == Reason.CONNECTED) connectedText else detail

    /** 朗读用的状态身份：只由 tone、reason、errorCode 决定；相同则不重写 contentDescription。 */
    fun a11yIdentity(status: OverviewStatus): String =
        "${status.tone.name}|${status.reason.name}|${status.errorCode.orEmpty()}"

    /** 渲染状态带与主操作；[detail] 是已脱敏的一句话原因或提示（见 [detail]）。 */
    fun bind(root: View, status: OverviewStatus, detail: CharSequence) {
        val context = root.context
        fun color(@ColorRes id: Int) = ContextCompat.getColor(context, id)
        val tone = toneStyle(status.tone)
        val title = context.getString(titleRes(status.reason))

        root.findViewById<MaterialCardView>(R.id.statusBand).setCardBackgroundColor(color(tone.container))
        root.findViewById<ImageView>(R.id.statusGlyph).apply {
            setImageResource(tone.glyph)
            imageTintList = ColorStateList.valueOf(color(tone.content))
            tag = status.tone.name
        }
        root.findViewById<TextView>(R.id.statusText).apply {
            if (text?.toString() != title) text = title
            setTextColor(color(R.color.wb_on_status_container))
        }
        root.findViewById<TextView>(R.id.statusDetail).apply {
            if (text?.toString() != detail.toString()) text = detail
            setTextColor(color(R.color.wb_on_status_container))
        }
        // 状态标题 + 原因作为一个读屏单元朗读（标题本身是 live region，状态变化会被播报）。
        // preview.6 复审 P2-2：朗读文案不含每秒变化的在线时长；状态身份与朗读文字都没变时不重写，
        // 避免每秒赋值触发 live region。可见的 statusDetail 仍每秒刷新（它本身 importantForAccessibility=no）。
        val spoken = context.getString(R.string.overview_status_a11y, title,
            a11yDetail(status, detail, context.getString(R.string.home_hint_connected_plain)))
        val identity = a11yIdentity(status)
        root.findViewById<View>(R.id.statusHeader).apply {
            if (getTag(R.id.statusHeader) != identity || contentDescription?.toString() != spoken) {
                contentDescription = spoken
                setTag(R.id.statusHeader, identity)
            }
        }

        val action = actionStyle(status.action)
        val label = context.getString(actionLabelRes(status))
        root.findViewById<MaterialCardView>(R.id.connectButton).apply {
            setCardBackgroundColor(color(action.fill))
            strokeWidth = if (action.outlined) resources.getDimensionPixelSize(R.dimen.card_stroke_width) else 0
            isEnabled = status.actionEnabled
            isClickable = status.actionEnabled
            contentDescription = label
        }
        root.findViewById<ImageView>(R.id.connectIcon).apply {
            imageTintList = ColorStateList.valueOf(color(action.on))
            visibility = if (status.tone == Tone.BUSY) View.INVISIBLE else View.VISIBLE
        }
        root.findViewById<TextView>(R.id.connectLabel).apply {
            setTextColor(color(action.on))
            if (text?.toString() != label) text = label
        }
        root.findViewById<CircularProgressIndicator>(R.id.connectProgress).apply {
            setIndicatorColor(color(action.on))
            visibility = if (status.tone == Tone.BUSY) View.VISIBLE else View.INVISIBLE
        }
        root.findViewById<View>(R.id.btnFailover).isVisible = status.showFailover
    }
}
