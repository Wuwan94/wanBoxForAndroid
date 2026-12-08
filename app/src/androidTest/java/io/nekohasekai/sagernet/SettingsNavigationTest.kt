package io.nekohasekai.sagernet

import android.content.Intent
import android.graphics.Bitmap
import android.view.View
import androidx.preference.PreferenceGroupAdapter
import androidx.preference.SwitchPreference
import androidx.test.platform.app.InstrumentationRegistry
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.ui.MainActivity
import io.nekohasekai.sagernet.ui.SettingsFragment
import io.nekohasekai.sagernet.ui.SettingsPreferenceFragment
import java.io.File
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
            Triple(R.id.settings_root, R.string.minimal_root, "strictRoute"),
            Triple(R.id.settings_dns, R.string.minimal_dns, "enableDnsRouting"),
            Triple(R.id.settings_network, R.string.minimal_network, "blockQuic"),
            Triple(R.id.settings_appearance, R.string.minimal_appearance, "confirmProfileDelete"),
        )
        val screenNames = listOf("connection-core", "dns", "network", "appearance")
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
            onMain { activity.displayFragment(SettingsFragment.forSection("advanced")) }
            await("legacy route") { page()?.findPreference<SwitchPreference>("strictRoute")?.isVisible == true }
            onMain { assertEquals(activity.getString(R.string.minimal_root), landing()!!.toolbar.title.toString()) }
        } finally {
            onMain { activity.finish() }
            instrumentation.waitForIdleSync()
            original.forEach { (key, value) -> store.putBoolean(key, value) }
        }
    }
}
