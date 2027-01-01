// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet.ui

import android.view.View
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2

/**
 * 节点分组 ViewPager2 的「当前页贴齐」巡检（preview.6 复审 P2-1）。
 *
 * 根因：ViewPager2 内部 RecyclerView 每次重新布局时，LinearLayoutManager 以带焦点的子项为锚点并保持它原来的
 * 坐标（updateAnchorFromChildren → AnchorInfo.assignFromViewAndKeepVisibleRect）。焦点留在屏外相邻页
 * （例如重建后按 id 恢复焦点落到第 0 页的列表）且分组页宽度变化时，第 0 页保持旧坐标 left=-994，当前第 1 页被
 * 排到 -994 + 1440 = 446——与 CI 现场 `pages=[pos=0@left=-994;pos=1@left=446]` 一致。这条路径只是 onLayout：
 * 可见范围不变时 RecyclerView 不派发 onScrolled，ViewPager2 不经过滚动状态切换，PagerSnapHelper 也不介入，
 * 所以滚动回调类的对齐钩子都收不到。ViewPager2 的 LayoutManager 已拦截 requestChildRectangleOnScreen
 * （返回 false），矩形可见滚动不是这条偏移的来源。
 *
 * 修法：内部列表每次完成布局后检查一次，已贴齐立即返回；未贴齐且分组页空闲时下一帧对齐到当前页。
 * 连续 [MAX_LAYOUT_REALIGNS] 次布局仍未贴齐就停手（防止每帧循环），贴齐一次即恢复额度。
 */
class GroupPagerAligner(private val pager: ViewPager2) {

    private var layoutRealignBudget = MAX_LAYOUT_REALIGNS
    private var realignPosted = false

    private val innerList: RecyclerView?
        get() = pager.getChildAt(0) as? RecyclerView

    private val layoutListener = View.OnLayoutChangeListener { view, _, _, _, _, _, _, _, _ ->
        onInnerLayout(view)
    }

    fun install() {
        innerList?.addOnLayoutChangeListener(layoutListener)
    }

    /** 分组页空闲且当前页没有贴齐时对齐到当前页；返回是否发起了对齐。拖动/惯性滚动中不干预。 */
    fun realign(): Boolean {
        if (pager.scrollState != ViewPager2.SCROLL_STATE_IDLE) return false
        val list = innerList ?: return false
        val current = pager.currentItem
        if ((pager.adapter?.itemCount ?: 0) <= current) return false
        val page = list.layoutManager?.findViewByPosition(current)
        if (page != null && page.left == 0 && page.translationX == 0f) return false
        page?.translationX = 0f
        // 待定滚动位置优先于焦点锚点，偏移 0 让当前页左缘贴齐，不依赖「已可见则保持」的判断。
        (list.layoutManager as? LinearLayoutManager)?.scrollToPositionWithOffset(current, 0)
            ?: list.scrollToPosition(current)
        return true
    }

    private fun onInnerLayout(view: View) {
        if (realignPosted) return
        if (pager.scrollState != ViewPager2.SCROLL_STATE_IDLE) return
        // 当前页还没布局（数据未到、页数为 0）不是偏移，不消耗额度。
        val page = innerList?.layoutManager?.findViewByPosition(pager.currentItem) ?: return
        if (page.left == 0 && page.translationX == 0f) {
            layoutRealignBudget = MAX_LAYOUT_REALIGNS
            return
        }
        if (layoutRealignBudget <= 0) return
        layoutRealignBudget--
        realignPosted = true
        // 不在布局过程中再请求布局：下一帧再对齐。
        view.postOnAnimation {
            realignPosted = false
            realign()
        }
    }

    companion object {
        const val MAX_LAYOUT_REALIGNS = 3
    }
}
