// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet.ui

import io.nekohasekai.sagernet.ui.LogcatFilter.Level
import io.nekohasekai.sagernet.ui.LogcatFilter.LevelFilter
import io.nekohasekai.sagernet.ui.LogcatFilter.Line
import io.nekohasekai.sagernet.ui.LogcatFilter.Query
import io.nekohasekai.sagernet.ui.LogcatFilter.Section
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 批 C-1：日志筛选/搜索纯逻辑模型。 */
class LogcatFilterTest {
    private val appError = Line("01-01 00:00:01 ERROR[1] Dial failed", Level.ERROR, Section.APP_LOG)
    private val appWarn = Line("01-01 00:00:02 WARN[1] Slow Dial", Level.WARN, Section.APP_LOG)
    private val appInfo = Line("01-01 00:00:03 INFO[1] connected", Level.INFO, Section.APP_LOG)
    private val appPlain = Line("plain line", Level.OTHER, Section.APP_LOG)
    private val moduleError = Line("--  disconnect_wifi  [disconnect_wifi]", Level.ERROR, Section.MODULE_EVENTS)
    private val moduleInfo = Line("01-01 00:00:00  reconnected  [reconnect_ok]", Level.INFO, Section.MODULE_EVENTS)
    private val lines = listOf(appError, appWarn, appInfo, appPlain, moduleError, moduleInfo)

    @Test fun moduleEventLevelsMatchColoringRules() {
        assertEquals(Level.ERROR, LogcatFilter.levelOfModuleEvent("disconnect_timeout"))
        assertEquals(Level.ERROR, LogcatFilter.levelOfModuleEvent("core_exit_crash"))
        assertEquals(Level.ERROR, LogcatFilter.levelOfModuleEvent("rate_limit"))
        assertEquals(Level.ERROR, LogcatFilter.levelOfModuleEvent("start_failed"))
        assertEquals(Level.WARN, LogcatFilter.levelOfModuleEvent("node_unhealthy"))
        assertEquals(Level.WARN, LogcatFilter.levelOfModuleEvent("health_rebuilt"))
        assertEquals(Level.WARN, LogcatFilter.levelOfModuleEvent("probe_skipped"))
        assertEquals(Level.INFO, LogcatFilter.levelOfModuleEvent("reconnect_ok"))
        assertEquals(Level.INFO, LogcatFilter.levelOfModuleEvent("core_started"))
        assertEquals(Level.INFO, LogcatFilter.levelOfModuleEvent("failover_switch"))
        assertEquals(Level.OTHER, LogcatFilter.levelOfModuleEvent("heartbeat"))
        assertEquals(Level.OTHER, LogcatFilter.levelOfModuleEvent(""))
        // 优先级：ERROR 先于 WARN/INFO。
        assertEquals(Level.ERROR, LogcatFilter.levelOfModuleEvent("disconnect_failed"))
        assertEquals(Level.INFO, LogcatFilter.levelOfModuleEvent("reconnect_started"))
    }

    @Test fun appLineLevelsMatchColoringRules() {
        assertEquals(Level.ERROR, LogcatFilter.levelOfAppLine("01-01 00:00:00 ERROR[123] boom"))
        assertEquals(Level.ERROR, LogcatFilter.levelOfAppLine("... [Error] boom"))
        assertEquals(Level.WARN, LogcatFilter.levelOfAppLine("WARN[1] slow"))
        assertEquals(Level.WARN, LogcatFilter.levelOfAppLine("x [Warning] y"))
        assertEquals(Level.INFO, LogcatFilter.levelOfAppLine("INFO[1] hello"))
        assertEquals(Level.INFO, LogcatFilter.levelOfAppLine("x [Info] y"))
        assertEquals(Level.OTHER, LogcatFilter.levelOfAppLine("plain text"))
    }

    @Test fun allKeepsEveryLineInOrder() {
        val r = LogcatFilter.filter(lines, Query())
        assertEquals(lines, r.lines)
        assertEquals(0, r.hiddenCount)
        assertEquals(lines.size, r.hitRanges.size)
        assertTrue(r.hitRanges.all { it.isEmpty() })
    }

    @Test fun levelFiltersKeepOnlyThatLevelAndHideOther() {
        val error = LogcatFilter.filter(lines, Query(level = LevelFilter.ERROR))
        assertEquals(listOf(appError, moduleError), error.lines)
        assertEquals(4, error.hiddenCount)

        val warn = LogcatFilter.filter(lines, Query(level = LevelFilter.WARN))
        assertEquals(listOf(appWarn), warn.lines)
        assertEquals(5, warn.hiddenCount)

        val info = LogcatFilter.filter(lines, Query(level = LevelFilter.INFO))
        assertEquals(listOf(appInfo, moduleInfo), info.lines)
        assertEquals(4, info.hiddenCount)

        // OTHER 只在 ALL 显示。
        val otherLevels = LevelFilter.values().filter { it != LevelFilter.ALL }
        for (level in otherLevels) {
            assertTrue(LogcatFilter.filter(lines, Query(level = level)).lines.none { it.level == Level.OTHER })
        }
        assertTrue(LogcatFilter.filter(lines, Query(level = LevelFilter.ALL)).lines.contains(appPlain))
    }

    @Test fun keywordIsCaseInsensitiveAndReportsHitRanges() {
        val r = LogcatFilter.filter(lines, Query(keyword = "dial"))
        assertEquals(listOf(appError, appWarn), r.lines)
        assertEquals(4, r.hiddenCount)
        val first = appError.text.indexOf("Dial")
        assertEquals(listOf(first..(first + 3)), r.hitRanges[0])
        val second = appWarn.text.indexOf("Dial")
        assertEquals(listOf(second..(second + 3)), r.hitRanges[1])
    }

    @Test fun keywordMatchingIgnoresDefaultLocale() {
        val old = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("tr-TR"))
            // 土耳其语默认 locale 下 'I' 的小写不是 'i'；这里必须按 Locale.ROOT 语义命中。
            val info = Line("01-01 INFO[1] info ready", Level.INFO, Section.APP_LOG)
            val r = LogcatFilter.filter(listOf(info), Query(keyword = "info"))
            assertEquals(listOf(info), r.lines)
            assertEquals(2, r.hitRanges[0].size)
            // 无点 ı 不应被当成 i 命中。
            val dotless = Line("ınfo line", Level.OTHER, Section.APP_LOG)
            assertTrue(LogcatFilter.filter(listOf(dotless), Query(keyword = "info")).lines.isEmpty())
        } finally {
            Locale.setDefault(old)
        }
    }

    @Test fun multiWordKeywordRequiresEveryWord() {
        val both = LogcatFilter.filter(lines, Query(keyword = "dial slow"))
        assertEquals(listOf(appWarn), both.lines)
        assertEquals(2, both.hitRanges[0].size)
        assertTrue(LogcatFilter.filter(lines, Query(keyword = "dial connected")).lines.isEmpty())
    }

    @Test fun keywordCombinesWithLevelFilter() {
        val r = LogcatFilter.filter(lines, Query(level = LevelFilter.ERROR, keyword = "dial"))
        assertEquals(listOf(appError), r.lines)
        assertEquals(lines.size - 1, r.hiddenCount)
    }

    @Test fun hitRangesMergeOverlapsAndSortByStart() {
        val merged = LogcatFilter.hitRanges("aaa", listOf("aa", "aa"))
        assertEquals(listOf(0..2), merged)
        val sorted = LogcatFilter.hitRanges("foo bar foo", listOf("foo", "bar"))
        assertEquals(listOf(0..2, 4..6, 8..10), sorted)
        assertTrue(LogcatFilter.hitRanges("abc", emptyList()).isEmpty())
        assertTrue(LogcatFilter.hitRanges("abc", listOf("zzz")).isEmpty())
    }

    @Test fun blankKeywordBehavesLikeNoKeyword() {
        val r = LogcatFilter.filter(lines, Query(keyword = "   \t  "))
        assertEquals(lines, r.lines)
        assertEquals(0, r.hiddenCount)
        assertTrue(r.hitRanges.all { it.isEmpty() })
    }

    @Test fun emptyResultReportsAllHidden() {
        val r = LogcatFilter.filter(lines, Query(level = LevelFilter.ERROR, keyword = "zzz-no-such"))
        assertTrue(r.lines.isEmpty())
        assertEquals(lines.size, r.hiddenCount)
        assertTrue(r.hitRanges.isEmpty())
        assertTrue(LogcatFilter.visibleSections(r).isEmpty())
    }

    @Test fun sectionTitlesOnlyForNonEmptySections() {
        assertEquals(listOf(Section.MODULE_EVENTS, Section.APP_LOG), LogcatFilter.visibleSections(LogcatFilter.filter(lines, Query())))
        assertEquals(listOf(Section.APP_LOG), LogcatFilter.visibleSections(LogcatFilter.filter(lines, Query(level = LevelFilter.WARN))))
        assertEquals(listOf(Section.MODULE_EVENTS), LogcatFilter.visibleSections(LogcatFilter.filter(lines, Query(keyword = "disconnect_wifi"))))
        assertEquals(listOf(Section.MODULE_EVENTS, Section.APP_LOG), LogcatFilter.visibleSections(LogcatFilter.filter(lines, Query(keyword = "connected"))))
    }

    @Test fun countNewLinesComparesSnapshots() {
        val a = Line("a", Level.OTHER, Section.APP_LOG)
        val b = Line("b", Level.OTHER, Section.APP_LOG)
        val c = Line("c", Level.OTHER, Section.APP_LOG)
        val d = Line("d", Level.OTHER, Section.APP_LOG)
        assertEquals(0, LogcatFilter.countNewLines(listOf(a, b), listOf(a, b)))
        assertEquals(2, LogcatFilter.countNewLines(listOf(a, b), listOf(a, b, c, d)))
        // 环形缓冲：旧行被挤掉不算新行，只数真正新增的。
        assertEquals(1, LogcatFilter.countNewLines(listOf(a, b), listOf(b, c)))
        assertEquals(2, LogcatFilter.countNewLines(emptyList(), listOf(a, b)))
        assertEquals(0, LogcatFilter.countNewLines(listOf(a, b), emptyList()))
    }
}
