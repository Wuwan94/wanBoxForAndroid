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
import android.view.accessibility.AccessibilityNodeInfo
import android.accessibilityservice.AccessibilityServiceInfo
import androidx.appcompat.widget.SearchView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.platform.app.InstrumentationRegistry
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
        var activity: MainActivity? = null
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
                    name = "菜单布局测试节点"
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

            await("$themeName nodes page") {
                val fragment = host.supportFragmentManager.findFragmentById(R.id.fragment_holder) as? ConfigurationFragment
                fragment?.isToolbarInitialized == true && fragment.adapter.groupList.isNotEmpty()
            }
            instrumentation.runOnMainSync {
                val fragment = host.supportFragmentManager.findFragmentById(R.id.fragment_holder) as ConfigurationFragment
                val allIndex = fragment.adapter.groupList.indexOfFirst {
                    it.id == ConfigurationFragment.ALL_GROUPS_SENTINEL_ID
                }
                if (allIndex >= 0) fragment.groupPager.setCurrentItem(allIndex, false)
            }
            await("$themeName node card") {
                val fragment = host.supportFragmentManager.findFragmentById(R.id.fragment_holder) as? ConfigurationFragment
                    ?: return@await false
                val list = fragment.getCurrentGroupFragment()?.configurationListView ?: return@await false
                val card = list.findViewHolderForAdapterPosition(0)?.itemView ?: return@await false
                card.findViewById<View>(R.id.double_column_menu)?.isShown == true
            }
            await("$themeName collapsed search") {
                val fragment = host.supportFragmentManager.findFragmentById(R.id.fragment_holder) as? ConfigurationFragment
                    ?: return@await false
                val search = fragment.toolbar.menu.findItem(R.id.action_search)?.actionView as? SearchView
                search?.isIconified == true
            }

            tapToolbarItem(instrumentation, host, R.id.action_misc)
            val collapsedPopup = assertFirstRowBelowToolbar(
                instrumentation,
                host,
                host.getString(R.string.resource_update_current_subscription),
                output,
                "$themeName-more-search-collapsed",
            )
            assertMenuGroupSamples(host, collapsedPopup)
            dismissPopup(instrumentation)

            tapToolbarItem(instrumentation, host, R.id.action_add)
            assertFirstRowBelowToolbar(
                instrumentation,
                host,
                host.getString(R.string.add_profile_methods_manual_settings),
                output,
                "$themeName-plus-submenu",
            )
            dismissPopup(instrumentation)

            var nodeMenuButton: View? = null
            instrumentation.runOnMainSync {
                val fragment = host.supportFragmentManager.findFragmentById(R.id.fragment_holder) as ConfigurationFragment
                nodeMenuButton = fragment.getCurrentGroupFragment()!!.configurationListView
                    .findViewHolderForAdapterPosition(0)!!.itemView.findViewById<View>(R.id.double_column_menu)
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

            tapToolbarItem(instrumentation, host, R.id.action_search)
            awaitExpandedSearch(themeName, host)
            hideIme(instrumentation, host)
            tapToolbarItem(instrumentation, host, R.id.action_misc)
            val expandedPopup = assertFirstRowBelowToolbar(
                instrumentation,
                host,
                host.getString(R.string.resource_update_current_subscription),
                output,
                "$themeName-more-search-expanded",
            )
            assertMenuGroupSamples(host, expandedPopup)
            dismissPopup(instrumentation)

            tapSearchCloseButton(instrumentation, host)
            awaitCollapsedSearch(themeName, host)
            tapToolbarItem(instrumentation, host, R.id.action_search)
            awaitExpandedSearch("$themeName reopened", host)
            hideIme(instrumentation, host)
            tapSearchCloseButton(instrumentation, host)
            awaitCollapsedSearch("$themeName final", host)
        } finally {
            try {
                activity?.let { host ->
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
                    assertTrue("$themeName activity was not destroyed before fixture cleanup", destroyed)
                }
            } finally {
                try {
                    if (groupId > 0L) runBlocking { GroupManager.deleteGroup(groupId) }
                } finally {
                    DataStore.selectedProxy = oldSelectedProxy
                    DataStore.selectedGroup = oldSelectedGroup
                    DataStore.groupLayoutMode = oldLayout
                    DataStore.nodeColumnCount = oldColumns
                    DataStore.showSubscriptionInfoCard = oldInfo
                    DataStore.appTheme = oldTheme
                    DataStore.nightTheme = oldNightTheme
                    DataStore.customThemeColor = oldCustomColor
                    instrumentation.runOnMainSync { Theme.applyNightTheme() }
                    uiAutomation.serviceInfo = checkNotNull(uiAutomation.serviceInfo).apply {
                        flags = oldAccessibilityFlags
                    }
                    instrumentation.waitForIdleSync()
                }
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
            R.string.action_export to "operations",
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

    private fun tapToolbarItem(instrumentation: android.app.Instrumentation, activity: MainActivity, itemId: Int) {
        var bounds: Rect? = null
        instrumentation.runOnMainSync {
            val fragment = activity.supportFragmentManager.findFragmentById(R.id.fragment_holder) as ConfigurationFragment
            val itemView = fragment.toolbar.findViewById<View>(itemId)
            assertNotNull("Toolbar action $itemId is not laid out", itemView)
            assertTrue("Toolbar action $itemId is not visible", checkNotNull(itemView).isShown)
            bounds = screenBounds(checkNotNull(itemView))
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
    )

    private data class ToolbarGeometry(
        val toolbar: Rect,
        val search: Rect?,
        val more: Rect?,
    )

    private fun assertFirstRowBelowToolbar(
        instrumentation: android.app.Instrumentation,
        activity: MainActivity,
        expectedText: String,
        output: File,
        screenshotName: String,
    ): PopupGeometry {
        instrumentation.waitForIdleSync()
        val popup = try {
            awaitVisiblePopup(instrumentation, activity, expectedText)
        } finally {
            captureScreenshot(instrumentation, output, screenshotName)
        }
        val toolbar = toolbarGeometry(instrumentation, activity)
        val popupGap = popup.window.top - toolbar.toolbar.bottom
        val firstRowGap = popup.firstRow.bounds.top - toolbar.toolbar.bottom
        val firstRowInset = popup.firstRow.bounds.top - popup.window.top
        val searchWidth = toolbar.search?.width() ?: -1
        File(output, "$screenshotName.bounds.txt").writeText(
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
                "searchWidth=${searchWidth}px more=${toolbar.more?.toShortString()} " +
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
        assertTrue(
            "First row '$expectedText' was not associated with a visible menu-item container: " +
                "class=${popup.firstRow.containerClass} bounds=${popup.firstRow.bounds}",
            popup.firstRow.isMenuItemContainer,
        )
        assertTrue(
                "Popup window for '$expectedText' overlaps the Toolbar: popup=${popup.window} " +
                "firstRow=${popup.firstRow.bounds} toolbar=${toolbar.toolbar} gap=${popupGap}px " +
                "windowId=${popup.windowId} type=${popup.windowType} layer=${popup.windowLayer}",
            popup.window.top >= toolbar.toolbar.bottom,
        )
        assertTrue(
            "First popup row '$expectedText' overlaps the Toolbar: row=${popup.firstRow.bounds} " +
                "toolbar=${toolbar.toolbar}",
            popup.firstRow.bounds.top >= toolbar.toolbar.bottom,
        )
        return popup
    }

    private fun toolbarGeometry(instrumentation: android.app.Instrumentation, activity: MainActivity): ToolbarGeometry {
        var toolbarBounds: Rect? = null
        var searchBounds: Rect? = null
        var moreBounds: Rect? = null
        instrumentation.runOnMainSync {
            val fragment = activity.supportFragmentManager.findFragmentById(R.id.fragment_holder) as ConfigurationFragment
            toolbarBounds = screenBounds(fragment.toolbar)
            val search = fragment.toolbar.menu.findItem(R.id.action_search)?.actionView as? SearchView
            searchBounds = search?.let(::screenBounds)
            moreBounds = fragment.toolbar.findViewById<View>(R.id.action_misc)?.let(::screenBounds)
        }
        return ToolbarGeometry(checkNotNull(toolbarBounds), searchBounds, moreBounds)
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

    private fun awaitVisiblePopup(
        instrumentation: android.app.Instrumentation,
        activity: MainActivity,
        expectedText: String,
    ): PopupGeometry {
        val automation = instrumentation.uiAutomation
        val hostWindowBounds = toolbarWindowBounds(instrumentation, activity)
        val hostWindowId = findHostWindowId(automation, hostWindowBounds, activity.packageName)
        repeat(60) {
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
                        )
                    } finally {
                        root.recycle()
                    }
                }
            } finally {
                windows.forEach { it.recycle() }
            }
            matches.maxWithOrNull(
                compareBy<PopupGeometry> { if (it.windowActive) 1 else 0 }
                    .thenBy { if (it.windowFocused) 1 else 0 }
                    .thenBy { it.windowLayer },
            )?.let { return it }
            Thread.sleep(50)
        }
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

    private fun hideIme(instrumentation: android.app.Instrumentation, activity: MainActivity) {
        instrumentation.runOnMainSync {
            WindowCompat.getInsetsController(activity.window, activity.window.decorView)
                .hide(WindowInsetsCompat.Type.ime())
        }
        instrumentation.waitForIdleSync()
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
