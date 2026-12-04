// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet.group

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * E1：ZIP 里有订阅条目时，失败报告与「已添加 N 个」被吞掉。
 *
 * 修复前 ConfigurationFragment 的 when 第一分支只要 outcome.subscriptions 非空
 * 就直接跳去导入订阅，既不展示失败报告也不显示新增节点数——其他条目新建的
 * 节点和失败被静默丢弃。
 *
 * 这里测的是「跳转订阅前必须先展示同一份导入报告」这一决策本身，
 * 抽成纯函数后不依赖 Android 环境。
 */
class ImportOutcomeReportTest {

    @Test
    fun `subscription jump is deferred until the report is shown`() {
        val outcome = ConfigurationImportCoordinator.ImportOutcome(
            createdCount = 2,
            failures = listOf(ImportFailure(position = 3, kind = "node", label = null, reason = "bad", source = "a.zip")),
            subscriptions = listOf("https://example.com/sub"),
            targetGroupId = 7L,
        )
        val plan = ImportOutcomeReport.plan(outcome)
        // 有失败 → 必须先弹报告，跳转排到报告关闭之后。
        assertTrue(plan.showReport)
        assertEquals("https://example.com/sub", plan.subscriptionLink)
        assertEquals(2, plan.addedCount)
        assertEquals(1, plan.failureCount)
    }

    @Test
    fun `subscription jump still happens when nothing failed`() {
        val outcome = ConfigurationImportCoordinator.ImportOutcome(
            createdCount = 0,
            failures = emptyList(),
            subscriptions = listOf("https://example.com/sub"),
            targetGroupId = null,
        )
        val plan = ImportOutcomeReport.plan(outcome)
        // 无失败 → 不弹报告（保持既有「干净导入不打扰」），但仍要跳转。
        assertTrue(!plan.showReport)
        assertEquals("https://example.com/sub", plan.subscriptionLink)
    }

    @Test
    fun `created nodes and failures survive a subscription entry`() {
        // 这正是 E1 的核心：ZIP 里既有订阅条目又有普通节点时，
        // 普通节点的新增数与失败都不得被吞。
        val outcome = ConfigurationImportCoordinator.ImportOutcome(
            createdCount = 3,
            failures = listOf(
                ImportFailure(position = 1, kind = "node", label = null, reason = "x", source = "a.zip"),
                ImportFailure(position = 2, kind = "node", label = null, reason = "y", source = "a.zip"),
            ),
            subscriptions = listOf("https://example.com/sub"),
            targetGroupId = 7L,
        )
        val plan = ImportOutcomeReport.plan(outcome)
        assertEquals(3, plan.addedCount)
        assertEquals(2, plan.failureCount)
        assertTrue(plan.showReport)
    }

    @Test
    fun `no subscription keeps the plain report behavior`() {
        val outcome = ConfigurationImportCoordinator.ImportOutcome(
            createdCount = 5,
            failures = emptyList(),
            subscriptions = emptyList(),
            targetGroupId = 7L,
        )
        val plan = ImportOutcomeReport.plan(outcome)
        assertEquals(null, plan.subscriptionLink)
        assertTrue(!plan.showReport)
        assertEquals(5, plan.addedCount)
    }

    @Test
    fun `only the first subscription link is used for the jump`() {
        val outcome = ConfigurationImportCoordinator.ImportOutcome(
            createdCount = 0,
            failures = emptyList(),
            subscriptions = listOf("https://a.example/sub", "https://b.example/sub"),
            targetGroupId = null,
        )
        assertEquals("https://a.example/sub", ImportOutcomeReport.plan(outcome).subscriptionLink)
    }
}
