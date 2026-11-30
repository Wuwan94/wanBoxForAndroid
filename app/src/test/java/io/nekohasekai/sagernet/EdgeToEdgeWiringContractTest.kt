package io.nekohasekai.sagernet

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class EdgeToEdgeWiringContractTest {

    @Test
    fun manifestEnablesAndroidXBackInvocationByDefault() {
        val manifest = File("src/main/AndroidManifest.xml").readText()

        assertTrue(manifest.contains("android:enableOnBackInvokedCallback=\"true\""))
    }

    @Test
    fun themedActivityUsesTheSharedRootSafeAreaPolicy() {
        val activity = File("src/main/java/io/nekohasekai/sagernet/ui/ThemedActivity.kt").readText()
        val policy = File("src/main/java/io/nekohasekai/sagernet/widget/WindowInsetsPolicy.kt").readText()
        val onCreate = activity
            .substringAfter("override fun onCreate(savedInstanceState: Bundle?) {")
            .substringBefore("\n    }")
        val contentViewOverrides = activity
            .substringAfter("override fun setContentView(view: View?) {")
            .substringBefore("override fun setTheme(resId: Int)")

        assertTrue(activity.contains("WindowInsetsPolicy.configureWindow(window)"))
        assertTrue(activity.contains("contentContainer.getChildAt(0)"))
        assertTrue(activity.contains("WindowInsetsPolicy.applySafeAreaPadding("))
        assertTrue(activity.contains("includeBottom = includeBottomInsetInContentRoot"))
        assertTrue(activity.contains("android.R.id.content"))
        assertTrue(onCreate.contains("configureWindowInsets()"))
        assertTrue(contentViewOverrides.contains("applyContentInsets()"))
        assertTrue(policy.contains("WindowCompat.setDecorFitsSystemWindows(window, false)"))
        assertTrue(policy.contains("includeHorizontal: Boolean = true"))
    }

    @Test
    fun mainBottomNavigationOwnsBottomInsetsAndHasStructuralSpace() {
        val mainActivity = File("src/main/java/io/nekohasekai/sagernet/ui/MainActivity.kt").readText()
        val themedActivity = File("src/main/java/io/nekohasekai/sagernet/ui/ThemedActivity.kt").readText()
        val layout = File("src/main/res/layout/layout_main.xml").readText()
        val normalizedMainActivity = mainActivity.replace(Regex("\\s+"), " ")

        assertTrue(themedActivity.contains("protected open val includeBottomInsetInContentRoot: Boolean = true"))
        assertTrue(themedActivity.contains("includeBottom = includeBottomInsetInContentRoot"))
        assertTrue(mainActivity.contains("override val includeBottomInsetInContentRoot = false"))
        assertTrue(normalizedMainActivity.contains("WindowInsetsPolicy.applySafeAreaPadding( binding.bottomNav,"))
        assertTrue(normalizedMainActivity.contains(
            "includeTop = false, includeHorizontal = false, includeBottom = true"
        ))
        assertFalse(mainActivity.contains("bottomNav.addOnLayoutChangeListener"))
        assertTrue(layout.contains("android:orientation=\"vertical\""))
        assertTrue(layout.indexOf("@+id/bottom_nav") > layout.indexOf("@+id/fragment_holder"))

        val verticalLayoutStart = layout.indexOf("<LinearLayout")
        assertTrue(verticalLayoutStart >= 0)
        val verticalLayoutEnd = layout.indexOf("</LinearLayout>", verticalLayoutStart)
        assertTrue(verticalLayoutEnd > verticalLayoutStart)
        val verticalLayout = layout.substring(verticalLayoutStart, verticalLayoutEnd)
        assertTrue(verticalLayout.contains("@+id/fragment_holder"))
        assertTrue(verticalLayout.contains("@+id/bottom_nav"))

        val fragmentHolder = layout.substringAfter("android:id=\"@+id/fragment_holder\"")
            .substringBefore("/>")
        assertTrue(fragmentHolder.contains("android:layout_height=\"0dp\""))
        assertTrue(fragmentHolder.contains("android:layout_weight=\"1\""))
    }

    @Test
    fun floatingThemedDialogKeepsItsWindowBoundsAndSkipsRootInsets() {
        val activity = File("src/main/java/io/nekohasekai/sagernet/ui/ThemedActivity.kt").readText()
        val switchActivity = File("src/main/java/io/nekohasekai/sagernet/ui/SwitchActivity.kt").readText()
        val manifest = File("src/main/AndroidManifest.xml").readText()
        val themes = File("src/main/res/values/themes.xml").readText()
        val nodeDialog = File("src/main/java/io/nekohasekai/sagernet/ui/NodeSelectDialogActivity.kt").readText()

        assertTrue(switchActivity.contains("override val isDialog = true"))
        assertTrue(manifest.contains("android:name=\"io.nekohasekai.sagernet.ui.SwitchActivity\""))
        assertTrue(manifest.contains("android:theme=\"@style/Theme.SagerNet.Dialog\""))
        assertTrue(themes.contains("name=\"Theme.SagerNet.Dialog\" parent=\"Theme.Material3.DayNight.Dialog.Alert\""))

        val windowInsetsSetup = activity
            .substringAfter("private fun configureWindowInsets() {")
            .substringBefore("\n    }")
        assertTrue(windowInsetsSetup.trimStart().startsWith("if (isDialog) return"))
        assertTrue(windowInsetsSetup.contains("WindowInsetsPolicy.configureWindow(window)"))

        val rootInsetsSetup = activity
            .substringAfter("private fun applyContentInsets() {")
            .substringBefore("\n    }")
        assertTrue(rootInsetsSetup.trimStart().startsWith("if (isDialog) return"))
        assertTrue(rootInsetsSetup.contains("includeBottom = includeBottomInsetInContentRoot"))
        assertTrue(nodeDialog.contains("WindowInsetsPolicy.configureWindow(window, lightSystemBars = !Theme.usingNightMode())"))
        assertTrue(nodeDialog.contains("WindowInsetsPolicy.applySafeAreaPadding(binding.dialogBackdrop)"))
    }

    @Test
    fun platformBackOverridesUseAndroidXDispatcherCallbacks() {
        val activitySources = listOf(
            "src/main/java/io/nekohasekai/sagernet/ui/profile/ProfileSettingsActivity.kt",
            "src/main/java/io/nekohasekai/sagernet/ui/profile/ConfigEditActivity.kt",
            "src/main/java/io/nekohasekai/sagernet/ui/GroupSettingsActivity.kt",
            "src/main/java/io/nekohasekai/sagernet/ui/RouteSettingsActivity.kt",
            "src/main/java/io/nekohasekai/sagernet/ui/GroupEditorActivity.kt",
            "src/main/java/io/nekohasekai/sagernet/ui/profile/BalancerPriorityActivity.kt",
        ).map { File(it).readText() }

        activitySources.forEach { source ->
            assertFalse(source.contains("override fun onBackPressed()"))
            assertTrue(source.contains("OnBackPressedCallback"))
            assertTrue(source.contains("onBackPressedDispatcher.addCallback"))
        }
    }

    @Test
    fun assetsActivityLeavesBackNavigationToTheDefaultDispatcher() {
        val activity = File("src/main/java/io/nekohasekai/sagernet/ui/AssetsActivity.kt").readText()

        assertFalse(activity.contains("OnBackPressedCallback"))
        assertFalse(activity.contains("override fun onBackPressed()"))
        assertTrue(activity.contains("onBackPressedDispatcher.onBackPressed()"))
    }

    @Test
    fun balancerToolbarHomeUsesDispatcherAndStillReturnsItsResult() {
        val activity = File(
            "src/main/java/io/nekohasekai/sagernet/ui/profile/BalancerPriorityActivity.kt"
        ).readText()
        val homeHandler = activity
            .substringAfter("override fun onOptionsItemSelected(item: MenuItem): Boolean {")
            .substringBefore("\n    private fun tierLabel")

        assertTrue(activity.contains("override fun handleOnBackPressed() = finishWithResult()"))
        assertTrue(homeHandler.contains("onBackPressedDispatcher.onBackPressed()"))
        assertFalse(homeHandler.contains("finishWithResult()"))
        assertTrue(activity.contains("putExtra(EXTRA_PRIORITY_ORDER, orderedIds.toLongArray())"))
        assertTrue(activity.contains("putExtra(EXTRA_EXCLUDED_IDS, excludedIds.toLongArray())"))
        assertTrue(activity.contains("putExtra(EXTRA_LOOSE_IDS, looseIds.toLongArray())"))
    }

    @Test
    fun landingIpBottomSheetAppliesOnlyHorizontalAndBottomInsets() {
        val bottomSheet = File(
            "src/main/java/io/nekohasekai/sagernet/widget/LandingIpBottomSheet.kt"
        ).readText()

        assertTrue(
            bottomSheet.contains("WindowInsetsPolicy.applySafeAreaPadding(view, includeTop = false)")
        )
    }
}
