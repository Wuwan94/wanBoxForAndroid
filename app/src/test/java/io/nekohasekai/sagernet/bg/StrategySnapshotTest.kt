// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet.bg

import io.nekohasekai.sagernet.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * preview.1 复审 P2-1：统计页空状态文案必须区分「未连接」与
 * 「已连接但快照暂时读不到」，不能在已连接时声称没有策略组在运行。
 */
class StrategySnapshotTest {

    @Test
    fun emptyHeadlineDistinguishesNotStartedFromSnapshotUnavailable() {
        assertEquals(
            R.string.strategy_not_running,
            strategyEmptyHeadlineRes(serviceStarted = false),
        )
        assertEquals(
            R.string.strategy_snapshot_unavailable,
            strategyEmptyHeadlineRes(serviceStarted = true),
        )
    }

    @Test
    fun strategyEntryAndUnavailableStringsExistInBothLocales() {
        for (path in listOf(
            "src/main/res/values/strings.xml",
            "src/main/res/values-zh-rCN/strings.xml",
        )) {
            val text = File(path).readText()
            assertTrue(path, text.contains("name=\"strategy_stats_entry_summary\""))
            assertTrue(path, text.contains("name=\"strategy_snapshot_unavailable\""))
        }
    }
}
