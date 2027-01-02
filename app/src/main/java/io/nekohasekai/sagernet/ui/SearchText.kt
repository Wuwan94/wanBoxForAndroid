// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet.ui

import java.util.Locale

/**
 * 本地搜索的大小写归一：固定 [Locale.ROOT]，不随系统语言变化（土耳其语 `I → ı` 等）。
 * 规则页（[RuleListView]）与节点页搜索共用（preview.6 复审 P3-6）。
 */
internal object SearchText {
    fun lower(text: String): String = text.lowercase(Locale.ROOT)

    /** 节点页搜索：[query] 须已用 [lower] 归一；空查询全部命中。 */
    fun nodeMatches(query: String, name: String, type: String, address: String): Boolean =
        query.isEmpty() || lower(name).contains(query) || lower(type).contains(query) || lower(address).contains(query)
}
