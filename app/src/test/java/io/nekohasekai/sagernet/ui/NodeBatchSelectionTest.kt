// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 批 B-1：节点页多选批量模式的纯选择模型——只作用于当前可见、跨分组累积、按列表顺序输出。 */
class NodeBatchSelectionTest {
    @Test fun toggleAddsAndRemoves() {
        val s = NodeBatchSelection()
        assertEquals(0, s.size)
        s.toggle(3); s.toggle(1)
        assertTrue(s.contains(3)); assertTrue(s.contains(1)); assertEquals(2, s.size)
        s.toggle(3)
        assertFalse(s.contains(3)); assertEquals(1, s.size)
    }

    @Test fun selectAllOnlyAddsVisibleAndKeepsOthers() {
        val s = NodeBatchSelection()
        s.toggle(99) // 另一分组里已选
        s.selectAll(listOf(1, 2, 3))
        assertEquals(setOf(1L, 2L, 3L, 99L), s.ids())
        // 幂等
        s.selectAll(listOf(1, 2, 3))
        assertEquals(4, s.size)
    }

    @Test fun clearVisibleOnlyRemovesVisible() {
        val s = NodeBatchSelection()
        s.selectAll(listOf(1, 2, 3)); s.toggle(99)
        s.clearVisible(listOf(2, 3, 4))
        assertEquals(setOf(1L, 99L), s.ids())
    }

    @Test fun invertOnlyFlipsVisible() {
        val s = NodeBatchSelection()
        s.toggle(1); s.toggle(99)
        s.invert(listOf(1, 2, 3))
        assertEquals(setOf(2L, 3L, 99L), s.ids())
        s.invert(listOf(1, 2, 3))
        assertEquals(setOf(1L, 99L), s.ids())
    }

    @Test fun searchFilteredVisibleListLimitsBulkActions() {
        val s = NodeBatchSelection()
        // 当前分组 1..6，搜索后只剩 2、4
        s.selectAll(listOf(2, 4))
        assertEquals(setOf(2L, 4L), s.ids())
        // 清空搜索后反选全部可见：2、4 取消，其余加入
        s.invert(listOf(1, 2, 3, 4, 5, 6))
        assertEquals(setOf(1L, 3L, 5L, 6L), s.ids())
    }

    @Test fun selectionAccumulatesAcrossGroups() {
        val s = NodeBatchSelection()
        s.selectAll(listOf(1, 2)) // 分组 A
        s.selectAll(listOf(10, 11)) // 切到分组 B
        assertEquals(4, s.size)
        assertEquals(2, s.otherCount(listOf(10, 11, 12)))
        assertEquals(0, s.otherCount(listOf(1, 2, 10, 11)))
    }

    @Test fun orderedSelectedFollowsVisibleOrderThenOthersByIdAndIsDistinct() {
        val s = NodeBatchSelection()
        listOf(50L, 7L, 3L, 20L, 9L).forEach(s::toggle)
        // 当前列表顺序 9, 1, 3, 20（重复的 3 只出现一次）；不在当前列表里的 50、7 追加在后，按 id 升序
        assertEquals(listOf(9L, 3L, 20L, 7L, 50L), s.orderedSelected(listOf(9, 1, 3, 20, 3)))
        assertEquals(listOf(3L, 7L, 9L, 20L, 50L), s.orderedSelected(emptyList()))
    }

    @Test fun clearEmptiesEverything() {
        val s = NodeBatchSelection()
        s.selectAll(listOf(1, 2, 3)); s.toggle(99)
        s.clear()
        assertEquals(0, s.size); assertEquals(emptyList<Long>(), s.orderedSelected(listOf(1, 2)))
    }

    @Test fun retainDropsDeletedIds() {
        val s = NodeBatchSelection()
        s.selectAll(listOf(1, 2, 3))
        s.retain(setOf(1, 3, 8))
        assertEquals(setOf(1L, 3L), s.ids())
    }
}
