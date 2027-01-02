package io.nekohasekai.sagernet

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import android.os.Build
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.widget.TextView
import android.view.accessibility.AccessibilityNodeInfo
import android.accessibilityservice.AccessibilityServiceInfo
import androidx.appcompat.widget.SearchView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.platform.app.InstrumentationRegistry
import androidx.core.view.ViewCompat
import io.nekohasekai.sagernet.core.testing.PollDeadline
import io.nekohasekai.sagernet.core.testing.PollOutcome
import io.nekohasekai.sagernet.core.testing.Sample
import io.nekohasekai.sagernet.core.testing.pollUntil
import io.nekohasekai.sagernet.database.*
import io.nekohasekai.sagernet.fmt.shadowsocks.ShadowsocksBean
import io.nekohasekai.sagernet.ui.ConfigurationFragment
import io.nekohasekai.sagernet.ui.MainActivity
import io.nekohasekai.sagernet.utils.Theme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class NodeToolbarPopupLayoutTest {
    @Test
    fun nodePopupsKeepFirstRowBelowToolbarAcrossThemesAndSearchStates() {
        listOf(
            "white" to Theme.WHITE,
            "light-gray" to Theme.LIGHT_GRAY,
            "black" to Theme.BLACK,
            "custom" to Theme.CUSTOM,
        ).forEach { (themeName, themeId) -> verifyPopupsForTheme(themeName, themeId) }
    }

    private fun verifyPopupsForTheme(themeName: String, themeId: Int) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val uiAutomation = instrumentation.uiAutomation
        val oldAccessibilityFlags = checkNotNull(uiAutomation.serviceInfo).flags
        val oldSelectedProxy = DataStore.selectedProxy
        val oldSelectedGroup = DataStore.selectedGroup
        val oldLayout = DataStore.groupLayoutMode
        val oldColumns = DataStore.nodeColumnCount
        val oldInfo = DataStore.showSubscriptionInfoCard
        val oldTheme = DataStore.appTheme
        val oldNightTheme = DataStore.nightTheme
        val oldCustomColor = DataStore.customThemeColor
        var groupId = 0L
        val fixtureNodeName = "菜单布局测试节点"
        var activity: MainActivity? = null
        var testFailure: Throwable? = null
        val outputBase = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")?.let(::File)
            ?: context.externalMediaDirs.firstOrNull()?.resolve("additional_test_output")
            ?: context.getExternalFilesDir(null)
            ?: context.filesDir
        val output = File(outputBase, "node-toolbar-popups").apply {
            if (!exists()) mkdirs()
            assertTrue("Output directory invalid: $absolutePath", isDirectory)
        }

        try {
            uiAutomation.serviceInfo = checkNotNull(uiAutomation.serviceInfo).apply {
                flags = flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
            }
            groupId = runBlocking {
                val subscription = SubscriptionBean().apply {
                    initializeDefaultValues()
                    link = "https://node-menu-fixture.invalid/subscription"
                    autoUpdate = false
                }
                val group = ProxyGroup(
                    name = "节点菜单 UI 测试",
                    type = GroupType.SUBSCRIPTION,
                    subscription = subscription,
                )
                group.id = SagerDatabase.groupDao.createGroup(group)
                val bean = ShadowsocksBean().apply {
                    initializeDefaultValues()
                    name = fixtureNodeName
                    serverAddress = "node-menu-fixture.invalid"
                    serverPort = 443
                    method = "aes-128-gcm"
                    password = "public-ui-fixture"
                }
                val profile = ProfileManager.createProfile(group.id, bean)
                profile.status = 1
                ProfileManager.updateProfile(profile)
                DataStore.selectedProxy = profile.id
                group.id
            }
            DataStore.selectedGroup = groupId
            DataStore.groupLayoutMode = 1
            DataStore.nodeColumnCount = 2
            DataStore.showSubscriptionInfoCard = false
            DataStore.appTheme = themeId
            DataStore.nightTheme = 2
            DataStore.customThemeColor = Color.parseColor("#6750A4")
            instrumentation.runOnMainSync { Theme.applyNightTheme() }
            activity = instrumentation.startActivitySync(
                Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            ) as MainActivity
            val host = activity!!
            instrumentation.runOnMainSync { host.binding.bottomNav.selectedItemId = R.id.nav_nodes }

            await("$themeName fixture group") {
                val fragment = host.supportFragmentManager.findFragmentById(R.id.fragment_holder) as? ConfigurationFragment
                fragment?.isToolbarInitialized == true && fragment.adapter.groupList.any { it.id == groupId }
            }
            instrumentation.runOnMainSync {
                val fragment = host.supportFragmentManager.findFragmentById(R.id.fragment_holder) as ConfigurationFragment
                val fixtureIndex = fragment.adapter.groupList.indexOfFirst { it.id == groupId }
                assertTrue("Fixture group $groupId is missing from the node pager", fixtureIndex >= 0)
                fragment.groupPager.setCurrentItem(fixtureIndex, false)
            }
            awaitNodeCard(themeName, host, fixtureNodeName)
            await("$themeName collapsed search") {
                val fragment = host.supportFragmentManager.findFragmentById(R.id.fragment_holder) as? ConfigurationFragment
                    ?: return@await false
                val search = fragment.toolbar.menu.findItem(R.id.action_search)?.actionView as? SearchView
                search?.isIconified == true
            }

            var collapsedMorePreOpenState = ""
            tapToolbarItem(instrumentation, host, R.id.action_misc) {
                collapsedMorePreOpenState = windowStateOnMain(host)
            }
            val collapsedPopup = assertFirstRowBelowToolbar(
                instrumentation,
                host,
                host.getString(R.string.resource_update_current_subscription),
                output,
                "$themeName-more-search-collapsed",
                preOpenWindowState = collapsedMorePreOpenState,
            )
            assertMenuGroupSamples(instrumentation, host, collapsedPopup)
            dismissPopup(instrumentation, host)

            tapToolbarItem(instrumentation, host, R.id.action_add)
            assertFirstRowBelowToolbar(
                instrumentation,
                host,
                host.getString(R.string.add_profile_methods_manual_settings),
                output,
                "$themeName-plus-submenu",
            )
            dismissPopup(instrumentation, host)

            var nodeMenuButton: View? = null
            instrumentation.runOnMainSync {
                val fragment = host.supportFragmentManager.findFragmentById(R.id.fragment_holder) as ConfigurationFragment
                val card = fragment.getCurrentGroupFragment()!!.configurationListView
                    .findViewHolderForAdapterPosition(0)!!.itemView
                assertEquals(
                    "The node card popup must use the test fixture node",
                    fixtureNodeName,
                    card.findViewById<TextView>(R.id.profile_name).text.toString(),
                )
                nodeMenuButton = card.findViewById(R.id.double_column_menu)
            }
            tapView(instrumentation, checkNotNull(nodeMenuButton))
            assertFirstRowBelowToolbar(
                instrumentation,
                host,
                host.getString(R.string.action_test_profile_speed),
                output,
                "$themeName-node-card-popup",
            )
            dismissPopup(instrumentation, host)

            tapToolbarItem(instrumentation, host, R.id.action_search)
            awaitExpandedSearch(themeName, host)
            val imeVisibleState = awaitImeVisibleStable(themeName, host)
            assertTrue("More must be requested while the IME is visible: $imeVisibleState", "imeVisible=true" in imeVisibleState)
            var expandedMorePreOpenState = ""
            tapToolbarItem(instrumentation, host, R.id.action_misc) {
                expandedMorePreOpenState = windowStateOnMain(host) + "\n" + imeVisibleState
            }
            val expandedPopup = assertFirstRowBelowToolbar(
                instrumentation,
                host,
                host.getString(R.string.resource_update_current_subscription),
                output,
                "$themeName-more-search-expanded-ime-visible",
                preOpenWindowState = expandedMorePreOpenState,
            )
            assertMenuGroupSamples(instrumentation, host, expandedPopup)
            dismissPopup(instrumentation, host)
            val imeHiddenState = awaitImeHiddenStable(themeName, host)
            assertTrue("Second More must be requested after the IME is hidden: $imeHiddenState", "imeVisible=false" in imeHiddenState)
            var hiddenImeMorePreOpenState = ""
            tapToolbarItem(instrumentation, host, R.id.action_misc) {
                hiddenImeMorePreOpenState = windowStateOnMain(host) + "\n" + imeHiddenState
            }
            val hiddenImeExpandedPopup = assertFirstRowBelowToolbar(
                instrumentation,
                host,
                host.getString(R.string.resource_update_current_subscription),
                output,
                "$themeName-more-search-expanded-ime-hidden",
                preOpenWindowState = hiddenImeMorePreOpenState,
            )
            assertMenuGroupSamples(instrumentation, host, hiddenImeExpandedPopup)
            dismissPopup(instrumentation, host)

            tapSearchCloseButton(instrumentation, host)
            awaitCollapsedSearch(themeName, host)
        } catch (failure: Throwable) {
            testFailure = failure
            throw failure
        } finally {
            val cleanupFailures = mutableListOf<Throwable>()
            fun recordCleanupFailure(failure: Throwable) {
                val firstFailure = cleanupFailures.firstOrNull()
                if (firstFailure == null) cleanupFailures += failure else firstFailure.addSuppressed(failure)
            }

            activity?.let { host ->
                runCatching {
                    cleanupActivityUi(instrumentation, host)
                    instrumentation.runOnMainSync { host.finish() }
                    instrumentation.waitForIdleSync()
                    var destroyed = false
                    for (attempt in 0 until 100) {
                        instrumentation.runOnMainSync { destroyed = host.isDestroyed }
                        if (destroyed) break
                        Thread.sleep(50)
                        instrumentation.waitForIdleSync()
                    }
                    if (!destroyed) {
                        instrumentation.runOnMainSync { host.finishAndRemoveTask() }
                        instrumentation.waitForIdleSync()
                        for (attempt in 0 until 100) {
                            instrumentation.runOnMainSync { destroyed = host.isDestroyed }
                            if (destroyed) break
                            Thread.sleep(50)
                            instrumentation.waitForIdleSync()
                        }
                    }
                    assertTrue("$themeName activity was not destroyed before fixture cleanup", destroyed)
                }
                    .exceptionOrNull()?.let(::recordCleanupFailure)
            }
            if (groupId > 0L) {
                runCatching { runBlocking { GroupManager.deleteGroup(groupId) } }
                    .exceptionOrNull()?.let(::recordCleanupFailure)
            }
            runCatching { DataStore.selectedProxy = oldSelectedProxy }.exceptionOrNull()?.let(::recordCleanupFailure)
            runCatching { DataStore.selectedGroup = oldSelectedGroup }.exceptionOrNull()?.let(::recordCleanupFailure)
            runCatching { DataStore.groupLayoutMode = oldLayout }.exceptionOrNull()?.let(::recordCleanupFailure)
            runCatching { DataStore.nodeColumnCount = oldColumns }.exceptionOrNull()?.let(::recordCleanupFailure)
            runCatching { DataStore.showSubscriptionInfoCard = oldInfo }.exceptionOrNull()?.let(::recordCleanupFailure)
            runCatching { DataStore.appTheme = oldTheme }.exceptionOrNull()?.let(::recordCleanupFailure)
            runCatching { DataStore.nightTheme = oldNightTheme }.exceptionOrNull()?.let(::recordCleanupFailure)
            runCatching { DataStore.customThemeColor = oldCustomColor }.exceptionOrNull()?.let(::recordCleanupFailure)
            runCatching { instrumentation.runOnMainSync { Theme.applyNightTheme() } }
                .exceptionOrNull()?.let(::recordCleanupFailure)
            runCatching {
                uiAutomation.serviceInfo = checkNotNull(uiAutomation.serviceInfo).apply {
                    flags = oldAccessibilityFlags
                }
            }.exceptionOrNull()?.let(::recordCleanupFailure)
            runCatching { instrumentation.waitForIdleSync() }.exceptionOrNull()?.let(::recordCleanupFailure)
            cleanupFailures.firstOrNull()?.let { cleanupFailure ->
                if (testFailure != null) testFailure!!.addSuppressed(cleanupFailure) else throw cleanupFailure
            }
        }
    }

    private fun awaitExpandedSearch(label: String, activity: MainActivity) {
        await("$label expanded search", timeoutMs = 20_000, diagnostics = {
            val instrumentation = InstrumentationRegistry.getInstrumentation()
            var snapshot = "no-sample"
            instrumentation.runOnMainSync {
                val fragment = activity.supportFragmentManager.findFragmentById(R.id.fragment_holder)
                val config = (fragment as? ConfigurationFragment)?.takeIf { it.isToolbarInitialized }
                val search = config?.toolbar?.menu?.findItem(R.id.action_search)?.actionView as? SearchView
                snapshot = "fragment=${fragment?.javaClass?.simpleName} " +
                    "toolbarInitialized=${(fragment as? ConfigurationFragment)?.isToolbarInitialized} " +
                    "searchIconified=${search?.isIconified} searchShown=${search?.isShown} " +
                    "miscShown=${config?.toolbar?.findViewById<View>(R.id.action_misc)?.isShown}"
            }
            snapshot
        }) {
            val fragment = activity.supportFragmentManager.findFragmentById(R.id.fragment_holder) as? ConfigurationFragment
                ?: return@await false
            val search = fragment.toolbar.menu.findItem(R.id.action_search)?.actionView as? SearchView
            search != null && !search.isIconified && fragment.toolbar.findViewById<View>(R.id.action_misc)?.isShown == true
        }
    }

    private fun awaitImeVisibleStable(label: String, activity: MainActivity): String {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val startedAt = SystemClock.uptimeMillis()
        val requiredStableFrames = 3
        var previousFrame: Rect? = null
        var previousImeBottomInset: Int? = null
        var stableFrames = 0
        var latest = "no sample"
        repeat(150) {
            instrumentation.runOnMainSync {
                val decorView = activity.window.decorView
                val insets = ViewCompat.getRootWindowInsets(decorView)
                val imeBottomInset = insets?.getInsets(WindowInsetsCompat.Type.ime())?.bottom ?: 0
                val imeVisible = insets?.isVisible(WindowInsetsCompat.Type.ime()) == true
                val visibleFrame = Rect().also(decorView::getWindowVisibleDisplayFrame)
                val sameLayout = visibleFrame == previousFrame && imeBottomInset == previousImeBottomInset
                stableFrames = if (imeVisible && imeBottomInset > 0 && sameLayout) {
                    stableFrames + 1
                } else if (imeVisible && imeBottomInset > 0) {
                    1
                } else {
                    0
                }
                previousFrame = Rect(visibleFrame)
                previousImeBottomInset = imeBottomInset
                latest = "imeVisible=$imeVisible imeBottomInset=$imeBottomInset " +
                    "visibleFrame=${visibleFrame.toShortString()} " +
                    "stableFrames=$stableFrames/$requiredStableFrames " +
                    "observedAfter=${SystemClock.uptimeMillis() - startedAt}ms"
            }
            if (stableFrames >= requiredStableFrames) {
                instrumentation.waitForIdleSync()
                return latest
            }
            Thread.sleep(16L)
        }
        fail("$label IME/layout did not stabilize after Search expansion: $latest")
        error("unreachable")
    }

    private fun awaitCollapsedSearch(label: String, activity: MainActivity) {
        await("$label collapsed search") {
            val fragment = activity.supportFragmentManager.findFragmentById(R.id.fragment_holder) as? ConfigurationFragment
                ?: return@await false
            val search = fragment.toolbar.menu.findItem(R.id.action_search)?.actionView as? SearchView
            search?.isIconified == true
        }
    }

    private fun assertMenuGroupSamples(
        instrumentation: android.app.Instrumentation,
        activity: MainActivity,
        popup: PopupGeometry,
    ) {
        val expectedGroups = listOf(
            R.string.resource_update_current_subscription to "subscriptions",
            R.string.menu_export_group to "operations",
            R.string.connection_test_url_test to "tests",
            R.string.node_display_settings to "settings",
        )
        val expectedTexts = expectedGroups.map { activity.getString(it.first) }.toSet()
        fun missingFrom(geometry: PopupGeometry) = expectedTexts - geometry.rows.map { it.text }.toSet()
        // IME resize can finish drawing before AccessibilityNodeInfo reports the last popup rows.
        // One deadline covers every re-sample: each window scan is a single non-blocking sample, so no
        // inner wait gets a fresh budget, and a transient "first row not found" (popup being re-laid
        // out) cannot replace the last real window in the failure report.
        val outcome = if (missingFrom(popup).isEmpty()) {
            PollOutcome.Satisfied(popup, samples = 1, elapsedMs = 0)
        } else {
            val hostWindowBounds = toolbarWindowBounds(instrumentation, activity)
            val hostWindowId = findHostWindowId(instrumentation.uiAutomation, hostWindowBounds, activity.packageName)
            pollUntil(
                deadline = PollDeadline(SystemClock::uptimeMillis, MENU_GROUP_BUDGET_MS),
                pauseMs = SAMPLE_PAUSE_MS,
                sleep = Thread::sleep,
                sample = { samplePopup(instrumentation, activity, popup.firstRow.text, hostWindowBounds, hostWindowId) },
                accept = { missingFrom(it).isEmpty() },
            )
        }
        val latest = when (outcome) {
            is PollOutcome.Satisfied -> outcome.value
            is PollOutcome.TimedOut -> outcome.lastSeen ?: popup
        }
        val visibleTexts = latest.rows.map { it.text }.toSet()
        val report = when (outcome) {
            is PollOutcome.Satisfied -> "satisfied after ${outcome.samples} sample(s)"
            is PollOutcome.TimedOut -> outcome.describe()
        }
        expectedGroups.forEach { (stringId, groupName) ->
            val expected = activity.getString(stringId)
            assertTrue(
                "The $groupName group item '$expected' is missing from the visible node popup. " +
                    "Missing: ${missingFrom(latest).joinToString()}. Last window: id=${latest.windowId} " +
                    "layer=${latest.windowLayer} bounds=${latest.window.toShortString()} " +
                    "rows=${latest.rows.joinToString(" | ") { "${it.text}@${it.bounds.toShortString()}" }}. " +
                    "Visible items: ${visibleTexts.joinToString()}. Wait: $report",
                expected in visibleTexts,
            )
        }
    }

    private fun tapToolbarItem(
        instrumentation: android.app.Instrumentation,
        activity: MainActivity,
        itemId: Int,
        beforeTap: (() -> Unit)? = null,
    ) {
        var bounds: Rect? = null
        instrumentation.runOnMainSync {
            val fragment = activity.supportFragmentManager.findFragmentById(R.id.fragment_holder) as ConfigurationFragment
            val itemView = fragment.toolbar.findViewById<View>(itemId)
            assertNotNull("Toolbar action $itemId is not laid out", itemView)
            assertTrue("Toolbar action $itemId is not visible", checkNotNull(itemView).isShown)
            bounds = screenBounds(checkNotNull(itemView))
            beforeTap?.invoke()
        }
        tapBoundsCenter(instrumentation, checkNotNull(bounds))
    }

    private fun tapView(instrumentation: android.app.Instrumentation, view: View) {
        var bounds: Rect? = null
        instrumentation.runOnMainSync {
            assertTrue("View is not shown for screen-coordinate tap: $view", view.isShown)
            bounds = screenBounds(view)
        }
        tapBoundsCenter(instrumentation, checkNotNull(bounds))
    }

    private fun tapBoundsCenter(instrumentation: android.app.Instrumentation, bounds: Rect) {
        assertTrue("Cannot tap an empty view: $bounds", bounds.width() > 0 && bounds.height() > 0)
        val x = bounds.exactCenterX()
        val y = bounds.exactCenterY()
        val downTime = SystemClock.uptimeMillis()
        val down = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, x, y, 0).apply {
            source = InputDevice.SOURCE_TOUCHSCREEN
        }
        try {
            assertTrue("Touch DOWN injection failed at ($x, $y)", instrumentation.uiAutomation.injectInputEvent(down, true))
            SystemClock.sleep(80)
            val upTime = SystemClock.uptimeMillis()
            val up = MotionEvent.obtain(downTime, upTime, MotionEvent.ACTION_UP, x, y, 0).apply {
                source = InputDevice.SOURCE_TOUCHSCREEN
            }
            try {
                assertTrue("Touch UP injection failed at ($x, $y)", instrumentation.uiAutomation.injectInputEvent(up, true))
            } finally {
                up.recycle()
            }
        } finally {
            down.recycle()
        }
        instrumentation.waitForIdleSync()
    }

    private data class PopupRow(
        val text: String,
        val bounds: Rect,
        val containerClass: String,
        val isMenuItemContainer: Boolean,
    )

    private data class PopupGeometry(
        val window: Rect,
        val firstRow: PopupRow,
        val rows: List<PopupRow>,
        val windowId: Int,
        val windowType: Int,
        val windowLayer: Int,
        val windowTitle: String,
        val packageName: String,
        val windowActive: Boolean,
        val windowFocused: Boolean,
        val windowAccessibilityFocused: Boolean,
        val displayId: Int,
        val capturedAtUptime: Long,
    )

    private data class ToolbarGeometry(
        val toolbar: Rect,
        val search: Rect?,
        val searchIconified: Boolean?,
        val more: Rect?,
    )

    private fun assertFirstRowBelowToolbar(
        instrumentation: android.app.Instrumentation,
        activity: MainActivity,
        expectedText: String,
        output: File,
        screenshotName: String,
        preOpenWindowState: String? = null,
    ): PopupGeometry {
        instrumentation.waitForIdleSync()
        val popup = try {
            awaitVisiblePopup(instrumentation, activity, expectedText)
        } catch (failure: Throwable) {
            runCatching { captureScreenshot(instrumentation, output, screenshotName) }
                .exceptionOrNull()?.let(failure::addSuppressed)
            throw failure
        }
        val toolbar = toolbarGeometry(instrumentation, activity)
        captureScreenshot(instrumentation, output, screenshotName)
        val firstRowGap = popup.firstRow.bounds.top - toolbar.toolbar.bottom
        val popupGap = popup.window.top - toolbar.toolbar.bottom
        val searchWidth = toolbar.search?.width() ?: -1
        val boundsFile = File(output, "$screenshotName.bounds.txt")
        boundsFile.writeText(
            "api=${Build.VERSION.SDK_INT} locale=${activity.resources.configuration.locales.toLanguageTags()} " +
                "expectedFirstRow=${expectedText.replace('\n', ' ')} " +
                "windowId=${popup.windowId} windowType=${popup.windowType} windowLayer=${popup.windowLayer} " +
                "windowTitle=${popup.windowTitle.replace('\n', ' ')} package=${popup.packageName} " +
                "windowActive=${popup.windowActive} windowFocused=${popup.windowFocused} " +
                "windowAccessibilityFocused=${popup.windowAccessibilityFocused} displayId=${popup.displayId} " +
                "popup=${popup.window.toShortString()} firstRow=${popup.firstRow.bounds.toShortString()} " +
                "firstRowContainer=${popup.firstRow.containerClass} " +
                "firstRowInMenuContainer=${popup.firstRow.isMenuItemContainer} " +
                "toolbar=${toolbar.toolbar.toShortString()} search=${toolbar.search?.toShortString()} " +
                "searchIconified=${toolbar.searchIconified} searchWidth=${searchWidth}px " +
                "more=${toolbar.more?.toShortString()}\n" +
                "preOpenWindowState=${preOpenWindowState ?: "not-captured"}\n" +
                "popupTopMinusToolbarBottom=${popupGap}px " +
                "firstRowTopMinusToolbarBottom=${firstRowGap}px\n" +
                "visiblePopupRows=${popup.rows.joinToString(" | ") { row ->
                    "${row.text}@${row.bounds.toShortString()}[${row.containerClass};menuRow=${row.isMenuItemContainer}]"
                }}\n",
        )
        assertEquals(
            "Expected '$expectedText' to be the actual first visible row of popup window " +
                "${popup.windowId} (layer ${popup.windowLayer}); rows=${popup.rows}",
            expectedText,
            popup.firstRow.text,
        )
        assertTrue(
            "First popup row '$expectedText' is not visible: ${popup.firstRow.bounds}",
            popup.firstRow.bounds.width() > 0 && popup.firstRow.bounds.height() > 0,
        )
        assertTrue(
            "Popup window does not contain first row '$expectedText': popup=${popup.window} " +
                "firstRow=${popup.firstRow.bounds}",
            popup.window.contains(popup.firstRow.bounds),
        )
        assertTrue(
            "First popup row '$expectedText' overlaps the Toolbar: row=${popup.firstRow.bounds} " +
                "toolbar=${toolbar.toolbar}",
            popup.firstRow.bounds.top >= toolbar.toolbar.bottom,
        )
        val searchBounds = checkNotNull(toolbar.search) { "SearchView has no screen bounds" }
        val moreBounds = checkNotNull(toolbar.more) { "More action has no screen bounds" }
        val searchIconified = checkNotNull(toolbar.searchIconified) { "SearchView action is missing" }
        assertTrue("SearchView has empty bounds: $searchBounds", searchBounds.width() > 0 && searchBounds.height() > 0)
        assertTrue("More action has empty bounds: $moreBounds", moreBounds.width() > 0 && moreBounds.height() > 0)
        assertFalse(
            "SearchView (iconified=$searchIconified) overlaps More: search=$searchBounds more=$moreBounds",
            Rect.intersects(searchBounds, moreBounds),
        )
        if (expectedText == activity.getString(R.string.resource_update_current_subscription)) {
            val targetUptime = popup.capturedAtUptime + 300L
            val remainingMs = targetUptime - SystemClock.uptimeMillis()
            if (remainingMs > 0) Thread.sleep(remainingMs)
            instrumentation.waitForIdleSync()
            val after300msPopup = awaitVisiblePopup(instrumentation, activity, expectedText)
            val after300msToolbar = toolbarGeometry(instrumentation, activity)
            val after300msFirstRowGap = after300msPopup.firstRow.bounds.top - after300msToolbar.toolbar.bottom
            boundsFile.appendText(
                "\nafter300msObserved=${after300msPopup.capturedAtUptime - popup.capturedAtUptime}ms " +
                    "popup=${after300msPopup.window.toShortString()} " +
                    "firstRow=${after300msPopup.firstRow.bounds.toShortString()} " +
                    "toolbar=${after300msToolbar.toolbar.toShortString()} " +
                    "firstRowTopMinusToolbarBottom=${after300msFirstRowGap}px\n",
            )
            captureScreenshot(instrumentation, output, "$screenshotName-after-300ms")
            assertEquals(
                "More popup's first row changed after remaining open for 300ms",
                expectedText,
                after300msPopup.firstRow.text,
            )
            assertTrue(
                "More popup row overlaps the Toolbar after 300ms: row=${after300msPopup.firstRow.bounds} " +
                    "toolbar=${after300msToolbar.toolbar}",
                after300msFirstRowGap >= 0,
            )
            assertTrue(
                "More popup window no longer contains its first row after 300ms: " +
                    "popup=${after300msPopup.window} firstRow=${after300msPopup.firstRow.bounds}",
                after300msPopup.window.contains(after300msPopup.firstRow.bounds),
            )
        }
        return popup
    }

    private fun windowStateOnMain(activity: MainActivity): String {
        val decorView = activity.window.decorView
        val insets = ViewCompat.getRootWindowInsets(decorView)
        val visibleFrame = Rect()
        decorView.getWindowVisibleDisplayFrame(visibleFrame)
        val fragment = activity.supportFragmentManager.findFragmentById(R.id.fragment_holder) as ConfigurationFragment
        val toolbar = fragment.toolbar
        val search = toolbar.menu.findItem(R.id.action_search)?.actionView as? SearchView
        val more = toolbar.findViewById<View>(R.id.action_misc)
        val imeBottomInset = insets?.getInsets(WindowInsetsCompat.Type.ime())?.bottom
        return "capturedAtUptime=${SystemClock.uptimeMillis()} " +
            "imeVisible=${insets?.isVisible(WindowInsetsCompat.Type.ime())} " +
            "imeBottomInset=$imeBottomInset visibleFrame=${visibleFrame.toShortString()} " +
            "decor=${screenBounds(decorView).toShortString()} " +
            "toolbar=${screenBounds(toolbar).toShortString()} " +
            "search=${search?.let(::screenBounds)?.toShortString()} searchIconified=${search?.isIconified} " +
            "more=${more?.let(::screenBounds)?.toShortString()}"
    }

    private fun toolbarGeometry(instrumentation: android.app.Instrumentation, activity: MainActivity): ToolbarGeometry {
        var toolbarBounds: Rect? = null
        var searchBounds: Rect? = null
        var searchIconified: Boolean? = null
        var moreBounds: Rect? = null
        instrumentation.runOnMainSync {
            val fragment = activity.supportFragmentManager.findFragmentById(R.id.fragment_holder) as ConfigurationFragment
            toolbarBounds = screenBounds(fragment.toolbar)
            val search = fragment.toolbar.menu.findItem(R.id.action_search)?.actionView as? SearchView
            searchBounds = search?.let(::screenBounds)
            searchIconified = search?.isIconified
            moreBounds = fragment.toolbar.findViewById<View>(R.id.action_misc)?.let(::screenBounds)
        }
        return ToolbarGeometry(checkNotNull(toolbarBounds), searchBounds, searchIconified, moreBounds)
    }

    private fun toolbarWindowBounds(instrumentation: android.app.Instrumentation, activity: MainActivity): Rect {
        var bounds: Rect? = null
        instrumentation.runOnMainSync { bounds = screenBounds(activity.window.decorView) }
        return checkNotNull(bounds)
    }

    private fun findHostWindowId(
        automation: android.app.UiAutomation,
        hostBounds: Rect,
        packageName: String,
    ): Int? {
        val windows = automation.windows
        try {
            for (window in windows) {
                val bounds = Rect()
                window.getBoundsInScreen(bounds)
                if (bounds != hostBounds) continue
                val root = window.root ?: continue
                try {
                    if (root.packageName?.toString() == packageName) return window.id
                } finally {
                    root.recycle()
                }
            }
        } finally {
            windows.forEach { it.recycle() }
        }
        return null
    }

    /**
     * preview.6 复审 P2-1：把单次「node card」等待拆成三段条件轮询（无固定 sleep），
     * 哪一段卡住一目了然；第 3 段首轮未满足且节点列表不在顶部时，有界重试（≤2 次）滚回第 0 行。
     * 分组页 left≠0 不在测试侧掩盖：那是产品缺陷（见 ConfigurationFragment.realignGroupPager 的巡检）。
     */
    private fun awaitNodeCard(themeName: String, host: MainActivity, fixtureNodeName: String) {
        fun fragment() = host.supportFragmentManager.findFragmentById(R.id.fragment_holder) as? ConfigurationFragment
        // 阶段 1：当前分组页的数据已 reload 到主线程。
        await("$themeName node card (stage 1: adapter items)", diagnostics = { nodeCardDiagnostics(host) }) {
            (fragment()?.getCurrentGroupFragment()?.adapter?.itemCount ?: 0) > 0
        }
        fun pagerSettled(): Boolean {
            val fragment = fragment() ?: return false
            val pager = fragment.groupPager
            if (pager.scrollState != androidx.viewpager2.widget.ViewPager2.SCROLL_STATE_IDLE) return false
            val inner = pager.getChildAt(0) as? androidx.recyclerview.widget.RecyclerView ?: return false
            if (inner.scrollState != androidx.recyclerview.widget.RecyclerView.SCROLL_STATE_IDLE) return false
            val page = inner.layoutManager?.findViewByPosition(pager.currentItem) ?: return false
            val list = fragment.getCurrentGroupFragment()?.configurationListView ?: return false
            return page.left == 0 && page.translationX == 0f &&
                list.scrollState == androidx.recyclerview.widget.RecyclerView.SCROLL_STATE_IDLE
        }
        fun cardVisible(): Boolean {
            val list = fragment()?.getCurrentGroupFragment()?.configurationListView ?: return false
            val card = list.findViewHolderForAdapterPosition(0)?.itemView ?: return false
            val menu = card.findViewById<View>(R.id.double_column_menu) ?: return false
            // 菜单按钮必须真在屏幕内：PR #276 CI 中分组页停在两页之间，isShown 仍为 true 但按钮在屏幕外。
            val menuBounds = screenBounds(menu)
            return card.findViewById<TextView>(R.id.profile_name)?.text?.toString() == fixtureNodeName &&
                menu.isShown && screenBounds(list).contains(menuBounds) &&
                screenBounds(host.window.decorView).contains(menuBounds)
        }
        var attempt = 0
        while (true) {
            // 阶段 2：分组页与当前列表都已静止，当前页贴齐（left == 0、无残留位移）。
            await("$themeName node card (stage 2: pager settled, attempt $attempt)", diagnostics = { nodeCardDiagnostics(host) }) {
                pagerSettled()
            }
            // 阶段 3：第 0 行的菜单按钮完整落在列表可视区域与屏幕内。
            val last = attempt >= 2
            val ok = awaitOrFalse(if (last) 15_000 else 5_000) { pagerSettled() && cardVisible() }
            if (ok) return
            if (last) {
                fail("Timed out waiting for $themeName node card (stage 3: menu on screen) after ${attempt + 1} attempts " +
                    nodeCardDiagnostics(host))
            }
            var atTop = true
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                val list = fragment()?.getCurrentGroupFragment()?.configurationListView
                atTop = list == null || (list.findViewHolderForAdapterPosition(0)?.itemView?.top ?: -1) >= 0
                list?.scrollToPosition(0)
            }
            android.util.Log.w("NodeToolbarPopupLayoutTest",
                "node card retry ${attempt + 1} (listAtTop=$atTop): ${nodeCardDiagnostics(host)}")
            attempt++
        }
    }

    /** 与 [await] 相同的条件轮询，超时返回 false 而不失败（供有界重试使用）。 */
    private fun awaitOrFalse(timeoutMs: Long, predicate: () -> Boolean): Boolean {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val deadline = SystemClock.uptimeMillis() + timeoutMs
        while (SystemClock.uptimeMillis() < deadline) {
            var ready = false
            runCatching { instrumentation.runOnMainSync { ready = predicate() } }
            if (ready) {
                instrumentation.waitForIdleSync()
                return true
            }
            Thread.sleep(50)
        }
        return false
    }

    /** 「node card」等待超时时的现场：分组页位置、各页偏移、当前分组列表与菜单按钮几何（PR #276 偶发超时取证）。 */
    private fun nodeCardDiagnostics(activity: MainActivity): String {
        var snapshot = "no-sample"
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val fragment = activity.supportFragmentManager.findFragmentById(R.id.fragment_holder) as? ConfigurationFragment
            if (fragment == null || !fragment.isToolbarInitialized) {
                snapshot = "fragment=${activity.supportFragmentManager.findFragmentById(R.id.fragment_holder)?.javaClass?.simpleName}"
                return@runOnMainSync
            }
            val pager = fragment.groupPager
            val inner = pager.getChildAt(0) as? androidx.recyclerview.widget.RecyclerView
            val pages = (0 until (inner?.childCount ?: 0)).joinToString(";") { index ->
                val child = inner!!.getChildAt(index)
                "pos=${inner.getChildAdapterPosition(child)}@left=${child.left},tx=${child.translationX}"
            }
            val group = fragment.getCurrentGroupFragment()
            val list = group?.configurationListView
            val card = list?.findViewHolderForAdapterPosition(0)?.itemView
            val menu = card?.findViewById<View>(R.id.double_column_menu)
            snapshot = "groups=${fragment.adapter.groupList.map { it.id }} current=${pager.currentItem} " +
                "scrollState=${pager.scrollState} innerScrollState=${inner?.scrollState} listScrollState=${list?.scrollState} " +
                "adapterItems=${group?.adapter?.itemCount} list=${list?.let(::screenBounds)?.toShortString()} " +
                "focus=${activity.currentFocus?.javaClass?.simpleName} pages=[$pages] groupFragment=${fragment.adapter.groupFragments.entries.firstOrNull { it.value === group }?.key} " +
                "listChildren=${list?.childCount} cardName=${card?.findViewById<TextView>(R.id.profile_name)?.text} " +
                "card=${card?.let(::screenBounds)?.toShortString()} menu=${menu?.let(::screenBounds)?.toShortString()} " +
                "menuShown=${menu?.isShown} decor=${screenBounds(activity.window.decorView).toShortString()}"
        }
        return snapshot
    }

    private fun screenBounds(view: View): Rect {
        val location = IntArray(2)
        view.getLocationOnScreen(location)
        return Rect(location[0], location[1], location[0] + view.width, location[1] + view.height)
    }

    private fun awaitVisiblePopup(
        instrumentation: android.app.Instrumentation,
        activity: MainActivity,
        expectedText: String,
        deadline: PollDeadline = PollDeadline(SystemClock::uptimeMillis, POPUP_BUDGET_MS),
    ): PopupGeometry {
        val automation = instrumentation.uiAutomation
        val hostWindowBounds = toolbarWindowBounds(instrumentation, activity)
        val hostWindowId = findHostWindowId(automation, hostWindowBounds, activity.packageName)
        return when (val outcome = pollUntil(
            deadline = deadline,
            pauseMs = SAMPLE_PAUSE_MS,
            sleep = Thread::sleep,
            sample = { samplePopup(instrumentation, activity, expectedText, hostWindowBounds, hostWindowId) },
            accept = { true },
        )) {
            is PollOutcome.Satisfied -> outcome.value
            is PollOutcome.TimedOut -> {
                fail(
                    "Popup row '$expectedText' was not found in a non-host application window " +
                        "(${outcome.describe()}). Host=$hostWindowBounds; ${instrumentation.interactiveUiDiagnostics()}",
                )
                error("unreachable")
            }
        }
    }

    /** One non-blocking scan of the interactive windows; never waits, so it cannot extend a deadline. */
    private fun samplePopup(
        instrumentation: android.app.Instrumentation,
        activity: MainActivity,
        expectedText: String,
        hostWindowBounds: Rect,
        hostWindowId: Int?,
    ): Sample<PopupGeometry> {
        val automation = instrumentation.uiAutomation
        val windows = automation.windows
        val matches = mutableListOf<PopupGeometry>()
        val firstRowsSeen = mutableListOf<String>()
        try {
            for (window in windows) {
                val root = window.root ?: continue
                try {
                    val packageName = root.packageName?.toString().orEmpty()
                    if (packageName != activity.packageName) continue
                    val rows = collectVisibleTextRows(root)
                        .distinctBy { Triple(it.text, it.bounds.toShortString(), it.containerClass) }
                        .sortedWith(compareBy<PopupRow> { it.bounds.top }.thenBy { it.bounds.left })
                    firstRowsSeen += "id=${window.id}:${rows.firstOrNull()?.text ?: "<none>"}"
                    if (rows.firstOrNull()?.text != expectedText) continue
                    val windowBounds = Rect()
                    window.getBoundsInScreen(windowBounds)
                    if (window.id == hostWindowId || windowBounds == hostWindowBounds) continue
                    if (!windowBounds.contains(rows.first().bounds)) continue
                    matches += PopupGeometry(
                        window = windowBounds,
                        firstRow = rows.first(),
                        rows = rows,
                        windowId = window.id,
                        windowType = window.type,
                        windowLayer = window.layer,
                        windowTitle = window.title?.toString().orEmpty(),
                        packageName = packageName,
                        windowActive = window.isActive,
                        windowFocused = window.isFocused,
                        windowAccessibilityFocused = window.isAccessibilityFocused,
                        displayId = window.displayId,
                        capturedAtUptime = SystemClock.uptimeMillis(),
                    )
                } finally {
                    root.recycle()
                }
            }
        } finally {
            windows.forEach { it.recycle() }
        }
        if (matches.size > 1) {
            fail(
                "Popup row '$expectedText' matched multiple non-host windows: " +
                    matches.joinToString { "id=${it.windowId},layer=${it.windowLayer},bounds=${it.window}" },
            )
        }
        return matches.singleOrNull()?.let { Sample.Seen(it) }
            ?: Sample.Absent("first row '$expectedText' not found; app windows first rows=$firstRowsSeen")
    }

    private fun collectVisibleTextRows(root: AccessibilityNodeInfo): List<PopupRow> {
        val rows = mutableListOf<PopupRow>()
        collectVisibleTextRows(root, rows, null, "", false)
        return rows
    }

    private fun collectVisibleTextRows(
        node: AccessibilityNodeInfo,
        output: MutableList<PopupRow>,
        parentRowBounds: Rect?,
        parentRowClass: String,
        parentIsMenuItem: Boolean,
    ) {
        val className = node.className?.toString().orEmpty()
        val ownBounds = Rect().also(node::getBoundsInScreen)
        val isMenuItemContainer = node.isVisibleToUser &&
            (className.contains("MenuItem", ignoreCase = true) || className.contains("ListItem", ignoreCase = true)) &&
            ownBounds.width() > 0 && ownBounds.height() > 0
        val rowBounds = if (isMenuItemContainer) ownBounds else parentRowBounds
        val rowClass = if (isMenuItemContainer) className else parentRowClass
        val rowIsMenuItem = isMenuItemContainer || parentIsMenuItem
        if (node.isVisibleToUser) {
            val text = node.text?.toString()?.trim().orEmpty()
            if (text.isNotEmpty()) {
                val textBounds = Rect().also(node::getBoundsInScreen)
                val bounds = rowBounds ?: textBounds
                if (bounds.width() > 0 && bounds.height() > 0) {
                    output += PopupRow(text, Rect(bounds), rowClass.ifEmpty { className }, rowIsMenuItem)
                }
            }
        }
        for (index in 0 until node.childCount) {
            val child = node.getChild(index) ?: continue
            try {
                collectVisibleTextRows(child, output, rowBounds, rowClass, rowIsMenuItem)
            } finally {
                child.recycle()
            }
        }
    }

    private fun captureScreenshot(instrumentation: android.app.Instrumentation, output: File, name: String) {
        val bitmap = checkNotNull(instrumentation.uiAutomation.takeScreenshot()) { "takeScreenshot returned null for $name" }
        try {
            File(output, "$name.webp").outputStream().use { stream ->
                assertTrue(bitmap.compress(Bitmap.CompressFormat.WEBP_LOSSLESS, 100, stream))
            }
        } finally {
            bitmap.recycle()
        }
    }

    private fun awaitImeHiddenStable(label: String, activity: MainActivity): String {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val requiredStableFrames = 3
        var previousFrame: Rect? = null
        var stableFrames = 0
        var latest = "no sample"
        repeat(100) {
            instrumentation.runOnMainSync {
                val decorView = activity.window.decorView
                val insets = ViewCompat.getRootWindowInsets(decorView)
                val visibleFrame = Rect().also(decorView::getWindowVisibleDisplayFrame)
                val systemBarsBottom = insets
                    ?.getInsetsIgnoringVisibility(WindowInsetsCompat.Type.systemBars())
                    ?.bottom
                val baselineBottom = systemBarsBottom?.let { decorView.height - it }
                val imeHidden = insets?.let {
                    !it.isVisible(WindowInsetsCompat.Type.ime()) &&
                        it.getInsets(WindowInsetsCompat.Type.ime()).bottom == 0
                } == true
                val frameAtBaseline = baselineBottom != null && visibleFrame.bottom >= baselineBottom
                val sameFrame = visibleFrame == previousFrame
                stableFrames = if (imeHidden && frameAtBaseline && sameFrame) {
                    stableFrames + 1
                } else if (imeHidden && frameAtBaseline) {
                    1
                } else {
                    0
                }
                previousFrame = Rect(visibleFrame)
                latest = "imeVisible=${insets?.isVisible(WindowInsetsCompat.Type.ime())} " +
                    "imeBottomInset=${insets?.getInsets(WindowInsetsCompat.Type.ime())?.bottom} " +
                    "visibleFrame=${visibleFrame.toShortString()} baselineBottom=$baselineBottom " +
                    "stableFrames=$stableFrames/$requiredStableFrames"
            }
            if (stableFrames >= requiredStableFrames) {
                instrumentation.waitForIdleSync()
                return latest
            }
            Thread.sleep(16L)
        }
        fail("$label IME/layout did not stabilize after More closed: $latest")
        error("unreachable")
    }

    private fun tapSearchCloseButton(instrumentation: android.app.Instrumentation, activity: MainActivity) {
        var closeButton: View? = null
        instrumentation.runOnMainSync {
            val fragment = activity.supportFragmentManager.findFragmentById(R.id.fragment_holder) as ConfigurationFragment
            val search = fragment.toolbar.menu.findItem(R.id.action_search)?.actionView as? SearchView
            assertNotNull("SearchView action is missing", search)
            assertFalse("SearchView is not expanded before tapping its close button", checkNotNull(search).isIconified)
            closeButton = checkNotNull(search).findViewById(androidx.appcompat.R.id.search_close_btn)
            assertNotNull("Search close button is missing", closeButton)
            assertTrue("Search close button is not visible", checkNotNull(closeButton).isShown)
        }
        tapView(instrumentation, checkNotNull(closeButton))
    }

    private fun cleanupActivityUi(instrumentation: android.app.Instrumentation, activity: MainActivity) {
        var searchCloseButton: View? = null
        var shouldTapCloseButton = false
        runCatching {
            instrumentation.runOnMainSync {
                val fragment = activity.supportFragmentManager.findFragmentById(R.id.fragment_holder) as? ConfigurationFragment
                fragment?.toolbar?.dismissPopupMenus()
                val search = fragment?.toolbar?.menu?.findItem(R.id.action_search)?.actionView as? SearchView
                if (search != null && !search.isIconified) {
                    searchCloseButton = search.findViewById(androidx.appcompat.R.id.search_close_btn)
                    shouldTapCloseButton = searchCloseButton?.isShown == true
                }
                WindowCompat.getInsetsController(activity.window, activity.window.decorView)
                    .hide(WindowInsetsCompat.Type.ime())
            }
        }
        if (shouldTapCloseButton) runCatching { tapView(instrumentation, checkNotNull(searchCloseButton)) }
        runCatching {
            instrumentation.runOnMainSync {
                (activity.supportFragmentManager.findFragmentById(R.id.fragment_holder) as? ConfigurationFragment)
                    ?.toolbar?.dismissPopupMenus()
                WindowCompat.getInsetsController(activity.window, activity.window.decorView)
                    .hide(WindowInsetsCompat.Type.ime())
            }
        }
        instrumentation.waitForIdleSync()
    }

    /**
     * BACK 关闭弹窗后要等弹窗窗口真正从窗口列表移除，才能做下一次点按。
     * UI 重设计 PR #276 的 CI（03631ec1 两轮、ca1b2365）三次在同一处失败：BACK 后约 70–100ms 就点节点卡片菜单，
     * 此时弹窗窗口仍在退场，系统把这次触摸交给 ActivityRecordInputSink（logcat「Not sending touch gesture …
     * NO_INPUT_CHANNEL」），菜单没有打开，随后 activeRootIsTarget=true 超时。这是测试与窗口退场的竞态，不是产品缺陷。
     */
    private fun dismissPopup(instrumentation: android.app.Instrumentation, activity: MainActivity) {
        instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        instrumentation.waitForIdleSync()
        val automation = instrumentation.uiAutomation
        val hostWindowBounds = toolbarWindowBounds(instrumentation, activity)
        val hostWindowId = findHostWindowId(automation, hostWindowBounds, activity.packageName)
        val outcome = pollUntil(
            deadline = PollDeadline(SystemClock::uptimeMillis, POPUP_BUDGET_MS),
            pauseMs = SAMPLE_PAUSE_MS,
            sleep = Thread::sleep,
            sample = { sampleLeftoverPopups(automation, activity.packageName, hostWindowBounds, hostWindowId) },
            accept = { it.isEmpty() },
        )
        if (outcome is PollOutcome.TimedOut) {
            fail("Popup window was not removed after BACK (${outcome.describe()}); ${instrumentation.interactiveUiDiagnostics()}")
        }
        instrumentation.waitForIdleSync()
    }

    /** 本应用除宿主窗口外仍存在的应用窗口（即尚未移除的弹窗）。 */
    private fun sampleLeftoverPopups(
        automation: android.app.UiAutomation,
        packageName: String,
        hostWindowBounds: Rect,
        hostWindowId: Int?,
    ): Sample<List<String>> {
        val windows = automation.windows
        val leftovers = mutableListOf<String>()
        try {
            for (window in windows) {
                if (window.type != android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION) continue
                val bounds = Rect()
                window.getBoundsInScreen(bounds)
                if (window.id == hostWindowId || bounds == hostWindowBounds) continue
                val root = window.root ?: continue
                try {
                    if (root.packageName?.toString() == packageName) leftovers += "id=${window.id},bounds=$bounds"
                } finally {
                    root.recycle()
                }
            }
        } finally {
            windows.forEach { it.recycle() }
        }
        return if (leftovers.isEmpty()) Sample.Seen(leftovers) else Sample.Absent("popup still present: $leftovers")
    }

    private fun await(
        label: String,
        timeoutMs: Long = 15_000,
        diagnostics: () -> String = { "" },
        predicate: () -> Boolean,
    ) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val deadline = SystemClock.uptimeMillis() + timeoutMs
        var lastError: Throwable? = null
        while (SystemClock.uptimeMillis() < deadline) {
            var ready = false
            try {
                instrumentation.runOnMainSync { ready = predicate() }
            } catch (error: Throwable) {
                lastError = error
            }
            if (ready) {
                instrumentation.waitForIdleSync()
                return
            }
            Thread.sleep(50)
        }
        val detail = runCatching { diagnostics() }.getOrElse { "diagnostics_failed=$it" }
        fail(
            "Timed out waiting for $label after ${timeoutMs}ms" +
                (lastError?.let { " lastError=$it" }.orEmpty()) + " $detail",
        )
    }

    private companion object {
        /** Budget for one popup to appear (was 60 × 50 ms sleeps plus unbounded scan time). */
        const val POPUP_BUDGET_MS = 3_000L
        /** Single budget for all popup re-samples while waiting for every menu group to be reported. */
        const val MENU_GROUP_BUDGET_MS = 5_000L
        const val SAMPLE_PAUSE_MS = 50L
    }
}
