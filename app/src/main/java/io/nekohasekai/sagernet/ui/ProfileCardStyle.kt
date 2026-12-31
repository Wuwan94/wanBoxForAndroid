package io.nekohasekai.sagernet.ui

import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.database.DataStore

internal class ProfileCardStyle(private val card: View) {
    private fun dp(value: Int) = (value * card.resources.displayMetrics.density + 0.5f).toInt()
    fun selection(selected: Boolean, connected: Boolean) = selection(
        when { !selected -> NodeSelectionMark.NONE; connected -> NodeSelectionMark.ACTIVE; else -> NodeSelectionMark.SELECTED })
    /** UI 重设计批次 3：形状 + 文字表达选择状态（不只靠颜色），切换中与失败另有图形。 */
    fun selection(mark: NodeSelectionMark) {
        card.findViewById<View>(R.id.profile_selection_label).isVisible = false
        val icon = card.findViewById<ImageView>(R.id.profile_check)
        icon.isVisible = true
        icon.setImageResource(when (mark) {
            NodeSelectionMark.ACTIVE, NodeSelectionMark.SELECTED -> R.drawable.ic_minimal_selected
            NodeSelectionMark.SWITCHING -> R.drawable.ic_status_busy
            NodeSelectionMark.SWITCH_FAILED -> R.drawable.ic_status_error
            NodeSelectionMark.NONE -> R.drawable.ic_minimal_circle
        })
        val state = when (mark) {
            NodeSelectionMark.ACTIVE -> R.string.ui_profile_connected
            NodeSelectionMark.SELECTED -> R.string.ui_profile_selected
            NodeSelectionMark.SWITCHING -> R.string.node_switching
            NodeSelectionMark.SWITCH_FAILED -> R.string.node_switch_failed_kept
            NodeSelectionMark.NONE -> 0
        }
        ViewCompat.setStateDescription(card, if (state != 0) card.context.getString(state) else null)
    }

    /** 多列：圆角描边卡片；单列：密集平铺行，分隔线由列表绘制。 */
    fun surface(grid: Boolean, selected: Boolean) {
        val view = card as? com.google.android.material.card.MaterialCardView ?: return
        val ctx = view.context
        view.radius = if (grid) dp(8).toFloat() else 0f
        view.strokeWidth = if (grid) dp(1) else 0
        view.strokeColor = ctx.getColor(R.color.minimal_line)
        view.setCardBackgroundColor(ctx.getColor(if (selected) R.color.minimal_selected else R.color.minimal_card))
    }

    private var actionRow: LinearLayout? = null
    private fun arrangeActions(threeColumns: Boolean) {
        val container = card.findViewById<LinearLayout>(R.id.container)
        val title = card.findViewById<LinearLayout>(R.id.profile_title_area)
        val check = card.findViewById<ImageView>(R.id.profile_check)
        val menu = card.findViewById<View>(R.id.double_column_menu)
        fun detach(view: View) { (view.parent as? ViewGroup)?.removeView(view) }
        if (threeColumns) {
            if (actionRow == null) {
                val row = LinearLayout(card.context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                detach(check); detach(menu)
                row.addView(check)
                row.addView(View(card.context), LinearLayout.LayoutParams(0, 1, 1f))
                row.addView(menu)
                container.addView(row, 0, LinearLayout.LayoutParams(-1, -2))
                actionRow = row
            }
            container.orientation = LinearLayout.VERTICAL
            title.layoutParams = LinearLayout.LayoutParams(-1, -2)
        } else {
            actionRow?.let { row ->
                detach(check); detach(menu); container.removeView(row)
                container.addView(check, 0)
                container.addView(menu)
                actionRow = null
            }
            container.orientation = LinearLayout.HORIZONTAL
            title.layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
    }
    fun apply(compact: Boolean) {
        arrangeActions(compact && DataStore.nodeColumnCount == 3)
        val name = card.findViewById<TextView>(R.id.profile_name)
        name.textSize = DataStore.nodeNameTextSize.coerceIn(10, 24).toFloat()
        name.maxLines = if (compact) 1 else Int.MAX_VALUE
        name.ellipsize = if (compact) TextUtils.TruncateAt.MIDDLE else null
        card.findViewById<TextView>(R.id.profile_address).apply { maxLines = if (compact) 1 else Int.MAX_VALUE; ellipsize = if (compact) TextUtils.TruncateAt.END else null }
        card.findViewById<TextView>(R.id.profile_status).apply { maxLines = if (compact) 2 else Int.MAX_VALUE; textSize = 12f; ellipsize = if (compact) TextUtils.TruncateAt.END else null }
        card.findViewById<TextView>(R.id.profile_type).apply { textSize = 12f; setPadding(0, 0, 0, 0) }
        card.findViewById<LinearLayout>(R.id.profile_title_area).apply {
            orientation = LinearLayout.VERTICAL
            updatePadding(top = dp(4), bottom = dp(2))
        }
        card.findViewById<LinearLayout>(R.id.profile_status_area).apply {
            orientation = LinearLayout.VERTICAL
            updatePadding(bottom = dp(when (DataStore.nodeCardDensity) { 0 -> 6; 2 -> 18; else -> 10 }))
        }
        // 单列密集行贴边（间距只作用于多列卡片）；多列沿用用户设置的卡片间距。
        val gap = if (compact) DataStore.nodeCardSpacing.coerceIn(0, 20) else 0
        val params = card.layoutParams as? ViewGroup.MarginLayoutParams
        params?.let { it.setMargins(dp(gap / 2), dp(gap / 2), dp(gap / 2), dp(gap / 2)); card.layoutParams = it }
    }
}
