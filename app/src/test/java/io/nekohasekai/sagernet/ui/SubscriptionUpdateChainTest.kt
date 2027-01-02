// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet.ui

import io.nekohasekai.sagernet.ui.SubscriptionUpdateChain.Invalid
import io.nekohasekai.sagernet.ui.SubscriptionUpdateChain.Options
import io.nekohasekai.sagernet.ui.SubscriptionUpdateChain.Step
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 批 B-2：订阅更新链式任务的纯规划——校验、固定顺序、执行期裁剪。 */
class SubscriptionUpdateChainTest {
    private val ids = setOf(3L, 1L)

    @Test fun updateOnlyIsASingleStep() {
        assertEquals(listOf(Step.Update(ids)), SubscriptionUpdateChain.plan(Options(ids)))
    }

    @Test fun everythingWithDeleteRunsInFixedOrder() {
        val o = Options(ids, update = true, autoTest = true, deleteUnavailable = true, sortByDelay = true)
        assertNull(SubscriptionUpdateChain.validate(o))
        assertEquals(listOf(Step.Update(ids), Step.UrlTest, Step.DeleteUnavailable, Step.SortByDelay), SubscriptionUpdateChain.plan(o))
    }

    @Test fun hideReplacesDelete() {
        val o = Options(ids, autoTest = true, hideUnavailable = true, sortByDelay = true)
        assertEquals(listOf(Step.Update(ids), Step.UrlTest, Step.HideUnavailable, Step.SortByDelay), SubscriptionUpdateChain.plan(o))
    }

    @Test fun testThenSortWithoutHideOrDelete() {
        assertEquals(listOf(Step.Update(ids), Step.UrlTest, Step.SortByDelay),
            SubscriptionUpdateChain.plan(Options(ids, autoTest = true, sortByDelay = true)))
    }

    @Test fun validateRejectsEmptySelection() {
        assertEquals(Invalid.EMPTY_SELECTION, SubscriptionUpdateChain.validate(Options(emptySet())))
        assertEquals(emptyList<Step>(), SubscriptionUpdateChain.plan(Options(emptySet())))
    }

    @Test fun validateRequiresUpdate() {
        val o = Options(ids, update = false, autoTest = true)
        assertEquals(Invalid.NEED_UPDATE, SubscriptionUpdateChain.validate(o))
        assertEquals(emptyList<Step>(), SubscriptionUpdateChain.plan(o))
    }

    @Test fun validateRejectsHideAndDeleteTogether() {
        val o = Options(ids, autoTest = true, hideUnavailable = true, deleteUnavailable = true)
        assertEquals(Invalid.HIDE_DELETE_EXCLUSIVE, SubscriptionUpdateChain.validate(o))
        assertEquals(emptyList<Step>(), SubscriptionUpdateChain.plan(o))
    }

    @Test fun deleteStepPresenceMeansConfirmation() {
        assertTrue(SubscriptionUpdateChain.needsConfirmation(SubscriptionUpdateChain.plan(Options(ids, autoTest = true, deleteUnavailable = true))))
        assertFalse(SubscriptionUpdateChain.needsConfirmation(SubscriptionUpdateChain.plan(Options(ids, autoTest = true, hideUnavailable = true))))
    }

    @Test fun chainStopsWhenEveryUpdateFailed() {
        assertFalse(SubscriptionUpdateChain.continueAfterUpdate(succeeded = 0))
        assertTrue(SubscriptionUpdateChain.continueAfterUpdate(succeeded = 1))
    }

    @Test fun stepsAfterATestWithNoTargetsAreSkipped() {
        for (step in listOf(Step.DeleteUnavailable, Step.HideUnavailable, Step.SortByDelay)) {
            assertFalse(step.toString(), SubscriptionUpdateChain.runsAfterTest(step, autoTest = true, testedTargets = 0))
            assertTrue(step.toString(), SubscriptionUpdateChain.runsAfterTest(step, autoTest = true, testedTargets = 4))
        }
    }

    @Test fun withoutAutoTestOnlyDeleteIsSkipped() {
        // 没有本轮测速就没有「本轮失败」可删；隐藏与排序只改展示设置，照常执行。
        assertFalse(SubscriptionUpdateChain.runsAfterTest(Step.DeleteUnavailable, autoTest = false, testedTargets = 0))
        assertTrue(SubscriptionUpdateChain.runsAfterTest(Step.HideUnavailable, autoTest = false, testedTargets = 0))
        assertTrue(SubscriptionUpdateChain.runsAfterTest(Step.SortByDelay, autoTest = false, testedTargets = 0))
    }

    @Test fun deleteTargetsAreThisRoundsFailuresInsideTheChosenGroups() {
        assertEquals(listOf(2L, 5L), SubscriptionUpdateChain.deleteTargets(failedIds = listOf(2L, 9L, 5L), groupNodeIds = setOf(1L, 2L, 5L)))
        assertEquals(emptyList<Long>(), SubscriptionUpdateChain.deleteTargets(failedIds = emptyList(), groupNodeIds = setOf(1L)))
    }
}
