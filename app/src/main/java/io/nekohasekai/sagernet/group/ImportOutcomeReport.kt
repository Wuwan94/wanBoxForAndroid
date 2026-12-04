// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet.group

/**
 * E1：导入结果如何呈现。
 *
 * 修复前 ConfigurationFragment 的 when 第一分支只要 outcome.subscriptions 非空
 * 就直接跳去导入订阅，既不展示失败报告也不显示新增节点数——ZIP 里其他条目
 * 新建的节点和失败被静默丢弃，用户只看到跳到了订阅页。
 *
 * 现在把决策抽成纯函数：跳转订阅前必须先展示同一份导入报告（新增节点数与
 * 失败 #N），报告关闭后再跳转。
 */
object ImportOutcomeReport {

    /** 呈现计划：是否弹报告、要跳转的订阅链接、新增数与失败数。 */
    data class Plan(
        val showReport: Boolean,
        val subscriptionLink: String?,
        val addedCount: Int,
        val failureCount: Int,
    )

    fun plan(outcome: ConfigurationImportCoordinator.ImportOutcome): Plan = Plan(
        // 有失败才弹报告：干净导入保持既有「不打扰」行为。
        showReport = outcome.failures.isNotEmpty(),
        // 只跳第一条订阅，与修复前的行为一致。
        subscriptionLink = outcome.subscriptions.firstOrNull(),
        addedCount = outcome.createdCount,
        failureCount = outcome.failures.size,
    )
}
