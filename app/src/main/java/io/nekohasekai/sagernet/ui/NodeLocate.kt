// @author 雾晚
package io.nekohasekai.sagernet.ui

/** 批 A-1「定位当前节点」的决策结果；只描述滚动/高亮，不碰选择、排序或持久状态。 */
sealed interface NodeLocatePlan {
    /** 没有选中节点，或选中节点不在当前列表里。 */
    object Unavailable : NodeLocatePlan

    /** 目标行已在可视区：只高亮，不滚动。 */
    object HighlightOnly : NodeLocatePlan

    /** 目标行在可视区外（或可视区未知）：先滚动到 [index] 再高亮。 */
    data class ScrollTo(val index: Int) : NodeLocatePlan
}

object NodeLocate {
    /** 可视区取自 LayoutManager.findFirst/LastVisibleItemPosition()；未布局时为 -1。 */
    fun plan(hasSelection: Boolean, indexInVisibleList: Int, firstVisible: Int, lastVisible: Int): NodeLocatePlan = when {
        !hasSelection || indexInVisibleList < 0 -> NodeLocatePlan.Unavailable
        firstVisible >= 0 && indexInVisibleList in firstVisible..lastVisible -> NodeLocatePlan.HighlightOnly
        else -> NodeLocatePlan.ScrollTo(indexInVisibleList)
    }
}
