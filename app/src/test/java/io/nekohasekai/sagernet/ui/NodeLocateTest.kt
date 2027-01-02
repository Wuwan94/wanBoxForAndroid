// @author 雾晚
package io.nekohasekai.sagernet.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/** 批 A-1：「定位当前节点」只决定滚不滚、高不高亮，不改任何选择或排序。 */
class NodeLocateTest {
    @Test fun noSelectionOrMissingRowIsUnavailable() {
        assertEquals(NodeLocatePlan.Unavailable, NodeLocate.plan(hasSelection = false, indexInVisibleList = 3, firstVisible = 0, lastVisible = 9))
        assertEquals(NodeLocatePlan.Unavailable, NodeLocate.plan(hasSelection = true, indexInVisibleList = -1, firstVisible = 0, lastVisible = 9))
    }

    @Test fun rowAlreadyOnScreenOnlyHighlights() {
        assertEquals(NodeLocatePlan.HighlightOnly, NodeLocate.plan(true, 0, 0, 9))
        assertEquals(NodeLocatePlan.HighlightOnly, NodeLocate.plan(true, 9, 0, 9))
        assertEquals(NodeLocatePlan.HighlightOnly, NodeLocate.plan(true, 5, 5, 5))
    }

    @Test fun rowOffScreenScrolls() {
        assertEquals(NodeLocatePlan.ScrollTo(10), NodeLocate.plan(true, 10, 0, 9))
        assertEquals(NodeLocatePlan.ScrollTo(2), NodeLocate.plan(true, 2, 3, 12))
    }

    @Test fun unknownVisibleRangeScrolls() {
        // LayoutManager 还没有布局时 findFirstVisibleItemPosition() == NO_POSITION (-1)
        assertEquals(NodeLocatePlan.ScrollTo(0), NodeLocate.plan(true, 0, -1, -1))
        assertEquals(NodeLocatePlan.ScrollTo(4), NodeLocate.plan(true, 4, -1, 7))
    }
}
