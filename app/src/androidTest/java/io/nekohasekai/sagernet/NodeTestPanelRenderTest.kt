// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.view.View
import android.widget.TextView
import androidx.test.platform.app.InstrumentationRegistry
import io.nekohasekai.sagernet.ui.NodeTestBatch
import io.nekohasekai.sagernet.ui.NodeTestDistributionView
import io.nekohasekai.sagernet.ui.NodeTestPanel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * 批 A-2：直接 inflate 底部测速面板并绑定三种快照（运行中 / 完成 / 已停止），不依赖网络与服务。
 * 截图写到 minimal-ui/node-test-panel-render-*.webp（整屏截图见 NodeTestPanelUiTest）。
 */
class NodeTestPanelRenderTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    private fun batch(): NodeTestBatch = NodeTestBatch(
        (1..8).map { NodeTestBatch.Target(it.toLong(), "节点 %02d".format(it)) }, NodeTestBatch.Kind.URL_TEST, "订阅 A", startedAt = 0L,
    )

    @Test fun panelRendersRunningFinishedAndStoppedSnapshots() {
        // 发布通道的 app 经 R8 缩减，NodeTestBatch.markOk 等仅测试调用的方法被内联/移除（NoSuchMethodError），
        // 与 OverviewRenderTest 一样只在调试通道出渲染证据。
        assumeTrue("node test panel render check runs in the debug lane only", BuildConfig.DEBUG)
        instrumentation.runOnMainSync {
            val context = ContextThemeWrapper(instrumentation.targetContext, R.style.Theme_SagerNet)
            val root = LayoutInflater.from(context).inflate(R.layout.layout_node_test_panel, null, false)
            var toggles = 0
            val panel = NodeTestPanel(root, object : NodeTestPanel.Actions {
                override fun onToggle() { toggles++ }
                override fun onMinimize() = Unit
                override fun onStop() = Unit
                override fun onRetryFailed() = Unit
                override fun onSortByDelay() = Unit
                override fun onClose() = Unit
            })
            fun text(id: Int) = root.findViewById<TextView>(id).text.toString()
            fun visible(id: Int) = root.findViewById<View>(id).visibility == View.VISIBLE
            val density = context.resources.displayMetrics.density
            fun layout() {
                val width = (360 * density).toInt()
                root.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
                root.layout(0, 0, root.measuredWidth, root.measuredHeight)
            }
            fun capture(name: String) {
                layout()
                val bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
                root.draw(Canvas(bitmap))
                val dir = File(
                    InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")?.let(::File)
                        ?: context.getExternalFilesDir(null) ?: context.filesDir,
                    "minimal-ui",
                ).apply { mkdirs() }
                File(dir, "$name.webp").outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.WEBP_LOSSLESS, 100, it)) }
                bitmap.recycle()
            }

            // 运行中：只有「最小化 / 停止」。
            val running = batch().apply { markOk(1, 42); markOk(2, 180); markFailed(3, NodeTestBatch.FailureKind.TIMEOUT) }
            panel.render(running.snapshot(now = 3_000L), expanded = true)
            assertTrue(root.visibility == View.VISIBLE)
            assertEquals(context.getString(R.string.test_panel_title_url, "订阅 A"), text(R.id.test_panel_title))
            assertTrue(text(R.id.test_panel_caption).startsWith(context.getString(R.string.test_panel_progress, 3, 8)))
            assertEquals("2\n" + context.getString(R.string.test_panel_ok), text(R.id.test_panel_ok))
            assertEquals("1\n" + context.getString(R.string.test_panel_failed), text(R.id.test_panel_failed))
            assertTrue(visible(R.id.test_panel_minimize)); assertTrue(visible(R.id.test_panel_stop))
            assertFalse(visible(R.id.test_panel_retry)); assertFalse(visible(R.id.test_panel_sort)); assertFalse(visible(R.id.test_panel_close))
            assertFalse(visible(R.id.test_panel_dismiss))
            assertEquals(context.getString(R.string.test_panel_failure_timeout, 1), text(R.id.test_panel_failures))
            layout()
            val histogram = root.findViewById<NodeTestDistributionView>(R.id.test_panel_histogram)
            assertEquals((88 * density).toInt(), histogram.height)
            assertEquals(10, histogram.bucketCount())
            assertEquals(View.IMPORTANT_FOR_ACCESSIBILITY_NO, histogram.importantForAccessibility)
            capture("node-test-panel-render-running")

            // 收起（最小化）：只剩一行条。
            panel.render(running.snapshot(now = 3_000L), expanded = false)
            assertFalse(visible(R.id.test_panel_details)); assertTrue(visible(R.id.test_panel_progress))
            assertEquals(context.getString(R.string.test_panel_expand_desc), root.findViewById<View>(R.id.test_panel_toggle).contentDescription)
            root.findViewById<View>(R.id.test_panel_toggle).performClick()
            assertEquals(1, toggles)

            // 完成：重试失败 (N) / 按延迟排序（仅本次）/ 关闭；数字相加等于总数。
            val done = batch().apply {
                markOk(1, 42); markOk(2, 180); markOk(3, 2_400); markFailed(4, NodeTestBatch.FailureKind.TIMEOUT)
                markFailed(5, NodeTestBatch.FailureKind.DNS); markSkipped(6); markOk(7, 61); markFailed(8, NodeTestBatch.FailureKind.REFUSED)
                finish(12_300L)
            }
            val s = done.snapshot(now = 20_000L)
            assertEquals(s.total, s.ok + s.failed + s.skipped)
            panel.render(s, expanded = true)
            assertEquals(context.getString(R.string.test_panel_title_done, 4, 3, 1, "12.3"), text(R.id.test_panel_title))
            assertFalse(visible(R.id.test_panel_minimize)); assertFalse(visible(R.id.test_panel_stop))
            assertTrue(visible(R.id.test_panel_retry)); assertTrue(visible(R.id.test_panel_sort)); assertTrue(visible(R.id.test_panel_close))
            assertTrue(visible(R.id.test_panel_dismiss))
            assertEquals(context.getString(R.string.test_panel_retry_failed, 3), text(R.id.test_panel_retry))
            assertTrue(text(R.id.test_panel_fastest).contains(context.getString(R.string.test_panel_fastest_item, "节点 01", 42)))
            assertEquals(s.fastest.size + 1, text(R.id.test_panel_fastest).lines().size)
            capture("node-test-panel-render-done")

            // 全部成功：重试隐藏。
            val allOk = batch().apply { (1L..8L).forEach { markOk(it, 30) }; finish(1_000L) }
            panel.render(allOk.snapshot(now = 1_000L), expanded = true)
            assertFalse(visible(R.id.test_panel_retry)); assertTrue(root.findViewById<View>(R.id.test_panel_sort).isEnabled)

            // 已停止：成功 / 失败 / 未测；没有成功结果时排序禁用。
            val stopped = batch().apply { markFailed(1, NodeTestBatch.FailureKind.OTHER); markRunning(2); cancel(now = 5_000L) }
            panel.render(stopped.snapshot(now = 6_000L), expanded = true)
            assertEquals(context.getString(R.string.test_panel_title_stopped, 0, 1, 7), text(R.id.test_panel_title))
            assertFalse(root.findViewById<View>(R.id.test_panel_sort).isEnabled)
            assertEquals(context.getString(R.string.test_panel_no_fastest), text(R.id.test_panel_fastest))

            panel.render(null, expanded = true)
            assertEquals(View.GONE, root.visibility)
        }
    }
}
