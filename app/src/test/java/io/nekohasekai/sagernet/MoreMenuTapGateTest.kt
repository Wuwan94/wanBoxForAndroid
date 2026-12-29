// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet

import io.nekohasekai.sagernet.ui.MoreMenuTapAction
import io.nekohasekai.sagernet.ui.moreMenuTapAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * PR #254 / Verify Android run 52523324051: tapping More while the search IME was up opened the
 * submenu twice. AppCompat's MenuBuilder.performItemAction dispatched the submenu right after
 * onMenuItemClick returned (the IME gate only delayed a second open), so the first popup was laid
 * out while the IME still owned the bottom of the screen and WindowManager pushed it over the Toolbar.
 */
class MoreMenuTapGateTest {
    private val fragment = File("src/main/java/io/nekohasekai/sagernet/ui/ConfigurationFragment.kt").readText()

    @Test
    fun tapWhileImeIsUnsettledDefersInsteadOfOpeningAtOnce() {
        assertEquals(MoreMenuTapAction.DEFER_UNTIL_IME_SETTLES, moreMenuTapAction(waitPending = false, windowSettled = false))
    }

    @Test
    fun tapOnSettledWindowOpensOnceAtOnce() {
        assertEquals(MoreMenuTapAction.OPEN_NOW, moreMenuTapAction(waitPending = false, windowSettled = true))
    }

    @Test
    fun secondTapWhileWaitingOpensAtOnce() {
        assertEquals(MoreMenuTapAction.OPEN_NOW, moreMenuTapAction(waitPending = true, windowSettled = false))
        assertEquals(MoreMenuTapAction.OPEN_NOW, moreMenuTapAction(waitPending = true, windowSettled = true))
    }

    @Test
    fun deferredTapSuppressesTheSynchronousSubmenuOpenBeforeWaiting() {
        val click = fragment.substringAfter("override fun onMenuItemClick(item: MenuItem): Boolean {").substringBefore("when (item.itemId)")
        assertTrue("More taps must go through the tap gate: $click", "onMoreMenuTapped(item," in click)
        val deferBranch = fragment.substringAfter("MoreMenuTapAction.DEFER_UNTIL_IME_SETTLES -> {").substringBefore("}")
        assertTrue(
            "The synchronous AppCompat submenu open must be suppressed before the settle wait starts: $deferBranch",
            deferBranch.indexOf("suppressSynchronousMoreSubmenu(item)") in 0 until deferBranch.indexOf("openMoreMenuAfterImeSettles(anchor)"),
        )
        val dispatch = fragment.substringAfter("private fun dispatchMoreMenu(anchor: View) {").substringBefore("performIdentifierAction")
        assertTrue("The stabilized open must restore suppressed items first: $dispatch", "restoreSuppressedMoreSubmenu()" in dispatch)
    }
}
