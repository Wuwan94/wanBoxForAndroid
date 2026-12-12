package io.nekohasekai.sagernet

import android.content.Intent
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import android.os.Build
import android.os.SystemClock
import android.util.Log
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.widget.PopupWindow
import android.widget.TextView
import android.view.accessibility.AccessibilityNodeInfo
import android.accessibilityservice.AccessibilityServiceInfo
import androidx.appcompat.widget.SearchView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.platform.app.InstrumentationRegistry
import androidx.appcompat.widget.ActionMenuView
import androidx.appcompat.widget.ListPopupWindow
import androidx.core.widget.PopupWindowCompat
import androidx.core.view.ViewCompat
import io.nekohasekai.sagernet.database.*
import io.nekohasekai.sagernet.fmt.shadowsocks.ShadowsocksBean
import io.nekohasekai.sagernet.ui.ConfigurationFragment
import io.nekohasekai.sagernet.ui.MainActivity
import io.nekohasekai.sagernet.utils.Theme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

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

    @Test
    fun nodePopupsKeepFirstRowBelowToolbarForWhiteThemeOnly() = runDiagnosticInvocation(
        "nodePopupsKeepFirstRowBelowToolbarForWhiteThemeOnly",
    ) {
        verifyPopupsForTheme("white", Theme.WHITE)
    }

    @Test
    fun nodePopupsAfterCustomThemeInitializationOnly() = runDiagnosticInvocation(
        "nodePopupsAfterCustomThemeInitializationOnly",
    ) {
        verifyPopupsForTheme("custom", Theme.CUSTOM, exercisePopups = false)
        verifyPopupsForTheme("white", Theme.WHITE)
    }

    @Test
    fun nodePopupsKeepFirstRowBelowToolbarWithCustomThemeFirst() = runDiagnosticInvocation(
        "nodePopupsKeepFirstRowBelowToolbarWithCustomThemeFirst",
    ) {
        listOf(
            "custom" to Theme.CUSTOM,
            "white" to Theme.WHITE,
            "light-gray" to Theme.LIGHT_GRAY,
            "black" to Theme.BLACK,
        ).forEach { (themeName, themeId) ->
            // The reported failure is the expanded More popup after custom-theme initialization, on white.
            verifyPopupsForTheme(
                themeName,
                themeId,
                capturePopupBeforeIdle = themeName == "white" && diagnosticInvocationId().isNotBlank(),
            )
        }
    }

    @Test
    fun nodePopupsKeepFirstRowBelowToolbarForCustomThemeOnly() {
        verifyPopupsForTheme("custom", Theme.CUSTOM)
    }

    private fun verifyPopupsForTheme(
        themeName: String,
        themeId: Int,
        exercisePopups: Boolean = true,
        capturePopupBeforeIdle: Boolean = false,
    ) {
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
        var failureScreenshotName: String? = null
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
            await("$themeName node card") {
                val fragment = host.supportFragmentManager.findFragmentById(R.id.fragment_holder) as? ConfigurationFragment
                    ?: return@await false
                val list = fragment.getCurrentGroupFragment()?.configurationListView ?: return@await false
                val card = list.findViewHolderForAdapterPosition(0)?.itemView ?: return@await false
                card.findViewById<TextView>(R.id.profile_name)?.text?.toString() == fixtureNodeName &&
                    card.findViewById<View>(R.id.double_column_menu)?.isShown == true
            }
            await("$themeName collapsed search") {
                val fragment = host.supportFragmentManager.findFragmentById(R.id.fragment_holder) as? ConfigurationFragment
                    ?: return@await false
                val search = fragment.toolbar.menu.findItem(R.id.action_search)?.actionView as? SearchView
                search?.isIconified == true
            }

            if (!exercisePopups) return

            var collapsedMorePreOpenState = ""
            failureScreenshotName = "$themeName-more-search-collapsed"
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
            assertMenuGroupSamples(host, collapsedPopup)
            dismissPopup(instrumentation)
            failureScreenshotName = null

            failureScreenshotName = "$themeName-plus-submenu"
            tapToolbarItem(instrumentation, host, R.id.action_add)
            assertFirstRowBelowToolbar(
                instrumentation,
                host,
                host.getString(R.string.add_profile_methods_manual_settings),
                output,
                "$themeName-plus-submenu",
            )
            dismissPopup(instrumentation)
            failureScreenshotName = null

            failureScreenshotName = "$themeName-node-card-popup"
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
            dismissPopup(instrumentation)
            failureScreenshotName = null

            failureScreenshotName = "$themeName-more-search-expanded"
            tapToolbarItem(instrumentation, host, R.id.action_search)
            awaitExpandedSearch(themeName, host)
            val hideImeStability = hideIme(instrumentation, host)
            var expandedMorePreOpenState = ""
            var expandedMorePostTapState = ""
            val expandedMoreTapTiming = tapToolbarItem(
                instrumentation,
                host,
                R.id.action_misc,
                waitForIdleAfterTap = !capturePopupBeforeIdle,
                afterTap = {
                    if (capturePopupBeforeIdle) expandedMorePostTapState = windowStateOnMain(host)
                },
                beforeTap = {
                    expandedMorePreOpenState = windowStateOnMain(host) + "\n" + hideImeStability
                },
            )
            val expandedPopup = assertFirstRowBelowToolbar(
                instrumentation,
                host,
                host.getString(R.string.resource_update_current_subscription),
                output,
                "$themeName-more-search-expanded",
                preOpenWindowState = if (capturePopupBeforeIdle) {
                    "$expandedMorePreOpenState\npostTapWindowState=$expandedMorePostTapState"
                } else {
                    expandedMorePreOpenState
                },
                waitForIdleBeforePopupLookup = !capturePopupBeforeIdle,
                captureImmediatePopup = capturePopupBeforeIdle,
                tapTiming = expandedMoreTapTiming,
            )
            assertMenuGroupSamples(host, expandedPopup)
            dismissPopup(instrumentation)
            failureScreenshotName = null

            tapSearchCloseButton(instrumentation, host)
            awaitCollapsedSearch(themeName, host)
        } catch (failure: Throwable) {
            testFailure = failure
            failureScreenshotName?.let { screenshotName ->
                if (!File(output, "$screenshotName.failure.txt").isFile) {
                    if (!File(output, "$screenshotName.webp").isFile) {
                        runCatching { captureScreenshot(instrumentation, output, screenshotName) }
                            .exceptionOrNull()?.let(failure::addSuppressed)
                    }
                    writeFailureSidecar(output, screenshotName, failure)
                }
            }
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
        await("$label expanded search") {
            val fragment = activity.supportFragmentManager.findFragmentById(R.id.fragment_holder) as? ConfigurationFragment
                ?: return@await false
            val search = fragment.toolbar.menu.findItem(R.id.action_search)?.actionView as? SearchView
            search != null && !search.isIconified && fragment.toolbar.findViewById<View>(R.id.action_misc)?.isShown == true
        }
    }

    private fun awaitCollapsedSearch(label: String, activity: MainActivity) {
        await("$label collapsed search") {
            val fragment = activity.supportFragmentManager.findFragmentById(R.id.fragment_holder) as? ConfigurationFragment
                ?: return@await false
            val search = fragment.toolbar.menu.findItem(R.id.action_search)?.actionView as? SearchView
            search?.isIconified == true
        }
    }

    private fun assertMenuGroupSamples(activity: MainActivity, popup: PopupGeometry) {
        val visibleTexts = popup.rows.map { it.text }.toSet()
        listOf(
            R.string.resource_update_current_subscription to "subscriptions",
            R.string.menu_export_group to "operations",
            R.string.connection_test_url_test to "tests",
            R.string.node_display_settings to "settings",
        ).forEach { (stringId, groupName) ->
            val expected = activity.getString(stringId)
            assertTrue(
                "The $groupName group item '$expected' is missing from the visible node popup. " +
                    "Visible items: ${visibleTexts.joinToString()}",
                expected in visibleTexts,
            )
        }
    }

    private fun tapToolbarItem(
        instrumentation: android.app.Instrumentation,
        activity: MainActivity,
        itemId: Int,
        waitForIdleAfterTap: Boolean = true,
        afterTap: (() -> Unit)? = null,
        beforeTap: (() -> Unit)? = null,
    ): TapTiming {
        var bounds: Rect? = null
        instrumentation.runOnMainSync {
            val fragment = activity.supportFragmentManager.findFragmentById(R.id.fragment_holder) as ConfigurationFragment
            val itemView = fragment.toolbar.findViewById<View>(itemId)
            assertNotNull("Toolbar action $itemId is not laid out", itemView)
            assertTrue("Toolbar action $itemId is not visible", checkNotNull(itemView).isShown)
            bounds = screenBounds(checkNotNull(itemView))
            beforeTap?.invoke()
        }
        val tapTiming = tapBoundsCenter(instrumentation, checkNotNull(bounds), waitForIdleAfterTap)
        afterTap?.let { callback -> instrumentation.runOnMainSync { callback.invoke() } }
        return tapTiming
    }

    private fun tapView(instrumentation: android.app.Instrumentation, view: View) {
        var bounds: Rect? = null
        instrumentation.runOnMainSync {
            assertTrue("View is not shown for screen-coordinate tap: $view", view.isShown)
            bounds = screenBounds(view)
        }
        tapBoundsCenter(instrumentation, checkNotNull(bounds))
    }

    private fun tapBoundsCenter(
        instrumentation: android.app.Instrumentation,
        bounds: Rect,
        waitForIdleAfterTap: Boolean = true,
    ): TapTiming {
        assertTrue("Cannot tap an empty view: $bounds", bounds.width() > 0 && bounds.height() > 0)
        val x = bounds.exactCenterX()
        val y = bounds.exactCenterY()
        val downTime = SystemClock.uptimeMillis()
        val down = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, x, y, 0).apply {
            source = InputDevice.SOURCE_TOUCHSCREEN
        }
        var upTime = downTime
        var injectionReturnedAtUptime = downTime
        try {
            assertTrue("Touch DOWN injection failed at ($x, $y)", instrumentation.uiAutomation.injectInputEvent(down, true))
            SystemClock.sleep(80)
            upTime = SystemClock.uptimeMillis()
            val up = MotionEvent.obtain(downTime, upTime, MotionEvent.ACTION_UP, x, y, 0).apply {
                source = InputDevice.SOURCE_TOUCHSCREEN
            }
            try {
                assertTrue("Touch UP injection failed at ($x, $y)", instrumentation.uiAutomation.injectInputEvent(up, true))
                injectionReturnedAtUptime = SystemClock.uptimeMillis()
            } finally {
                up.recycle()
            }
        } finally {
            down.recycle()
        }
        if (waitForIdleAfterTap) instrumentation.waitForIdleSync()
        return TapTiming(upTime, injectionReturnedAtUptime)
    }

    private data class TapTiming(
        val actionUpEventTimeUptime: Long,
        val actionUpInjectionReturnedAtUptime: Long,
    )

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
        val capturedAtUptime: Long,
    )

    private data class PopupMechanismSnapshot(
        val details: String,
        val capturedAtUptime: Long,
    )

    private data class PopupTimelineResult(
        val samples: String,
        val initialMechanism: PopupMechanismSnapshot,
    )

    private data class ImeLayoutSnapshot(
        val imeVisible: Boolean?,
        val imeBottomInset: Int?,
        val systemBarsBottomInset: Int?,
        val systemBarsBaselineBottom: Int?,
        val visibleFrame: Rect,
        val decor: Rect,
        val toolbar: Rect,
        val search: Rect?,
        val searchIconified: Boolean?,
        val more: Rect?,
        val moreShown: Boolean,
    ) {
        fun describe(): String =
            "imeVisible=$imeVisible imeBottomInset=$imeBottomInset " +
                "systemBarsBottomInset=$systemBarsBottomInset " +
                "systemBarsBaselineBottom=$systemBarsBaselineBottom " +
                "visibleFrame=${visibleFrame.toShortString()} decor=${decor.toShortString()} " +
                "toolbar=${toolbar.toShortString()} search=${search?.toShortString()} " +
                "searchIconified=$searchIconified more=${more?.toShortString()} moreShown=$moreShown"
    }

    private data class ImeStabilityProgress(
        val stableFrames: Int = 0,
        val failure: Throwable? = null,
        val samples: List<String> = emptyList(),
    )

    private fun assertFirstRowBelowToolbar(
        instrumentation: android.app.Instrumentation,
        activity: MainActivity,
        expectedText: String,
        output: File,
        screenshotName: String,
        preOpenWindowState: String? = null,
        waitForIdleBeforePopupLookup: Boolean = true,
        captureImmediatePopup: Boolean = false,
        tapTiming: TapTiming? = null,
    ): PopupGeometry {
        val immediatePopupLookupStartedAtUptime =
            if (captureImmediatePopup) SystemClock.uptimeMillis() else null
        var immediatePopupLookupFailure: Throwable? = null
        val immediatePopup = if (captureImmediatePopup) {
            try {
                findVisiblePopup(instrumentation, activity, expectedText, maxAttempts = 1)
            } catch (failure: Throwable) {
                immediatePopupLookupFailure = failure
                null
            }
        } else {
            null
        }
        val immediatePopupLookupFinishedAtUptime =
            if (captureImmediatePopup) SystemClock.uptimeMillis() else null
        val immediatePopupDescription = if (!captureImmediatePopup) {
            "not-requested"
        } else if (immediatePopupLookupFailure != null) {
            "lookup-error=${immediatePopupLookupFailure!!::class.java.simpleName}:" +
                immediatePopupLookupFailure!!.message.orEmpty().replace('\n', ' ')
        } else {
            immediatePopup?.let {
                "found window=${it.window.toShortString()} firstRow=${it.firstRow.bounds.toShortString()} " +
                    "visibleRows=${it.rows.size} capturedAtUptime=${it.capturedAtUptime}"
            } ?: "not-accessible-in-first-scan"
        }
        val tapToLookupStartDelayMs = if (tapTiming != null && immediatePopupLookupStartedAtUptime != null) {
            immediatePopupLookupStartedAtUptime - tapTiming.actionUpInjectionReturnedAtUptime
        } else {
            null
        }
        val actionUpEventTimeToLookupStartDelayMs = if (tapTiming != null && immediatePopupLookupStartedAtUptime != null) {
            immediatePopupLookupStartedAtUptime - tapTiming.actionUpEventTimeUptime
        } else {
            null
        }
        if (captureImmediatePopup) {
            File(output, "$screenshotName.immediate-popup.txt").writeText(
                "invocationId=${diagnosticInvocationId()}\n" +
                    "expectedFirstRow=${expectedText.replace('\n', ' ')}\n" +
                    "actionUpEventTimeUptime=${tapTiming?.actionUpEventTimeUptime ?: "not-available"}\n" +
                    "actionUpInjectionReturnedAtUptime=${tapTiming?.actionUpInjectionReturnedAtUptime ?: "not-available"}\n" +
                    "lookupStartedAtUptime=${immediatePopupLookupStartedAtUptime ?: "not-available"}\n" +
                    "lookupFinishedAtUptime=${immediatePopupLookupFinishedAtUptime ?: "not-available"}\n" +
                    "tapToLookupStartDelayMs=${tapToLookupStartDelayMs ?: "not-available"}\n" +
                    "actionUpEventTimeToLookupStartDelayMs=${actionUpEventTimeToLookupStartDelayMs ?: "not-available"}\n" +
                    "immediatePopupSnapshot=$immediatePopupDescription\n" +
                    "immediatePopupLookupFailure=${immediatePopupLookupFailure?.javaClass?.simpleName ?: "none"}\n",
            )
        }
        immediatePopupLookupFailure?.let { throw it }
        if (waitForIdleBeforePopupLookup) instrumentation.waitForIdleSync()
        val popup = try {
            immediatePopup ?: awaitVisiblePopup(instrumentation, activity, expectedText)
        } catch (failure: Throwable) {
            runCatching { captureScreenshot(instrumentation, output, screenshotName) }
                .exceptionOrNull()?.let(failure::addSuppressed)
            writeFailureSidecar(output, screenshotName, failure)
            throw failure
        }
        val toolbar = toolbarGeometry(instrumentation, activity)
        val geometryCapturedAtEpochMillis = System.currentTimeMillis()
        var screenshotCapturedAtEpochMillis = 0L
        val timelineResult = if (expectedText == activity.getString(R.string.resource_update_current_subscription)) {
            try {
                samplePopupTimeline(
                    instrumentation,
                    activity,
                    expectedText,
                    popup,
                    toolbar,
                    initialSampleLabel = if (immediatePopup != null) {
                        "requestedAfter=0ms:immediate-accessibility-match"
                    } else {
                        "requestedAfter=0ms:first-accessibility-match-after-tap"
                    },
                )
            } finally {
                screenshotCapturedAtEpochMillis = captureScreenshot(instrumentation, output, screenshotName)
            }
        } else {
            screenshotCapturedAtEpochMillis = captureScreenshot(instrumentation, output, screenshotName)
            null
        }
        val mechanism = timelineResult?.initialMechanism?.details ?: "not-action_misc-submenu"
        val timeline = timelineResult?.samples ?: "not-action_misc-submenu"
        val popupGap = popup.window.top - toolbar.toolbar.bottom
        val firstRowGap = popup.firstRow.bounds.top - toolbar.toolbar.bottom
        val firstRowInset = popup.firstRow.bounds.top - popup.window.top
        val searchWidth = toolbar.search?.width() ?: -1
        File(output, "$screenshotName.bounds.txt").writeText(
            "invocationId=${diagnosticInvocationId()}\n" +
                "geometryCapturedAtEpochMillis=$geometryCapturedAtEpochMillis\n" +
                "screenshotCapturedAtEpochMillis=$screenshotCapturedAtEpochMillis\n" +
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
                "searchIconified=${toolbar.searchIconified} " +
                "searchWidth=${searchWidth}px more=${toolbar.more?.toShortString()} " +
                "popupMechanism=$mechanism\n" +
                "preOpenWindowState=${preOpenWindowState ?: "not-captured"}\n" +
                "immediatePopupSnapshot=$immediatePopupDescription " +
                "actionUpEventTimeUptime=${tapTiming?.actionUpEventTimeUptime ?: "not-available"} " +
                "actionUpInjectionReturnedAtUptime=${tapTiming?.actionUpInjectionReturnedAtUptime ?: "not-available"} " +
                "tapToLookupStartDelayMs=${tapToLookupStartDelayMs ?: "not-available"} " +
                "actionUpEventTimeToLookupStartDelayMs=${actionUpEventTimeToLookupStartDelayMs ?: "not-available"} " +
                "lookupStartedAtUptime=${immediatePopupLookupStartedAtUptime ?: "not-available"} " +
                "lookupFinishedAtUptime=${immediatePopupLookupFinishedAtUptime ?: "not-available"}\n" +
                "popupTimeline:\n$timeline\n" +
                "popupTopMinusToolbarBottom=${popupGap}px " +
                "firstRowTopMinusToolbarBottom=${firstRowGap}px " +
                "firstRowTopMinusPopupTop=${firstRowInset}px\n" +
                "visiblePopupRows=${popup.rows.joinToString(" | ") {
                    "${it.text}@${it.bounds.toShortString()}[${it.containerClass};menuRow=${it.isMenuItemContainer}]"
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
        val overlapMessage = "First popup row '$expectedText' overlaps the Toolbar: " +
            "row=${popup.firstRow.bounds} toolbar=${toolbar.toolbar}"
        if (popup.firstRow.bounds.top < toolbar.toolbar.bottom) {
            val failure = AssertionError(overlapMessage)
            writeFailureSidecar(output, screenshotName, failure)
            throw failure
        }
        val searchBounds = checkNotNull(toolbar.search) { "SearchView has no screen bounds" }
        val moreBounds = checkNotNull(toolbar.more) { "More action has no screen bounds" }
        val searchIconified = checkNotNull(toolbar.searchIconified) { "SearchView action is missing" }
        assertTrue("SearchView has empty bounds: $searchBounds", searchBounds.width() > 0 && searchBounds.height() > 0)
        assertTrue("More action has empty bounds: $moreBounds", moreBounds.width() > 0 && moreBounds.height() > 0)
        assertFalse(
            "SearchView (iconified=$searchIconified) overlaps More: search=$searchBounds more=$moreBounds",
            Rect.intersects(searchBounds, moreBounds),
        )
        return popup
    }

    private fun writeFailureSidecar(output: File, screenshotName: String, failure: Throwable) {
        val capturedAtEpochMillis = System.currentTimeMillis()
        runCatching {
            File(output, "$screenshotName.failure.txt").writeText(
                "invocationId=${diagnosticInvocationId()}\nscreenshotName=$screenshotName\n" +
                    "capturedAtEpochMillis=$capturedAtEpochMillis\n" +
                    "failureType=${failure::class.java.name}\nfailureMessage=${failure.message.orEmpty()}\n",
            )
        }.exceptionOrNull()?.let(failure::addSuppressed)
    }

    private fun diagnosticInvocationId(): String =
        InstrumentationRegistry.getArguments().getString("preview8DebugInvocationId").orEmpty()

    private fun runDiagnosticInvocation(methodName: String, block: () -> Unit) {
        val invocationId = diagnosticInvocationId()
        if (invocationId.isBlank()) {
            block()
            return
        }
        Log.i("Preview8PopupDiag", "PREVIEW8_DIAG_START invocationId=$invocationId method=$methodName")
        try {
            block()
        } finally {
            Log.i("Preview8PopupDiag", "PREVIEW8_DIAG_END invocationId=$invocationId method=$methodName")
        }
    }

    private fun samplePopupTimeline(
        instrumentation: android.app.Instrumentation,
        activity: MainActivity,
        expectedText: String,
        initialPopup: PopupGeometry,
        initialToolbar: ToolbarGeometry,
        initialSampleLabel: String,
    ): PopupTimelineResult {
        val popupDetectedAt = initialPopup.capturedAtUptime
        val initialMechanism = inspectPopupMechanism(instrumentation, activity, initialPopup.window)
        val samples = mutableListOf<String>()

        fun rowFingerprint(popup: PopupGeometry) = popup.rows.joinToString("|") {
            "${it.text}@${it.bounds.toShortString()}#${it.containerClass}"
        }

        fun appendSample(label: String, popup: PopupGeometry, toolbar: ToolbarGeometry, mechanism: PopupMechanismSnapshot) {
            val windowElapsedMs = popup.capturedAtUptime - popupDetectedAt
            val toolbarElapsedMs = toolbar.capturedAtUptime - popupDetectedAt
            val mechanismElapsedMs = mechanism.capturedAtUptime - popupDetectedAt
            samples += "[DEBUG-POPUP-TIMELINE] $label " +
                "windowElapsed=${windowElapsedMs}ms toolbarElapsed=${toolbarElapsedMs}ms " +
                "mechanismElapsed=${mechanismElapsedMs}ms " +
                "sameWindow=${popup.windowId == initialPopup.windowId} " +
                "sameBounds=${popup.window == initialPopup.window} " +
                "sameFirstRowBounds=${popup.firstRow.bounds == initialPopup.firstRow.bounds} " +
                "sameRows=${rowFingerprint(popup) == rowFingerprint(initialPopup)} " +
                "windowId=${popup.windowId} popup=${popup.window.toShortString()} " +
                "firstRow=${popup.firstRow.bounds.toShortString()} visibleRows=${popup.rows.size} " +
                "toolbar=${toolbar.toolbar.toShortString()} search=${toolbar.search?.toShortString()} " +
                "searchIconified=${toolbar.searchIconified} more=${toolbar.more?.toShortString()} " +
                "mechanism=${mechanism.details}"
        }

        appendSample(initialSampleLabel, initialPopup, initialToolbar, initialMechanism)
        listOf(50L, 100L, 200L, 300L).forEach { targetMs ->
            val remainingMs = targetMs - (SystemClock.uptimeMillis() - popupDetectedAt)
            if (remainingMs > 0) Thread.sleep(remainingMs)
            val popup = awaitVisiblePopup(instrumentation, activity, expectedText)
            val toolbar = toolbarGeometry(instrumentation, activity)
            val mechanism = inspectPopupMechanism(instrumentation, activity, popup.window)
            appendSample("requestedAfter=${targetMs}ms", popup, toolbar, mechanism)
        }
        return PopupTimelineResult(samples.joinToString("\n"), initialMechanism)
    }

    // Temporary, read-only AppCompat 1.6.1 probe for node More-popup positioning.
    private fun inspectPopupMechanism(
        instrumentation: android.app.Instrumentation,
        activity: MainActivity,
        observedWindow: Rect,
    ): PopupMechanismSnapshot {
        var result = "unavailable"
        var capturedAtUptime = 0L
        instrumentation.runOnMainSync {
            result = runCatching {
                val fragment = activity.supportFragmentManager.findFragmentById(R.id.fragment_holder) as ConfigurationFragment
                val toolbar = fragment.toolbar
                val actionMenuView = (0 until toolbar.childCount)
                    .map(toolbar::getChildAt)
                    .filterIsInstance<ActionMenuView>()
                    .single()
                val presenter = reflectedField(actionMenuView, "mPresenter")
                    ?: error("ActionMenuPresenter is unavailable")
                val helper = reflectedField(presenter, "mActionButtonPopup")
                    ?: error("ActionButtonSubmenu helper is unavailable")
                val menuPopup = helper.javaClass.getMethod("getPopup").invoke(helper)
                    ?: error("MenuPopupHelper returned no popup")
                val moreView = toolbar.findViewById<View>(R.id.action_misc)
                    ?: error("More action view is unavailable")
                val listPopupCandidates = buildList {
                    (reflectedField(menuPopup, "mPopup") as? ListPopupWindow)?.let(::add)
                    (reflectedField(menuPopup, "mShowingMenus") as? List<*>)
                        ?.mapNotNullTo(this) { info ->
                            info?.let { reflectedField(it, "window") as? ListPopupWindow }
                        }
                }
                val listPopup = listPopupCandidates.singleOrNull { candidate ->
                    candidate.javaClass.getMethod("getAnchorView").invoke(candidate) === moreView
                } ?: error(
                    "No unique popup anchored to More; popup=${menuPopup.javaClass.name} " +
                        "candidates=${listPopupCandidates.joinToString { candidate ->
                            val candidateAnchor = candidate.javaClass.getMethod("getAnchorView").invoke(candidate)
                            "${candidate.javaClass.name}@${candidateAnchor?.javaClass?.name}:" +
                                (candidateAnchor as? View)?.let(::screenBounds)?.toShortString()
                        }}",
                )
                val popupWindow = reflectedField(listPopup, "mPopup") as? PopupWindow
                    ?: error("AppCompatPopupWindow is unavailable")
                val anchor = listPopup.javaClass.getMethod("getAnchorView").invoke(listPopup) as? View
                    ?: error("Popup anchor is unavailable")
                val contentView = popupWindow.contentView
                val contentBounds = contentView?.let(::screenBounds)
                val popupContext = reflectedField(toolbar, "mPopupContext") as? Context
                    ?: error("Toolbar popup context is unavailable")
                val styleValue = android.util.TypedValue()
                val hasStyle = popupContext.theme.resolveAttribute(
                    androidx.appcompat.R.attr.actionOverflowMenuStyle,
                    styleValue,
                    true,
                )
                val appCompatAttrs = popupContext.obtainStyledAttributes(
                    null,
                    androidx.appcompat.R.styleable.PopupWindow,
                    androidx.appcompat.R.attr.actionOverflowMenuStyle,
                    0,
                )
                val appCompatOverlap = appCompatAttrs.getBoolean(
                    androidx.appcompat.R.styleable.PopupWindow_overlapAnchor,
                    false,
                )
                val hasAppCompatOverlap = appCompatAttrs.hasValue(
                    androidx.appcompat.R.styleable.PopupWindow_overlapAnchor,
                )
                appCompatAttrs.recycle()
                val platformAttrs = popupContext.obtainStyledAttributes(
                    null,
                    intArrayOf(android.R.attr.overlapAnchor),
                    androidx.appcompat.R.attr.actionOverflowMenuStyle,
                    0,
                )
                val platformOverlap = platformAttrs.getBoolean(0, false)
                val hasPlatformOverlap = platformAttrs.hasValue(0)
                platformAttrs.recycle()
                val visibleFrame = Rect()
                activity.window.decorView.getWindowVisibleDisplayFrame(visibleFrame)
                val decorView = activity.window.decorView
                val rootInsets = ViewCompat.getRootWindowInsets(decorView)
                val imeVisible = rootInsets?.isVisible(WindowInsetsCompat.Type.ime())
                val imeBottomInset = rootInsets?.getInsets(WindowInsetsCompat.Type.ime())?.bottom
                val verticalOffset = listPopup.verticalOffset
                val listPopupHeight = listPopup.height
                val inputMethodMode = listPopup.inputMethodMode
                val listView = listPopup.listView
                val listViewSize = listView?.let { "${it.width}x${it.height}" } ?: "unavailable"
                val listViewChildren = listView?.childCount ?: -1
                val firstChildBounds = listView?.getChildAt(0)?.let(::screenBounds)
                val maxHeightRespectingDecorations = if (Build.VERSION.SDK_INT >= 24) {
                    popupWindow.getMaxAvailableHeight(anchor, verticalOffset, false)
                } else {
                    popupWindow.getMaxAvailableHeight(anchor, verticalOffset)
                }
                val maxHeightIgnoringBottomDecorations = if (Build.VERSION.SDK_INT >= 24) {
                    popupWindow.getMaxAvailableHeight(anchor, verticalOffset, true)
                } else {
                    -1
                }
                "presenter=${presenter.javaClass.name} helper=${helper.javaClass.name} " +
                    "menuPopup=${menuPopup.javaClass.name} listPopup=${listPopup.javaClass.name} " +
                    "popupWindow=${popupWindow.javaClass.name} popupContext=${popupContext.javaClass.name} " +
                    "popupTheme=${toolbar.popupTheme} " +
                    "actionOverflowStyle=${if (hasStyle) styleValue.resourceId else 0} " +
                    "appCompatOverlap=$appCompatOverlap(set=$hasAppCompatOverlap) " +
                    "platformOverlap=$platformOverlap(set=$hasPlatformOverlap) " +
                    "actualOverlap=${PopupWindowCompat.getOverlapAnchor(popupWindow)} " +
                    "aboveAnchor=${popupWindow.isAboveAnchor} " +
                    "anchor=${anchor.javaClass.name}@${screenBounds(anchor).toShortString()} " +
                    "popupContent=${contentView?.javaClass?.name}@${contentBounds?.toShortString()} " +
                    "popupWindowSize=${popupWindow.width}x${popupWindow.height} " +
                    "listPopupConfiguredHeight=$listPopupHeight verticalOffset=$verticalOffset " +
                    "inputMethodMode=$inputMethodMode listViewSize=$listViewSize " +
                    "listViewChildren=$listViewChildren firstChild=${firstChildBounds?.toShortString()} " +
                    "observedWindow=${observedWindow.toShortString()} " +
                    "contentInsideObservedWindow=${contentBounds?.let(observedWindow::contains)} " +
                    "maxAvailableHeightRespectingDecorations=$maxHeightRespectingDecorations " +
                    "maxAvailableHeightIgnoringBottomDecorations=$maxHeightIgnoringBottomDecorations " +
                    "imeVisible=$imeVisible imeBottomInset=$imeBottomInset " +
                    "decor=${screenBounds(decorView).toShortString()} visibleFrame=${visibleFrame.toShortString()}"
            }.getOrElse { failure ->
                "diagnosticError=${failure.javaClass.simpleName}:${failure.message}"
            }
            capturedAtUptime = SystemClock.uptimeMillis()
        }
        return PopupMechanismSnapshot(result.replace('\n', ' '), capturedAtUptime)
    }

    private fun reflectedField(instance: Any, name: String): Any? {
        var type: Class<*>? = instance.javaClass
        while (type != null) {
            try {
                val field = type.getDeclaredField(name)
                field.isAccessible = true
                return field.get(instance)
            } catch (_: NoSuchFieldException) {
                type = type.superclass
            }
        }
        return null
    }

    // Must be called on the main thread; this snapshot is taken immediately before the real touch.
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
        var capturedAtUptime = 0L
        instrumentation.runOnMainSync {
            val fragment = activity.supportFragmentManager.findFragmentById(R.id.fragment_holder) as ConfigurationFragment
            toolbarBounds = screenBounds(fragment.toolbar)
            val search = fragment.toolbar.menu.findItem(R.id.action_search)?.actionView as? SearchView
            searchBounds = search?.let(::screenBounds)
            searchIconified = search?.isIconified
            moreBounds = fragment.toolbar.findViewById<View>(R.id.action_misc)?.let(::screenBounds)
            capturedAtUptime = SystemClock.uptimeMillis()
        }
        return ToolbarGeometry(checkNotNull(toolbarBounds), searchBounds, searchIconified, moreBounds, capturedAtUptime)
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

    private fun screenBounds(view: View): Rect {
        val location = IntArray(2)
        view.getLocationOnScreen(location)
        return Rect(location[0], location[1], location[0] + view.width, location[1] + view.height)
    }

    private fun findVisiblePopup(
        instrumentation: android.app.Instrumentation,
        activity: MainActivity,
        expectedText: String,
        maxAttempts: Int,
    ): PopupGeometry? {
        require(maxAttempts > 0) { "Popup lookup requires at least one scan" }
        val automation = instrumentation.uiAutomation
        val hostWindowBounds = toolbarWindowBounds(instrumentation, activity)
        val hostWindowId = findHostWindowId(automation, hostWindowBounds, activity.packageName)
        repeat(maxAttempts) { attempt ->
            val windows = automation.windows
            val matches = mutableListOf<PopupGeometry>()
            try {
                for (window in windows) {
                    val root = window.root ?: continue
                    try {
                        val packageName = root.packageName?.toString().orEmpty()
                        if (packageName != activity.packageName) continue
                        val rows = collectVisibleTextRows(root)
                            .distinctBy { Triple(it.text, it.bounds.toShortString(), it.containerClass) }
                            .sortedWith(compareBy<PopupRow> { it.bounds.top }.thenBy { it.bounds.left })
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
            matches.singleOrNull()?.let { return it }
            if (attempt + 1 < maxAttempts) Thread.sleep(50)
        }
        return null
    }

    private fun awaitVisiblePopup(
        instrumentation: android.app.Instrumentation,
        activity: MainActivity,
        expectedText: String,
    ): PopupGeometry =
        findVisiblePopup(instrumentation, activity, expectedText, maxAttempts = 60) ?: run {
            val hostWindowBounds = toolbarWindowBounds(instrumentation, activity)
            fail(
                "Popup row '$expectedText' was not found in a non-host application window. " +
                    "Host=$hostWindowBounds; ${instrumentation.interactiveUiDiagnostics()}",
            )
            error("unreachable")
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

    private fun captureScreenshot(instrumentation: android.app.Instrumentation, output: File, name: String): Long {
        val screenshotFile = File(output, "$name.webp")
        val captureStartedAtEpochMillis = System.currentTimeMillis()
        var bitmap: Bitmap? = null
        var capturedAtEpochMillis = 0L
        var captureStatus = "failure"
        try {
            val screenshotBitmap = checkNotNull(instrumentation.uiAutomation.takeScreenshot()) {
                "takeScreenshot returned null for $name"
            }
            bitmap = screenshotBitmap
            capturedAtEpochMillis = System.currentTimeMillis()
            screenshotFile.outputStream().use { stream ->
                assertTrue(screenshotBitmap.compress(Bitmap.CompressFormat.WEBP_LOSSLESS, 100, stream))
            }
            captureStatus = "success"
            return capturedAtEpochMillis
        } finally {
            bitmap?.recycle()
            val sha256 = if (screenshotFile.isFile) sha256(screenshotFile) else "missing"
            val captureFinishedAtEpochMillis = System.currentTimeMillis()
            File(output, "$name.capture.txt").writeText(
                "invocationId=${diagnosticInvocationId()}\n" +
                    "sourceMethod=android.app.UiAutomation.takeScreenshot\n" +
                    "captureStartedAtEpochMillis=$captureStartedAtEpochMillis\n" +
                    "capturedAtEpochMillis=$capturedAtEpochMillis\n" +
                    "captureFinishedAtEpochMillis=$captureFinishedAtEpochMillis\n" +
                    "captureStatus=$captureStatus\nsha256=$sha256\n",
            )
        }
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(8192)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { byte ->
            val value = byte.toInt() and 0xff
            "0123456789abcdef"[value ushr 4].toString() + "0123456789abcdef"[value and 0x0f]
        }
    }

    private fun hideIme(instrumentation: android.app.Instrumentation, activity: MainActivity): String {
        val requiredStableFrames = 3
        val timeoutMs = 5_000L
        val startedAt = SystemClock.uptimeMillis()
        val deadline = startedAt + timeoutMs
        val completed = java.util.concurrent.atomic.AtomicBoolean(false)
        val frameObserved = CountDownLatch(1)
        val progressLock = Any()
        var progress = ImeStabilityProgress()
        val samples = mutableListOf<String>()
        var previous: ImeLayoutSnapshot? = null
        var stableFrames = 0

        fun publishProgress(update: ImeStabilityProgress) {
            synchronized(progressLock) {
                if (!completed.get()) progress = update
            }
        }

        val sampleFrame = object : Runnable {
            override fun run() {
                if (completed.get()) return
                val decorView = activity.window.decorView
                val now = SystemClock.uptimeMillis()
                try {
                    val fragment = activity.supportFragmentManager
                        .findFragmentById(R.id.fragment_holder) as? ConfigurationFragment
                        ?: error("ConfigurationFragment is unavailable while waiting for IME stability")
                    val insets = ViewCompat.getRootWindowInsets(decorView)
                    val visibleFrame = Rect().also(decorView::getWindowVisibleDisplayFrame)
                    val decor = screenBounds(decorView)
                    val systemBarsBottomInset = insets
                        ?.getInsetsIgnoringVisibility(WindowInsetsCompat.Type.systemBars())
                        ?.bottom
                    val systemBarsBaselineBottom = systemBarsBottomInset?.let { decor.bottom - it }
                    val toolbar = fragment.toolbar
                    val search = toolbar.menu.findItem(R.id.action_search)?.actionView as? SearchView
                    val more = toolbar.findViewById<View>(R.id.action_misc)
                    val snapshot = ImeLayoutSnapshot(
                        imeVisible = insets?.isVisible(WindowInsetsCompat.Type.ime()),
                        imeBottomInset = insets?.getInsets(WindowInsetsCompat.Type.ime())?.bottom,
                        systemBarsBottomInset = systemBarsBottomInset,
                        systemBarsBaselineBottom = systemBarsBaselineBottom,
                        visibleFrame = visibleFrame,
                        decor = decor,
                        toolbar = screenBounds(toolbar),
                        search = search?.let(::screenBounds),
                        searchIconified = search?.isIconified,
                        more = more?.let(::screenBounds),
                        moreShown = more?.isShown == true,
                    )
                    val visibleFrameAtSystemBarsBaseline = systemBarsBaselineBottom != null &&
                        visibleFrame.bottom >= systemBarsBaselineBottom
                    val ready = snapshot.imeVisible == false && snapshot.imeBottomInset == 0 &&
                        snapshot.searchIconified == false && snapshot.search != null && snapshot.moreShown
                    stableFrames = if (ready && snapshot == previous) stableFrames + 1 else if (ready) 1 else 0
                    previous = snapshot
                    if (samples.size == 8) samples.removeAt(0)
                    samples += "t=${now - startedAt}ms ${snapshot.describe()} " +
                        "visibleFrameAtSystemBarsBaseline=$visibleFrameAtSystemBarsBaseline " +
                        "consecutiveStable=$stableFrames"
                    publishProgress(ImeStabilityProgress(stableFrames, samples = samples.toList()))

                    if (stableFrames >= requiredStableFrames || now >= deadline) {
                        completed.set(true)
                        frameObserved.countDown()
                        return
                    }
                } catch (failure: Throwable) {
                    publishProgress(ImeStabilityProgress(stableFrames, failure, samples.toList()))
                    completed.set(true)
                    frameObserved.countDown()
                    return
                }
                if (!completed.get()) decorView.postOnAnimation(this)
            }
        }

        instrumentation.runOnMainSync {
            WindowCompat.getInsetsController(activity.window, activity.window.decorView)
                .hide(WindowInsetsCompat.Type.ime())
            activity.window.decorView.postOnAnimation(sampleFrame)
        }
        val signaled = frameObserved.await(timeoutMs + 1_000L, TimeUnit.MILLISECONDS)
        if (!signaled) completed.set(true)
        val finalProgress = synchronized(progressLock) { progress }
        finalProgress.failure?.let { throw AssertionError("Failed to sample IME/layout stability", it) }
        val trace = finalProgress.samples.joinToString(" | ")
        assertTrue(
            "IME/insets/window frame/Toolbar did not stabilize for $requiredStableFrames consecutive frames: $trace",
            signaled && finalProgress.stableFrames >= requiredStableFrames,
        )
        instrumentation.waitForIdleSync()
        return "hideImeStability=consecutiveStableFrames=${finalProgress.stableFrames}/$requiredStableFrames " +
            "sampleCount=${finalProgress.samples.size} samples=$trace"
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

    private fun dismissPopup(instrumentation: android.app.Instrumentation) {
        instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        instrumentation.waitForIdleSync()
    }

    private fun await(label: String, predicate: () -> Boolean) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        repeat(100) {
            var ready = false
            instrumentation.runOnMainSync { ready = predicate() }
            if (ready) {
                instrumentation.waitForIdleSync()
                return
            }
            Thread.sleep(50)
        }
        fail("Timed out waiting for $label")
    }
}
