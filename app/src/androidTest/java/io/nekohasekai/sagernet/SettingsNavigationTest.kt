package io.nekohasekai.sagernet

import android.content.Intent
import android.graphics.Bitmap
import android.view.View
import androidx.preference.Preference
import androidx.preference.PreferenceGroupAdapter
import androidx.preference.SwitchPreference
import androidx.test.platform.app.InstrumentationRegistry
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.ui.MainActivity
import io.nekohasekai.sagernet.ui.SettingsFragment
import io.nekohasekai.sagernet.ui.SettingsPreferenceFragment
import java.io.File
import moe.matsuri.nb4a.ui.ExpandablePreferenceCategory
import org.junit.Assert.*
import org.junit.Test

/** Checks the same view-click and preference persistence path used by the manager. */
class SettingsNavigationTest {
    @Test fun homePagesOpenAndPersistChangesAndTheOldRouteRemainsSafe() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val arguments = InstrumentationRegistry.getArguments()
        // Keep this optional evidence run separate from the CI screenshot-count contract.
        val output = if (arguments.getString("captureSettingsScreenshots") == "true") {
            val root = arguments.getString("additionalTestOutputDir")?.let(::File)
                ?: context.externalMediaDirs.firstOrNull()?.resolve("additional_test_output") ?: context.filesDir
            root.resolve("settings-after").apply { mkdirs() }
        } else null
        val pages = listOf(
            Triple(R.id.settings_root, R.string.minimal_connection, "strictRoute"),
            Triple(R.id.settings_dns, R.string.minimal_dns, "enableDnsRouting"),
            Triple(R.id.settings_network, R.string.minimal_network, "blockQuic"),
            Triple(R.id.settings_appearance, R.string.minimal_appearance, "confirmProfileDelete"),
        )
        val screenNames = listOf("connection", "dns", "network", "appearance")
        // Phase 2 §4.2：新增子页只做可见性断言（core 页没有可切换的静态开关）。
        val extraPages = listOf(
            Triple(R.id.settings_core, R.string.minimal_core,
                listOf("hotUpdateModuleStatus", "healthCheckMode", "moduleRestartCore", "exportDiagnostics")),
            Triple(R.id.settings_security, R.string.minimal_security,
                listOf("rulesProvider", "subscriptionConnectionPolicy")),
            // §4.8 回归：瘦管理器（CoreRuntime.available=false）下测速三项不再被 requiresCore 隐藏。
            Triple(R.id.settings_testing, R.string.minimal_testing,
                listOf("speedTestMode", "speedTestTimeoutMs", "simpleDownloadURL")),
            Triple(R.id.settings_maintenance, R.string.minimal_maintenance,
                listOf("logLevel", "clearCache", "resetSettings")),
        )
        val extraScreenNames = listOf("core", "security", "testing", "maintenance")
        // Phase 2 §4.3：折叠组默认收起，展开后子项可见。
        val collapsedGroups = listOf(
            Triple(R.id.settings_network, "categoryFragment", "enableTLSFragment"),
            Triple(R.id.settings_network, "categorySharedInterception", "sharedInterceptionEnabled"),
            Triple(R.id.settings_security, "categoryTlsSecurity", "globalAllowInsecure"),
            Triple(R.id.settings_maintenance, "categoryAdvancedConfig", "globalCustomConfig"),
        )
        val store = DataStore.configurationStore
        val original = pages.associate { (_, _, key) -> key to store.getBoolean(key) }
        val activity = instrumentation.startActivitySync(
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        ) as MainActivity

        fun onMain(block: () -> Unit) = instrumentation.runOnMainSync(block)
        fun landing() = activity.supportFragmentManager.findFragmentById(R.id.fragment_holder) as? SettingsFragment
        fun page() = landing()?.childFragmentManager?.findFragmentById(R.id.settings) as? SettingsPreferenceFragment
        fun await(description: String, predicate: () -> Boolean) {
            repeat(100) {
                instrumentation.waitForIdleSync()
                var ready = false
                onMain { ready = predicate() }
                if (ready) return
                Thread.sleep(75)
            }
            fail("Settings did not become ready: $description")
        }
        fun capture(name: String) {
            val target = output?.resolve("$name.png") ?: return
            instrumentation.waitForIdleSync()
            val bitmap = checkNotNull(instrumentation.uiAutomation.takeScreenshot())
            try {
                target.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
            } finally {
                bitmap.recycle()
            }
        }
        fun awaitHome() = await("home") { activity.findViewById<View>(R.id.settings_dns)?.isShown == true }

        try {
            onMain { activity.displayFragmentWithId(R.id.nav_settings) }
            awaitHome()
            onMain {
                val legacyId = context.resources.getIdentifier("settings_advanced_row", "id", context.packageName)
                if (legacyId != 0) assertNull(activity.findViewById<View>(legacyId))
            }
            capture("home")
            pages.forEachIndexed { index, (row, title, key) ->
                onMain { assertTrue(activity.findViewById<View>(row).performClick()) }
                await(key) { page()?.view != null && page()?.findPreference<SwitchPreference>(key)?.isVisible == true }
                capture(screenNames[index])
                var expected = false
                var position = -1
                onMain {
                    assertEquals(activity.getString(title), landing()!!.toolbar.title.toString())
                    val fragment = page()!!
                    val pref = fragment.findPreference<SwitchPreference>(key)!!
                    assertTrue(pref.isEnabled)
                    expected = !pref.isChecked
                    position = (fragment.listView.adapter as PreferenceGroupAdapter).getPreferenceAdapterPosition(key)
                    assertTrue("$key is displayed in the preference adapter", position >= 0)
                    fragment.listView.scrollToPosition(position)
                }
                await("laid out $key") { page()?.listView?.findViewHolderForAdapterPosition(position)?.itemView?.isShown == true }
                onMain { assertTrue(page()!!.listView.findViewHolderForAdapterPosition(position)!!.itemView.performClick()) }
                await("persisted $key") { store.getBoolean(key) == expected }
                onMain { assertTrue(landing()!!.onBackPressed()) }
                awaitHome()
                onMain { assertTrue(activity.findViewById<View>(row).performClick()) }
                await("reopened $key") { page()?.findPreference<SwitchPreference>(key)?.isChecked == expected }
                onMain { assertTrue(landing()!!.onBackPressed()) }
                awaitHome()
            }
            extraPages.forEachIndexed { index, (row, title, keys) ->
                onMain { assertTrue(activity.findViewById<View>(row).performClick()) }
                await(keys.first()) {
                    page()?.view != null && page()?.findPreference<Preference>(keys.first())?.isVisible == true
                }
                capture(extraScreenNames[index])
                onMain {
                    assertEquals(activity.getString(title), landing()!!.toolbar.title.toString())
                    val fragment = page()!!
                    keys.forEach { key ->
                        assertTrue("$key must be visible", fragment.findPreference<Preference>(key)?.isVisible == true)
                    }
                }
                onMain { assertTrue(landing()!!.onBackPressed()) }
                awaitHome()
            }
            collapsedGroups.forEach { (row, categoryKey, childKey) ->
                onMain { assertTrue(activity.findViewById<View>(row).performClick()) }
                await(categoryKey) { page()?.view != null && page()?.findPreference<Preference>(categoryKey) != null }
                onMain {
                    val fragment = page()!!
                    val category = fragment.findPreference<ExpandablePreferenceCategory>(categoryKey)
                    assertNotNull("missing collapsible category $categoryKey", category)
                    category!!.setExpanded(false)
                    assertFalse("$childKey must stay hidden while $categoryKey is collapsed",
                        fragment.findPreference<Preference>(childKey)!!.isVisible)
                    category.setExpanded(true)
                    assertTrue("$childKey must be visible after expanding $categoryKey",
                        fragment.findPreference<Preference>(childKey)!!.isVisible)
                }
                onMain { assertTrue(landing()!!.onBackPressed()) }
                awaitHome()
            }
            // Phase 2 §4.10：其余首页入口可点开并回到设置首页（仅截图运行，导航本身不做断言）。
            if (output != null) {
                listOf(
                    R.id.settings_backup to "backup", R.id.settings_tools to "tools",
                    R.id.settings_docs to "docs", R.id.settings_logs to "logs",
                    R.id.settings_about to "about",
                ).forEach { (row, name) ->
                    onMain { assertTrue(activity.findViewById<View>(row).performClick()) }
                    instrumentation.waitForIdleSync()
                    capture(name)
                    onMain { activity.displayFragmentWithId(R.id.nav_settings) }
                    awaitHome()
                }
            }
            onMain { activity.displayFragment(SettingsFragment.forSection("advanced")) }
            await("legacy route") { page()?.findPreference<SwitchPreference>("strictRoute")?.isVisible == true }
            onMain { assertEquals(activity.getString(R.string.minimal_connection), landing()!!.toolbar.title.toString()) }
        } finally {
            onMain { activity.finish() }
            instrumentation.waitForIdleSync()
            original.forEach { (key, value) -> store.putBoolean(key, value) }
        }
    }
}
