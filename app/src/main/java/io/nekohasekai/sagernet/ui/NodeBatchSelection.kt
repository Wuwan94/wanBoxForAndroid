// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet.ui

/**
 * 批 B-1：节点页「多选批量」模式的已选集合（纯 Kotlin，界面线程使用）。
 *
 * - 与节点选择器的 `ConfigurationFragment.multiSelect` 构造参数无关，只描述主节点页的批量勾选；
 * - 全选 / 取消全选 / 反选只作用于传入的「当前可见」列表（当前分组 + 搜索过滤后的结果），
 *   已选集合跨分组、跨搜索累积；
 * - 勾选不写数据库、不切换节点。
 */
class NodeBatchSelection {
    private val selected = LinkedHashSet<Long>()

    val size get() = selected.size

    fun contains(id: Long) = id in selected

    fun ids(): Set<Long> = selected.toSet()

    /** 切换一个节点；返回切换后是否已选。 */
    fun toggle(id: Long): Boolean = if (selected.remove(id)) false else selected.add(id)

    fun clear() = selected.clear()

    /** 全选：把当前可见的全部加入，不影响其它已选。 */
    fun selectAll(visibleIds: List<Long>) {
        selected.addAll(visibleIds)
    }

    /** 取消全选：只移除当前可见里已选的，不在当前列表里的已选保留。 */
    fun clearVisible(visibleIds: List<Long>) {
        selected.removeAll(visibleIds.toSet())
    }

    /** 反选：只翻转当前可见的。 */
    fun invert(visibleIds: List<Long>) {
        for (id in visibleIds.distinct()) toggle(id)
    }

    /** 节点被删除后，去掉已不存在的 id。 */
    fun retain(existing: Set<Long>) {
        selected.retainAll(existing)
    }

    /**
     * 批量动作的目标顺序：先按当前可见列表的顺序列出其中已选的，
     * 再追加不在当前列表里的已选（按 id 升序）；结果不重复。
     */
    fun orderedSelected(visibleOrder: List<Long>): List<Long> {
        val visible = visibleOrder.distinct().filter { it in selected }
        val shown = visible.toSet()
        return visible + selected.filter { it !in shown }.sorted()
    }

    /** 已选中不在当前可见列表里的数量（「已选 N（含其他分组 M）」的 M）。 */
    fun otherCount(visibleOrder: List<Long>): Int = size - visibleOrder.toSet().count { it in selected }
}
