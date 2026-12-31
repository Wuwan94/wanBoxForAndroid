package io.nekohasekai.sagernet

import io.nekohasekai.sagernet.widget.BottomAvoidance
import io.nekohasekai.sagernet.widget.InsetsPadding
import io.nekohasekai.sagernet.widget.resolveBottomAvoidance
import io.nekohasekai.sagernet.widget.calculateSafeAreaPadding
import org.junit.Assert.assertEquals
import org.junit.Test

class EdgeToEdgePaddingTest {

    @Test
    fun safeAreaInsetsAreAddedWithoutDiscardingOriginalSpacing() {
        val original = InsetsPadding(left = 12, top = 8, right = 16, bottom = 20)
        val safeInsets = InsetsPadding(left = 24, top = 28, right = 12, bottom = 34)

        assertEquals(
            InsetsPadding(left = 36, top = 36, right = 28, bottom = 54),
            calculateSafeAreaPadding(original, safeInsets),
        )
    }

    @Test
    fun threeButtonNavigationAndLandscapeCutoutsKeepAllEdgesSafe() {
        val original = InsetsPadding(left = 8, top = 6, right = 12, bottom = 10)
        val classicThreeButtonNavigation = InsetsPadding(left = 0, top = 0, right = 0, bottom = 48)
        val landscapeCutouts = InsetsPadding(left = 30, top = 0, right = 24, bottom = 16)

        assertEquals(
            InsetsPadding(left = 8, top = 6, right = 12, bottom = 58),
            calculateSafeAreaPadding(original, classicThreeButtonNavigation),
        )
        assertEquals(
            InsetsPadding(left = 38, top = 6, right = 36, bottom = 26),
            calculateSafeAreaPadding(original, landscapeCutouts),
        )
    }

    @Test
    fun applyingTheSameInsetsToTheOriginalPaddingDoesNotAccumulate() {
        val original = InsetsPadding(left = 4, top = 10, right = 6, bottom = 18)
        val landscapeAndNavigationInsets = InsetsPadding(left = 30, top = 0, right = 0, bottom = 24)
        val firstDispatch = calculateSafeAreaPadding(original, landscapeAndNavigationInsets)
        val repeatedDispatch = calculateSafeAreaPadding(original, landscapeAndNavigationInsets)

        assertEquals(InsetsPadding(left = 34, top = 10, right = 6, bottom = 42), firstDispatch)
        assertEquals(firstDispatch, repeatedDispatch)
    }

    @Test
    fun formPagesLiftContentAboveTheKeyboardInsteadOfPaddingTheNavigationBar() {
        // 键盘 900px 可见：内容根抬高 900，不再叠加导航栏 48。
        assertEquals(BottomAvoidance(padding = 0, margin = 900), resolveBottomAvoidance(48, 900, includeBottom = true, avoidIme = true))
        // 键盘收起：回到导航栏内边距。
        assertEquals(BottomAvoidance(padding = 48, margin = 0), resolveBottomAvoidance(48, 0, includeBottom = true, avoidIme = true))
    }

    @Test
    fun pagesThatDoNotOptInKeepTheirOldBottomBehaviour() {
        assertEquals(BottomAvoidance(padding = 48, margin = 0), resolveBottomAvoidance(48, 900, includeBottom = true, avoidIme = false))
        assertEquals(BottomAvoidance(padding = 0, margin = 0), resolveBottomAvoidance(48, 900, includeBottom = false, avoidIme = false))
    }
}
