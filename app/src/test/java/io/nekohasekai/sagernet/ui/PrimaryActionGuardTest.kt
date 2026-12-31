// @author 雾晚
package io.nekohasekai.sagernet.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** UI 全面重设计（批次 2）：主操作防重复提交，但绝不形成无法恢复的假忙碌。 */
class PrimaryActionGuardTest {
    @Test fun secondTapInTheSameStateIsIgnoredWithinTheWindow() {
        val guard = PrimaryActionGuard(windowMs = 5_000)
        assertTrue(guard.tryAcquire(nowMs = 1_000, state = "Stopped"))
        assertFalse(guard.tryAcquire(nowMs = 1_400, state = "Stopped"))
        assertFalse(guard.tryAcquire(nowMs = 5_999, state = "Stopped"))
    }

    @Test fun anyStateChangeReleasesTheGuardImmediately() {
        val guard = PrimaryActionGuard(windowMs = 5_000)
        assertTrue(guard.tryAcquire(nowMs = 1_000, state = "Stopped"))
        assertTrue(guard.tryAcquire(nowMs = 1_200, state = "Connected"))
    }

    @Test fun theWindowExpiresEvenIfNoStateArrives() {
        val guard = PrimaryActionGuard(windowMs = 5_000)
        assertTrue(guard.tryAcquire(nowMs = 1_000, state = "Stopped"))
        assertTrue(guard.tryAcquire(nowMs = 6_000, state = "Stopped"))
    }

    @Test fun resetReleasesForANewView() {
        val guard = PrimaryActionGuard(windowMs = 5_000)
        assertTrue(guard.tryAcquire(nowMs = 1_000, state = "Stopped"))
        guard.reset()
        assertTrue(guard.tryAcquire(nowMs = 1_001, state = "Stopped"))
    }
}
