// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet.ui

/**
 * UI 全面重设计批次 5：规则页的纯视图逻辑（搜索过滤、摘要计数、拖拽是否允许）。
 *
 * 规则的匹配语义与顺序不变：列表顺序就是 `userOrder`，自上而下先命中先生效。
 * 搜索只是本地显示过滤；过滤中禁止拖拽和滑动删除，避免在部分列表上改写全局顺序。
 */
object RuleListView {
    data class Row(val name: String, val summary: String, val outbound: String, val enabled: Boolean)
    data class Summary(val total: Int, val enabled: Int)

    fun normalize(query: String?): String = query?.trim()?.let(SearchText::lower).orEmpty()

    fun matches(query: String?, row: Row): Boolean {
        val q = normalize(query)
        if (q.isEmpty()) return true
        return q.split(Regex("\\s+")).all { token ->
            SearchText.lower(row.name).contains(token) || SearchText.lower(row.summary).contains(token) ||
                SearchText.lower(row.outbound).contains(token)
        }
    }

    /** 返回显示的规则在完整列表中的下标；priority = 下标 + 1。 */
    fun visibleIndices(query: String?, rows: List<Row>): List<Int> =
        rows.indices.filter { matches(query, rows[it]) }

    fun summary(rows: List<Row>) = Summary(rows.size, rows.count { it.enabled })

    enum class UndoNotify { INSERT, DATASET_CHANGED }

    /**
     * 撤销删除后的列表通知方式：未过滤时按全局下标逐条 notifyItemInserted（原有行为）；
     * 过滤中被撤回的规则可能不在显示列表里，全局下标与 itemCount 不一致，改为整表刷新（preview.6 复审 P3-7）。
     */
    fun undoNotifyMode(query: String?): UndoNotify =
        if (normalize(query).isEmpty()) UndoNotify.INSERT else UndoNotify.DATASET_CHANGED

    /** 只有未过滤时才允许拖拽排序与滑动删除。 */
    fun reorderAllowed(query: String?): Boolean = normalize(query).isEmpty()
}
