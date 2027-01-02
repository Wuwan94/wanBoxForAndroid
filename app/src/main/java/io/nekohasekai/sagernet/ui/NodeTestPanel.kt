// @author 雾晚
package io.nekohasekai.sagernet.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.os.SystemClock
import android.util.AttributeSet
import android.view.View
import android.widget.ImageButton
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import com.google.android.material.progressindicator.LinearProgressIndicator
import io.nekohasekai.sagernet.R
import java.util.Locale

/**
 * 批 A-2：节点页底部测速面板的绑定器（写法同 OverviewStatusBinder：只把快照画到视图上，不持有状态）。
 *
 * - 收起态（最小化）：只剩标题行 + `done/total` + 进度条，仍以一行条留在底部。
 * - 展开态：三列计数、10 桶直方图、最快 3、失败分类、动作按钮。
 * - 运行中只有「最小化 / 停止」；结束后是「重试失败 (N) / 按延迟排序（仅本次）/ 关闭」。
 * - 读屏摘要（live region）至多每秒更新一次，结束时立即更新；直方图不进无障碍树（文字替代已在屏上）。
 */
class NodeTestPanel(val root: View, private val actions: Actions) {

    interface Actions {
        fun onToggle()
        fun onMinimize()
        fun onStop()
        fun onRetryFailed()
        fun onSortByDelay()
        fun onClose()
    }

    private val context: Context get() = root.context
    private val summary: View = root.findViewById(R.id.test_panel_summary)
    private val title: TextView = root.findViewById(R.id.test_panel_title)
    private val caption: TextView = root.findViewById(R.id.test_panel_caption)
    private val toggle: ImageButton = root.findViewById(R.id.test_panel_toggle)
    private val dismiss: ImageButton = root.findViewById(R.id.test_panel_dismiss)
    private val progress: LinearProgressIndicator = root.findViewById(R.id.test_panel_progress)
    private val details: View = root.findViewById(R.id.test_panel_details)
    private val ok: TextView = root.findViewById(R.id.test_panel_ok)
    private val failed: TextView = root.findViewById(R.id.test_panel_failed)
    private val skipped: TextView = root.findViewById(R.id.test_panel_skipped)
    private val histogram: NodeTestDistributionView = root.findViewById(R.id.test_panel_histogram)
    private val fastest: TextView = root.findViewById(R.id.test_panel_fastest)
    private val failures: TextView = root.findViewById(R.id.test_panel_failures)
    private val minimize: TextView = root.findViewById(R.id.test_panel_minimize)
    private val stop: TextView = root.findViewById(R.id.test_panel_stop)
    private val retry: TextView = root.findViewById(R.id.test_panel_retry)
    private val sort: TextView = root.findViewById(R.id.test_panel_sort)
    private val close: TextView = root.findViewById(R.id.test_panel_close)

    private var spokenAt = 0L
    private var spoken: String? = null

    init {
        toggle.setOnClickListener { actions.onToggle() }
        summary.setOnClickListener { actions.onToggle() }
        minimize.setOnClickListener { actions.onMinimize() }
        stop.setOnClickListener { actions.onStop() }
        retry.setOnClickListener { actions.onRetryFailed() }
        sort.setOnClickListener { actions.onSortByDelay() }
        close.setOnClickListener { actions.onClose() }
        dismiss.setOnClickListener { actions.onClose() }
    }

    /** [snapshot] 为 null 时隐藏面板。 */
    fun render(snapshot: NodeTestBatch.Snapshot?, expanded: Boolean) {
        root.isVisible = snapshot != null
        if (snapshot == null) {
            spoken = null
            return
        }
        val finished = snapshot.finished
        title.text = titleOf(context, snapshot)
        val count = context.getString(R.string.test_panel_progress, snapshot.done, snapshot.total)
        caption.text = if (finished) count else "$count · " + context.getString(R.string.test_panel_elapsed, seconds(snapshot.elapsedMs))
        progress.max = snapshot.total.coerceAtLeast(1)
        progress.setProgressCompat(snapshot.done, false)

        toggle.rotation = if (expanded) 90f else -90f
        toggle.contentDescription = context.getString(if (expanded) R.string.test_panel_collapse_desc else R.string.test_panel_expand_desc)
        dismiss.isVisible = finished
        details.isVisible = expanded
        if (expanded) renderDetails(snapshot)
        speak(snapshot)
    }

    private fun renderDetails(s: NodeTestBatch.Snapshot) {
        ok.text = countText(s.ok, R.string.test_panel_ok)
        failed.text = countText(s.failed, R.string.test_panel_failed)
        skipped.text = countText(s.skipped, R.string.test_panel_skipped)
        histogram.setBuckets(s.buckets)
        fastest.text = if (s.fastest.isEmpty()) {
            context.getString(R.string.test_panel_no_fastest)
        } else {
            context.getString(R.string.test_panel_fastest_title) + "\n" +
                s.fastest.joinToString("\n") { context.getString(R.string.test_panel_fastest_item, it.name, it.ping) }
        }
        val failureText = failureLine(context, s.failures)
        failures.text = failureText
        failures.isVisible = failureText.isNotEmpty()

        val finished = s.finished
        minimize.isVisible = !finished
        stop.isVisible = !finished
        retry.isVisible = finished && s.failedCount > 0
        retry.text = context.getString(R.string.test_panel_retry_failed, s.failedCount)
        sort.isVisible = finished
        sort.isEnabled = s.hasOk
        close.isVisible = finished
    }

    private fun countText(value: Int, label: Int) = "$value\n" + context.getString(label)

    /** 读屏摘要节流：done 变化时至多每秒一次，结束时立即。 */
    private fun speak(s: NodeTestBatch.Snapshot) {
        val text = context.getString(R.string.test_panel_a11y_summary, s.done, s.total, s.ok, s.failed)
        val now = SystemClock.uptimeMillis()
        if (text == spoken || (!s.finished && spoken != null && now - spokenAt < SPEAK_INTERVAL_MS)) return
        spoken = text
        spokenAt = now
        // 结束后标题本身就是完成摘要（成功/失败/跳过或未测）。
        summary.contentDescription = if (s.finished) title.text else text
    }

    companion object {
        private const val SPEAK_INTERVAL_MS = 1000L

        fun titleOf(context: Context, s: NodeTestBatch.Snapshot): String = when {
            s.finished && s.cancelled ->
                context.getString(R.string.test_panel_title_stopped, s.ok, s.failed, s.untested)
            s.finished ->
                context.getString(R.string.test_panel_title_done, s.ok, s.failed, s.skipped, seconds(s.elapsedMs))
            s.kind == NodeTestBatch.Kind.TCP_PING -> context.getString(R.string.test_panel_title_tcp, s.label)
            else -> context.getString(R.string.test_panel_title_url, s.label)
        }

        /** 「超时 a · DNS b · 拒绝 c · 其他 d」，为 0 的项省略、顺序固定；永不含错误原文。 */
        fun failureLine(context: Context, counts: List<Int>): String = listOf(
            R.string.test_panel_failure_timeout,
            R.string.test_panel_failure_dns,
            R.string.test_panel_failure_refused,
            R.string.test_panel_failure_other,
        ).mapIndexedNotNull { i, res -> counts.getOrNull(i)?.takeIf { it > 0 }?.let { context.getString(res, it) } }
            .joinToString(" · ")

        private fun seconds(ms: Long) = String.format(Locale.ROOT, "%.1f", ms / 1000.0)
    }
}

/** 10 桶延迟直方图（自绘，写法同 TrafficChartDialog 的 Graph）；只重绘 10 个柱。 */
class NodeTestDistributionView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {
    private val bar = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ContextCompat.getColor(context, R.color.wb_status_running) }
    private val base = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.minimal_line)
        strokeWidth = resources.displayMetrics.density
    }
    private var buckets: List<Int> = List(NodeTestBatch.BUCKET_COUNT) { 0 }

    fun setBuckets(values: List<Int>) {
        if (values == buckets) return
        buckets = values.toList()
        invalidate()
    }

    /** 测试用：当前绘制的桶。 */
    fun bucketCount() = buckets.size

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val n = buckets.size.coerceAtLeast(1)
        val w = width - paddingLeft - paddingRight
        val h = height - paddingTop - paddingBottom
        if (w <= 0 || h <= 0) return
        val bottom = (paddingTop + h).toFloat()
        canvas.drawLine(paddingLeft.toFloat(), bottom, (paddingLeft + w).toFloat(), bottom, base)
        val max = buckets.maxOrNull()?.takeIf { it > 0 } ?: return
        val slot = w.toFloat() / n
        val gap = slot * 0.2f
        val radius = resources.displayMetrics.density * 2
        buckets.forEachIndexed { i, v ->
            if (v <= 0) return@forEachIndexed
            val left = paddingLeft + slot * i + gap / 2
            val top = bottom - h * (v.toFloat() / max)
            canvas.drawRoundRect(left, top, left + slot - gap, bottom, radius, radius, bar)
        }
    }
}
