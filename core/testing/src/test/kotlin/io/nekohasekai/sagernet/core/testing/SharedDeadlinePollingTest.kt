// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet.core.testing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v3.0.23-preview.2 复审 P3：NodeToolbarPopupLayoutTest 外层 5 s 重试里每次再调用内层 60×50 ms 的
 * 窗口等待，内层各自重新拿到完整预算，总等待不是硬上限；内层失败还会以「首行未找到」遮盖真正的缺项。
 * 这里用假时钟固定 [pollUntil] 的约定：外层与内层共用一个截止时间，超时结果保留最后一次看到的窗口。
 */
class SharedDeadlinePollingTest {
    private class FakeClock(var now: Long = 1_000) {
        val sleeps = mutableListOf<Long>()
        fun sleep(ms: Long) { sleeps += ms; now += ms }
    }

    private data class Window(val id: Int, val rows: List<String>)

    private val expected = setOf("subscriptions", "operations", "tests", "settings")
    private fun complete(window: Window) = expected.all { it in window.rows }

    @Test
    fun lateArrivingItemIsAcceptedWithinTheBudget() {
        val clock = FakeClock()
        val deadline = PollDeadline(clock::now, budgetMs = 5_000)
        var calls = 0
        val outcome = pollUntil(deadline, pauseMs = 50, sleep = clock::sleep, sample = {
            calls++
            clock.now += 10 // 每次窗口枚举本身也耗时
            Sample.Seen(Window(7, if (calls < 4) expected.toList() - "settings" else expected.toList()))
        }, accept = ::complete)
        assertTrue(outcome.toString(), outcome is PollOutcome.Satisfied)
        assertEquals(4, (outcome as PollOutcome.Satisfied).samples)
        assertTrue(outcome.elapsedMs < 5_000)
    }

    @Test
    fun imeRelayoutThatDropsTheWindowMidWayDoesNotMaskTheLastWindow() {
        // IME 改变布局：先看到不完整窗口，再短暂找不到首行（窗口重建），最终超时。
        val clock = FakeClock()
        val deadline = PollDeadline(clock::now, budgetMs = 1_000)
        var calls = 0
        val outcome = pollUntil(deadline, pauseMs = 50, sleep = clock::sleep, sample = {
            calls++
            if (calls % 3 == 0) Sample.Absent("first row 'subscriptions' not found; windows=[host]")
            else Sample.Seen(Window(9, listOf("subscriptions", "operations")))
        }, accept = ::complete)
        outcome as PollOutcome.TimedOut
        assertEquals(Window(9, listOf("subscriptions", "operations")), outcome.lastSeen)
        assertEquals("first row 'subscriptions' not found; windows=[host]", outcome.lastAbsent)
        assertEquals(setOf("tests", "settings"), expected - outcome.lastSeen!!.rows.toSet())
    }

    @Test
    fun timeoutIsAHardBoundSharedByEveryInnerSample() {
        val clock = FakeClock()
        val budget = 5_000L
        val deadline = PollDeadline(clock::now, budgetMs = budget)
        val sampleCost = 40L
        val outcome = pollUntil(deadline, pauseMs = 50, sleep = clock::sleep, sample = {
            clock.now += sampleCost
            Sample.Seen(Window(1, listOf("subscriptions")))
        }, accept = ::complete)
        outcome as PollOutcome.TimedOut
        // 硬上限：预算 + 至多一次采样的耗时（最后一次采样可能跨过截止时间）。
        assertTrue("elapsed ${outcome.elapsedMs}", outcome.elapsedMs <= budget + sampleCost)
        assertTrue("never sleeps past the deadline: ${clock.sleeps}", clock.sleeps.sum() <= budget)
        // 旧实现：外层 5 s × 每轮内层 60×50 ms 的独立预算；新实现采样次数受同一截止时间约束。
        assertTrue(outcome.samples <= (budget / (50 + sampleCost)) + 2)
    }

    @Test
    fun aNestedWaitInheritsTheRemainingBudgetInsteadOfAFreshOne() {
        val clock = FakeClock()
        val outer = PollDeadline(clock::now, budgetMs = 2_000)
        clock.now += 1_500
        val inner = outer.child(maxBudgetMs = 3_000)
        assertEquals(500, inner.remainingMs())
        clock.now += 600
        assertTrue(inner.expired())
        assertTrue(outer.expired())
    }

    @Test
    fun alwaysSamplesAtLeastOnceEvenWhenTheBudgetIsAlreadySpent() {
        val clock = FakeClock()
        val deadline = PollDeadline(clock::now, budgetMs = 0)
        val outcome = pollUntil(deadline, pauseMs = 50, sleep = clock::sleep,
            sample = { Sample.Seen(Window(3, expected.toList())) }, accept = ::complete)
        assertTrue(outcome is PollOutcome.Satisfied)
        assertTrue(clock.sleeps.isEmpty())
    }

    @Test
    fun timedOutWithNothingSeenReportsTheLastAbsenceDetail() {
        val clock = FakeClock()
        val deadline = PollDeadline(clock::now, budgetMs = 200)
        val outcome = pollUntil<Window>(deadline, pauseMs = 50, sleep = clock::sleep,
            sample = { Sample.Absent("no non-host window at ${clock.now}") }, accept = ::complete)
        outcome as PollOutcome.TimedOut
        assertEquals(null, outcome.lastSeen)
        assertTrue(outcome.lastAbsent!!.startsWith("no non-host window"))
        assertTrue(outcome.describe().contains("budget=200ms"))
    }
}
