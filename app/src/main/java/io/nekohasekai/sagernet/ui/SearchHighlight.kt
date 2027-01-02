// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet.ui

/**
 * 批 C-2：设置搜索命中词高亮的纯逻辑。
 *
 * - 固定 Locale.ROOT 大小写语义：逐字符 `Character.toLowerCase` 比较，不受土耳其语 `I → ı` 影响，
 *   也不会像整体 lowercase 那样改变下标（`İ` 小写会变两个码点），命中区间可直接用于原文着色；
 * - `query.trim()` 按空白拆词、去重、忽略空词；每个词在 text 中所有出现位置；
 * - 合并重叠与相邻区间，按起点排序；空 query 或无命中返回空表。
 * - 不碰 Android 资源与视图，可在 JVM 单测直接验证。
 */
object SearchHighlight {
    private val WHITESPACE = Regex("\\s+")

    /** 拆词：trim 后按空白拆分、去空词、去重（保持首次出现顺序）。 */
    fun tokens(query: String): List<String> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return emptyList()
        val out = LinkedHashSet<String>()
        for (token in trimmed.split(WHITESPACE)) {
            if (token.isNotEmpty()) out.add(token)
        }
        return out.toList()
    }

    /** Locale.ROOT 语义的大小写不敏感查找；找不到返回 -1。 */
    private fun indexOfIgnoreCase(text: String, token: String, from: Int): Int {
        if (token.isEmpty()) return -1
        val max = text.length - token.length
        var i = from.coerceAtLeast(0)
        while (i <= max) {
            var j = 0
            while (j < token.length &&
                Character.toLowerCase(text[i + j]) == Character.toLowerCase(token[j])) j++
            if (j == token.length) return i
            i++
        }
        return -1
    }

    /** 在 [text] 中找出所有 [query] 词的命中区间：合并重叠/相邻，按起点排序。 */
    fun highlightRanges(text: String, query: String): List<IntRange> {
        val tokens = tokens(query)
        if (tokens.isEmpty() || text.isEmpty()) return emptyList()
        val raw = ArrayList<IntRange>()
        for (token in tokens) {
            if (token.length > text.length) continue
            var from = 0
            while (from <= text.length - token.length) {
                val at = indexOfIgnoreCase(text, token, from)
                if (at < 0) break
                raw.add(at..(at + token.length - 1))
                from = at + 1
            }
        }
        if (raw.isEmpty()) return emptyList()
        raw.sortWith(compareBy<IntRange> { it.first }.thenBy { it.last })
        val merged = ArrayList<IntRange>(raw.size)
        var start = raw[0].first
        var end = raw[0].last
        for (i in 1 until raw.size) {
            val r = raw[i]
            if (r.first <= end + 1) {
                if (r.last > end) end = r.last
            } else {
                merged.add(start..end)
                start = r.first
                end = r.last
            }
        }
        merged.add(start..end)
        return merged
    }
}
