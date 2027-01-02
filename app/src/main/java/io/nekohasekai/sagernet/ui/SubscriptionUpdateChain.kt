// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet.ui

/**
 * 批 B-2：订阅页「更新选项…」链式任务的纯规划（JVM 可测，不碰界面与数据库）。
 *
 * 固定顺序：更新 → 自动测速 → 删除失效（执行前另行危险确认）/ 隐藏失效（二者互斥）→ 按延迟排序。
 * 后续任务都以本次更新为前提。
 */
object SubscriptionUpdateChain {

    data class Options(
        val groupIds: Set<Long>,
        val update: Boolean = true,
        val autoTest: Boolean = false,
        val hideUnavailable: Boolean = false,
        val deleteUnavailable: Boolean = false,
        val sortByDelay: Boolean = false,
    )

    sealed interface Step {
        data class Update(val ids: Set<Long>) : Step
        data object UrlTest : Step
        data object DeleteUnavailable : Step
        data object HideUnavailable : Step
        data object SortByDelay : Step
    }

    enum class Invalid { EMPTY_SELECTION, NEED_UPDATE, HIDE_DELETE_EXCLUSIVE }

    fun validate(o: Options): Invalid? = when {
        o.groupIds.isEmpty() -> Invalid.EMPTY_SELECTION
        !o.update -> Invalid.NEED_UPDATE
        o.hideUnavailable && o.deleteUnavailable -> Invalid.HIDE_DELETE_EXCLUSIVE
        else -> null
    }

    /** 校验不通过时返回空列表（调用方先用 [validate] 给出提示）。 */
    fun plan(o: Options): List<Step> {
        if (validate(o) != null) return emptyList()
        return buildList {
            add(Step.Update(o.groupIds))
            if (o.autoTest) add(Step.UrlTest)
            if (o.deleteUnavailable) add(Step.DeleteUnavailable)
            if (o.hideUnavailable) add(Step.HideUnavailable)
            if (o.sortByDelay) add(Step.SortByDelay)
        }
    }

    /** 含删除步骤即需要在执行到该步前弹危险确认。 */
    fun needsConfirmation(steps: List<Step>): Boolean = Step.DeleteUnavailable in steps

    /** 更新阶段一个都没成功时终止整条链。 */
    fun continueAfterUpdate(succeeded: Int): Boolean = succeeded > 0

    /**
     * 测速之后的步骤是否执行：勾了自动测速但本轮 0 个目标（或没能开始）时全部跳过；
     * 没勾自动测速时只跳过删除（没有本轮失败结果可删），隐藏与排序照常。
     */
    fun runsAfterTest(step: Step, autoTest: Boolean, testedTargets: Int): Boolean = when {
        autoTest -> testedTargets > 0
        else -> step != Step.DeleteUnavailable
    }

    /** 可删除的 = 本轮测速失败的 ∩ 所选订阅组的节点，保持测速顺序。 */
    fun deleteTargets(failedIds: List<Long>, groupNodeIds: Set<Long>): List<Long> =
        failedIds.distinct().filter { it in groupNodeIds }
}
