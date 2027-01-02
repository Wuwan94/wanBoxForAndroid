// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet.ui

/**
 * 批 C-1：日志页「暂停 / ERROR·WARN·INFO 筛选 / 关键字搜索高亮 / 复制筛选结果」的纯逻辑模型。
 *
 * - 级别判定与日志页原有两条着色规则同源（模块事件按 code、应用日志按行内级别标记），
 *   抽到这里供着色与过滤共用，避免两处漂移；
 * - 关键字大小写不敏感且固定 [java.util.Locale.ROOT] 语义（用 `indexOf(ignoreCase = true)`，
 *   逐字符忽略大小写、不随系统语言变化，且不会像整体 lowercase 那样改变下标）；
 * - 不碰 Android 资源与视图，可在 JVM 单测直接验证。
 */
object LogcatFilter {
    enum class Level { ERROR, WARN, INFO, OTHER }

    enum class LevelFilter { ALL, ERROR, WARN, INFO }

    enum class Section { MODULE_EVENTS, APP_LOG }

    /** 一行日志：展示文本（不含换行）、级别、所属分区。 */
    data class Line(val text: String, val level: Level, val section: Section)

    data class Query(val level: LevelFilter = LevelFilter.ALL, val keyword: String = "")

    /**
     * [lines] 为按原顺序保留的可见行；[hiddenCount] 为被级别或关键字隐藏的行数；
     * [hitRanges] 与 [lines] 一一对应，每项是该行内合并后的关键字命中区间（无命中为空表）。
     */
    data class Result(
        val lines: List<Line>,
        val hiddenCount: Int,
        val hitRanges: List<List<IntRange>>,
    )

    private val WHITESPACE = Regex("\\s+")

    /** 模块事件 code → 级别：与 LogcatFragment 原着色判定逐条一致。 */
    fun levelOfModuleEvent(code: String): Level = when {
        code.startsWith("disconnect_") || code.startsWith("core_exit_") ||
            code.contains("limit") || code.contains("failed") -> Level.ERROR
        code == "node_unhealthy" || code.contains("rebuil") || code.contains("skipped") -> Level.WARN
        code.startsWith("reconnect_") || code.contains("started") || code.contains("failover") -> Level.INFO
        else -> Level.OTHER
    }

    /** 应用日志行 → 级别：与 LogcatFragment 原着色判定逐条一致。 */
    fun levelOfAppLine(line: String): Level = when {
        line.contains("ERROR[") || line.contains(" [Error]") -> Level.ERROR
        line.contains("WARN[") || line.contains(" [Warning]") -> Level.WARN
        line.contains("INFO[") || line.contains(" [Info]") -> Level.INFO
        else -> Level.OTHER
    }

    /** 关键字按空白拆词，去掉空词；保持输入顺序。 */
    fun keywords(keyword: String): List<String> =
        keyword.trim().split(WHITESPACE).filter { it.isNotEmpty() }

    /**
     * Locale.ROOT 语义的大小写不敏感查找：逐字符 `Character.toLowerCase`（与 Locale.ROOT 小写一致，
     * 不受土耳其语 `I → ı` 影响；且不做长度会变化的整体 lowercase，命中下标与原文一一对应）。
     * 找不到返回 -1。
     */
    internal fun indexOfIgnoreCase(text: String, token: String, from: Int = 0): Int {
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

    /**
     * 在 [text] 中找出所有 [tokens] 的出现位置（大小写不敏感），合并重叠区间并按起点排序。
     * 空 token 列表或无命中返回空表。
     */
    fun hitRanges(text: String, tokens: List<String>): List<IntRange> {
        val raw = ArrayList<IntRange>()
        for (token in tokens) {
            if (token.isEmpty()) continue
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
            if (r.first <= end) {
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

    private fun matchesLevel(level: Level, filter: LevelFilter): Boolean = when (filter) {
        LevelFilter.ALL -> true
        LevelFilter.ERROR -> level == Level.ERROR
        LevelFilter.WARN -> level == Level.WARN
        LevelFilter.INFO -> level == Level.INFO
    }

    /**
     * 级别：ALL 显示全部（含 OTHER）；ERROR/WARN/INFO 只显示该级别，OTHER 仅在 ALL 出现。
     * 关键字：拆词后多词 AND（每个词都要在该行出现），大小写不敏感；结果保持原始顺序。
     */
    fun filter(lines: List<Line>, q: Query): Result {
        val tokens = keywords(q.keyword)
        val visible = ArrayList<Line>(lines.size)
        val ranges = ArrayList<List<IntRange>>(lines.size)
        for (line in lines) {
            if (!matchesLevel(line.level, q.level)) continue
            if (tokens.isEmpty()) {
                visible.add(line)
                ranges.add(emptyList())
            } else {
                if (!tokens.all { indexOfIgnoreCase(line.text, it) >= 0 }) continue
                visible.add(line)
                ranges.add(hitRanges(line.text, tokens))
            }
        }
        return Result(visible, lines.size - visible.size, ranges)
    }

    /** 渲染时只输出有可见行的分区标题；顺序固定为「模块事件」→「应用日志」。 */
    fun visibleSections(result: Result): List<Section> =
        listOf(Section.MODULE_EVENTS, Section.APP_LOG).filter { section ->
            result.lines.any { it.section == section }
        }

    /**
     * 暂停期间估算「新到的行数」：当前快照里出现次数多于冻结快照的行（按展示文本做多重集差）。
     * 冻结快照为空时全部算新行；当前快照为空返回 0。
     */
    fun countNewLines(previous: List<Line>, current: List<Line>): Int {
        if (current.isEmpty()) return 0
        val remaining = HashMap<String, Int>(previous.size)
        for (line in previous) remaining[line.text] = (remaining[line.text] ?: 0) + 1
        var added = 0
        for (line in current) {
            val left = remaining[line.text] ?: 0
            if (left > 0) remaining[line.text] = left - 1 else added++
        }
        return added
    }
}
