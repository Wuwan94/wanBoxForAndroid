// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.os.SystemClock
import android.text.format.Formatter
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView
import androidx.lifecycle.lifecycleScope
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.bg.RootModuleClient
import io.nekohasekai.sagernet.bg.SavedTrafficBytes
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import io.nekohasekai.sagernet.bg.proto.TrafficChannel
import io.nekohasekai.sagernet.bg.proto.TrafficPlot

/** Activity-bound chart: no new polling of the module and no background keepalive. */
internal object TrafficChartDialog {
    fun show(host: MainActivity) {
        val builder = MaterialAlertDialogBuilder(host).setTitle(R.string.traffic_chart_title)
        val context = builder.context
        val graph = Graph(context)
        var minutes = 1
        val visible = TrafficChannel.entries.toMutableSet()
        val details = TextView(context)
        val totals = TextView(context)
        val savedTotals = TextView(context)
        val reload = Button(context).apply { setText(R.string.traffic_chart_reload) }
        val graphCaption = TextView(context).apply { setText(R.string.traffic_chart_marker) }
        val windows = RadioGroup(context).apply { orientation = RadioGroup.HORIZONTAL }
        val layout = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(context, 24), dp(context, 8), dp(context, 24), dp(context, 8))
            addView(windows)
            addView(graph, LinearLayout.LayoutParams(-1, dp(context, 150)))
            addView(graphCaption)
            addView(details)
            addView(totals)
            addView(savedTotals)
            addView(reload)
        }
        fun size(value: Long) = if (value < 0) context.getString(R.string.traffic_chart_unknown) else Formatter.formatShortFileSize(context, value)
        fun repaint() {
            val now = SystemClock.elapsedRealtime()
            val points = host.telemetrySession.trafficRates.points(now, minutes)
            val plot = TrafficPlot.from(points, visible, gapMs = 5_000)
            graph.display(plot, now - minutes * 60_000L, now)
            graphCaption.text = when {
                points.isEmpty() -> context.getString(R.string.traffic_chart_waiting)
                visible.isEmpty() -> context.getString(R.string.traffic_chart_hidden)
                else -> context.getString(R.string.traffic_chart_scale, context.getString(R.string.speed, size(plot.maximum)))
            }
            val stats = host.lastSpeedStats
            val unknown = context.getString(R.string.traffic_chart_unknown)
            val cpu = stats?.processCpuPercent?.let { value ->
                java.text.NumberFormat.getPercentInstance().apply { maximumFractionDigits = 1 }.format(value / 100)
            } ?: unknown
            details.text = context.getString(
                R.string.traffic_chart_health,
                size(stats?.vmRSSBytes ?: -1L), stats?.connectionCountOrNull()?.toString() ?: unknown, cpu,
            )
            totals.text = context.getString(R.string.traffic_chart_session, size(stats?.txTotalModule ?: -1L), size(stats?.rxTotalModule ?: -1L))
        }
        for (value in listOf(1, 2, 5, 10)) {
            windows.addView(RadioButton(context).apply {
                id = View.generateViewId()
                layoutParams = RadioGroup.LayoutParams(0, -2, 1f)
                text = context.getString(R.string.traffic_chart_minutes, value)
                isChecked = value == minutes
                setOnClickListener { minutes = value; repaint() }
            })
        }
        val labels = listOf(R.string.traffic_chart_proxy_up, R.string.traffic_chart_proxy_down, R.string.traffic_chart_direct_up, R.string.traffic_chart_direct_down)
        for ((index, channel) in TrafficChannel.entries.withIndex()) {
            layout.addView(CheckBox(context).apply {
                text = context.getString(labels[index])
                setTextColor(graph.colors[index])
                isChecked = true
                setOnCheckedChangeListener { _, checked ->
                    if (checked) visible.add(channel) else visible.remove(channel)
                    repaint()
                }
            }, index + 3)
        }
        val scroll = ScrollView(context).apply { addView(layout) }
        val dialog = builder.setView(scroll).setPositiveButton(android.R.string.ok, null).create()
        val tick = object : Runnable {
            override fun run() {
                if (!dialog.isShowing) return
                repaint()
                graph.postDelayed(this, 1_000)
            }
        }
        var overviewJob: Job? = null
        fun refreshOverview() {
            overviewJob?.cancel()
            reload.isEnabled = false
            savedTotals.setText(R.string.traffic_chart_saved_loading)
            overviewJob = host.lifecycleScope.launch {
                val saved = RootModuleClient.readSavedTrafficOverview()
                if (!dialog.isShowing) return@launch
                fun row(label: String, bytes: SavedTrafficBytes) = context.getString(
                    R.string.traffic_chart_totals_row, label, size(bytes.tx), size(bytes.rx),
                )
                savedTotals.text = if (saved == null) context.getString(R.string.traffic_chart_saved_unavailable) else buildString {
                    appendLine(row(context.getString(R.string.traffic_chart_today), saved.today))
                    appendLine(row(context.getString(R.string.traffic_chart_seven_days), saved.last7Days))
                    appendLine(row(context.getString(R.string.traffic_chart_thirty_days), saved.last30Days))
                    append(row(context.getString(R.string.traffic_chart_lifetime), saved.lifetime))
                    if (saved.dates.isNotEmpty()) {
                        append("\n\n")
                        append(context.getString(R.string.traffic_chart_by_day))
                        for (day in saved.dates) append("\n").append(row(day.date, day.bytes))
                    }
                    if (saved.nodes.isNotEmpty()) {
                        append("\n\n")
                        append(context.getString(R.string.traffic_chart_by_node))
                        for (node in saved.nodes) append("\n").append(row(node.name, node.bytes))
                    }
                    if (saved.apps.isNotEmpty()) {
                        append("\n\n")
                        append(context.getString(R.string.traffic_chart_by_app))
                        for (app in saved.apps) append("\n").append(row(app.name, app.bytes))
                    }
                }
                reload.isEnabled = true
            }
        }
        reload.setOnClickListener { refreshOverview() }
        dialog.setOnDismissListener {
            graph.removeCallbacks(tick)
            overviewJob?.cancel()
        }
        dialog.show()
        refreshOverview()
        tick.run()
    }

    private fun dp(context: Context, value: Int): Int = (context.resources.displayMetrics.density * value + 0.5f).toInt()

    private class Graph(context: Context) : View(context) {
        private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            strokeWidth = dp(context, 2).toFloat()
            strokeCap = Paint.Cap.ROUND
            style = Paint.Style.STROKE
        }
        private val guide = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            strokeWidth = dp(context, 1).toFloat()
            color = MaterialColors.getColor(this@Graph, com.google.android.material.R.attr.colorOnSurface)
            alpha = 50
        }
        val colors: List<Int> = if ((context.resources.configuration.uiMode and 0x30) == 0x20) {
            listOf(0xff95b7ff.toInt(), 0xff80d5a8.toInt(), 0xffffb379.toInt(), 0xffdda2f8.toInt())
        } else {
            listOf(0xff2458b2.toInt(), 0xff16734a.toInt(), 0xff964702.toInt(), 0xff883ca4.toInt())
        }
        private val path = Path()
        private var current: TrafficPlot? = null
        private var start = 0L
        private var end = 1L

        fun display(plot: TrafficPlot, from: Long, to: Long) {
            current = plot
            start = from
            end = to
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val plot = current ?: return
            val inset = dp(context, 4).toFloat()
            val plotWidth = (width - 2 * inset).coerceAtLeast(1f)
            val plotHeight = (height - 2 * inset).coerceAtLeast(1f)
            fun x(t: Long) = inset + plotWidth * ((t - start).toDouble() / (end - start)).toFloat()
            fun y(rate: Long) = inset + plotHeight * (1 - rate.toDouble() / plot.maximum.coerceAtLeast(1)).toFloat()
            for (division in 0..4) {
                val level = inset + plotHeight * division / 4
                canvas.drawLine(inset, level, inset + plotWidth, level, guide)
            }
            for (at in plot.switches) {
                val position = x(at)
                canvas.drawLine(position, inset, position, inset + plotHeight, guide)
                canvas.drawCircle(position, inset, inset / 2, guide)
            }
            for ((index, channel) in TrafficChannel.entries.withIndex()) {
                line.color = colors[index]
                for (segment in plot.segments(channel)) {
                    val first = segment.first()
                    var px = x(first.timeMs)
                    var py = y(first.rate)
                    if (segment.size == 1) {
                        canvas.drawPoint(px, py, line)
                        continue
                    }
                    path.reset()
                    path.moveTo(px, py)
                    for (point in segment.drop(1)) {
                        val nx = x(point.timeMs)
                        val ny = y(point.rate)
                        val mid = (px + nx) / 2
                        path.cubicTo(mid, py, mid, ny, nx, ny)
                        px = nx
                        py = ny
                    }
                    canvas.drawPath(path, line)
                }
            }
        }
    }
}
