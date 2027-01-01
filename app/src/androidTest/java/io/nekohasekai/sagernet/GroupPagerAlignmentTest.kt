// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet

import android.content.Intent
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.recyclerview.widget.RecyclerView
import androidx.test.platform.app.InstrumentationRegistry
import androidx.viewpager2.widget.ViewPager2
import io.nekohasekai.sagernet.ui.GroupPagerAligner
import io.nekohasekai.sagernet.ui.MainActivity
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * preview.6 复审 P2-1 回归：焦点留在屏外相邻页时，分组页宽度变化触发的重新布局以带焦点的页为锚点保持其旧坐标，
 * 当前页被排到两页之间；这条路径不产生滚动回调。独立 ViewPager2（不依赖节点数据与主题重建），复现 CI 现场的
 * 形状：窄宽度 [NARROW] 下停在第 1 页，焦点放到第 0 页，放宽到 [WIDE]，当前页应停在 left = WIDE - NARROW。
 */
class GroupPagerAlignmentTest {

    /** 对照：未装巡检时，框架路径确实把当前页留在两页之间（复现根因；框架行为若变化则跳过而不是失败）。 */
    @Test fun focusAnchoredResizeLeavesBarePagerBetweenPages() {
        assumeTrue("group pager alignment check runs in the debug lane only", BuildConfig.DEBUG)
        val result = runScenario(installAligner = false)
        assumeTrue("framework did not reproduce the focus-anchored offset: $result", result.left == WIDE - NARROW)
    }

    @Test fun alignerSnapsCurrentPageBackAfterFocusAnchoredResize() {
        assumeTrue("group pager alignment check runs in the debug lane only", BuildConfig.DEBUG)
        val result = runScenario(installAligner = true)
        assertEquals("current page must be aligned after the focus-anchored relayout: $result", 0, result.left)
    }

    private data class Outcome(val left: Int?, val current: Int, val scrollState: Int, val focusBeforeResize: Boolean, val focusAfter: Boolean, val pages: String)

    private fun runScenario(installAligner: Boolean): Outcome {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val activity = instrumentation.startActivitySync(
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ) as MainActivity
        var host: FrameLayout? = null
        try {
            lateinit var pager: ViewPager2
            lateinit var focusTarget: View
            var focusBeforeResize = false
            instrumentation.runOnMainSync {
                pager = ViewPager2(activity).apply {
                    offscreenPageLimit = 1
                    adapter = PageAdapter()
                }
                val overlay = FrameLayout(activity).apply {
                    elevation = 1000f
                    addView(pager, FrameLayout.LayoutParams(NARROW, HEIGHT))
                }
                host = overlay
                activity.addContentView(overlay, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
                if (installAligner) GroupPagerAligner(pager).install()
                pager.setCurrentItem(1, false)
            }
            awaitMain(instrumentation, 5_000) { pageLeft(pager, 1) == 0 && pageLeft(pager, 0) == -NARROW }
            instrumentation.runOnMainSync {
                val page0 = checkNotNull(innerList(pager).layoutManager?.findViewByPosition(0)) as ViewGroup
                focusTarget = page0.getChildAt(0)
                check(focusTarget.requestFocus()) { "focus target refused focus" }
                focusBeforeResize = focusTarget.isFocused
                pager.layoutParams = pager.layoutParams.apply { width = WIDE }
            }
            // 巡检在下一帧对齐；给足几帧后取样（对照组停留不变）。
            awaitMain(instrumentation, 2_000) { pager.width == WIDE && pageLeft(pager, 1) == 0 }
            SystemClock.sleep(300)
            instrumentation.waitForIdleSync()
            var outcome: Outcome? = null
            instrumentation.runOnMainSync {
                val inner = innerList(pager)
                val pages = (0 until inner.childCount).joinToString(";") { i ->
                    val child = inner.getChildAt(i)
                    "pos=${inner.getChildAdapterPosition(child)}@left=${child.left},w=${child.width}"
                }
                outcome = Outcome(pageLeft(pager, 1), pager.currentItem, pager.scrollState, focusBeforeResize, focusTarget.isFocused, pages)
            }
            return checkNotNull(outcome).also {
                android.util.Log.i("GroupPagerAlignmentTest", "installAligner=$installAligner outcome=$it")
            }
        } finally {
            instrumentation.runOnMainSync {
                (host?.parent as? ViewGroup)?.removeView(host)
                activity.finish()
            }
        }
    }

    private fun innerList(pager: ViewPager2) = pager.getChildAt(0) as RecyclerView

    private fun pageLeft(pager: ViewPager2, position: Int): Int? =
        innerList(pager).layoutManager?.findViewByPosition(position)?.left

    private fun awaitMain(instrumentation: android.app.Instrumentation, timeoutMs: Long, predicate: () -> Boolean): Boolean {
        val deadline = SystemClock.uptimeMillis() + timeoutMs
        while (SystemClock.uptimeMillis() < deadline) {
            var ok = false
            instrumentation.runOnMainSync { ok = predicate() }
            if (ok) return true
            SystemClock.sleep(50)
        }
        return false
    }

    private class PageAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        override fun getItemCount() = 3
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val page = FrameLayout(parent.context).apply {
                layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                addView(View(parent.context).apply {
                    isFocusable = true
                    isFocusableInTouchMode = true
                }, FrameLayout.LayoutParams(100, 100))
            }
            return object : RecyclerView.ViewHolder(page) {}
        }
        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) = Unit
    }

    private companion object {
        const val NARROW = 600
        const val WIDE = 1000
        const val HEIGHT = 400
    }
}
