// @author 雾晚
package io.nekohasekai.sagernet

import io.nekohasekai.sagernet.ui.MoreMenuWaitAction
import io.nekohasekai.sagernet.ui.moreMenuActionAfterWait
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Source-level wiring locks for preview.7 fixes whose Android runtime is CI-only. */
class Preview7FixesContractTest {
    private fun source(path: String) = File("src/main/java/io/nekohasekai/sagernet/$path").readText()

    @Test
    fun f2BypassLanInCorePrecedesClashModeAndUserRulesAndUsesUnifiedCidrs() {
        val rules = io.nekohasekai.sagernet.fmt.lanDirectRules(bypassLan = false, bypassLanInCore = true)
        assertEquals(1, rules.size)
        assertEquals(io.nekohasekai.sagernet.fmt.TAG_BYPASS, rules.single().outbound)
        assertTrue(rules.single().ip_cidr.containsAll(io.nekohasekai.sagernet.fmt.LAN_DIRECT_CIDRS))
        assertTrue(rules.single().ip_cidr.contains("100.64.0.0/10"))
        assertFalse(rules.single().ip_cidr.contains("fc00::/18"))
        // Monolithic route.rules ordering anchor: LAN rules are appended before clash_mode rules.
        val text = source("fmt/ConfigBuilder.kt")
        val bypass = text.indexOf("route.rules.addAll(lanDirectRules(")
        val clash = text.indexOf("clash_mode = \"global\"")
        assertTrue(bypass > 0 && clash > bypass)
    }

    @Test
    fun f3InvalidFilterIsExplicitFailureAndDisablesShrinkBreakerOnlyWhenApplied() {
        val text = source("group/RawUpdater.kt")
        assertTrue(text.contains("SubscriptionFailureReason.INVALID_FILTER"))
        assertTrue(text.contains("var filterApplied = false"))
        assertTrue(text.contains("val isShrunkTooMuch = !filterApplied"))
        assertFalse(text.contains("val isShrunkTooMuch = !isFilterActive"))
        assertTrue(File("src/main/res/values-zh-rCN/strings.xml").readText()
            .contains("name=\"subscription_reason_invalid_filter\""))
    }

    @Test
    fun f12F13ChainResolutionIsCycleSafeAndTagCacheFirst() {
        val text = source("fmt/ConfigBuilder.kt")
        assertTrue(text.contains("resolveChainInternal(visited: MutableSet<Long>"))
        assertTrue(text.contains("frontProxy.id != id"))
        assertTrue(text.contains("tagMap[entity.id]?.let { return it }"))
        assertTrue(text.contains("list.mapNotNull { tagMap[it.id] }.distinct()"))
    }

    @Test
    fun f14UpdaterRereadsLiveGroupAndOnlyMergesOwnedFields() {
        val body = source("group/RawUpdater.kt").substringAfter("SagerDatabase.instance.runInTransaction {")
            .substringBefore("val existCount")
        assertTrue(body.contains("val live = SagerDatabase.groupDao.getById(proxyGroup.id)"))
        assertTrue(body.contains("liveSubscription.lastUpdated = subscription.lastUpdated"))
        assertTrue(body.contains("isDefaultGroupName(live.name.orEmpty().trim())"))
    }

    @Test
    fun f15MoreMenuTimeoutFallsBackAndSecondClickOpensImmediately() {
        val text = source("ui/ConfigurationFragment.kt")
        assertTrue(text.contains("OPEN_WITH_TIMEOUT_FALLBACK"))
        assertTrue(text.contains("moreMenuOpenJob?.cancel()\n            moreMenuOpenJob = null\n            dispatchMoreMenu(anchor)"))
        assertTrue(text.contains("setOnSearchClickListener {\n                moreMenuOpenJob?.cancel()"))
        assertTrue(moreMenuActionAfterWait(true, true, false) == MoreMenuWaitAction.OPEN)
        assertTrue(moreMenuActionAfterWait(false, true, false) == MoreMenuWaitAction.OPEN_WITH_TIMEOUT_FALLBACK)
        assertTrue(moreMenuActionAfterWait(false, false, false) == MoreMenuWaitAction.CANCEL)
        assertTrue(moreMenuActionAfterWait(true, true, true) == MoreMenuWaitAction.CANCEL)
    }

    @Test
    fun f17ThreeStateOutcomeSkipsBackoff() {
        val updater = source("group/GroupUpdater.kt")
        assertTrue(updater.contains("enum class UpdateOutcome { SUCCESS, FAILED, SKIPPED }"))
        val bg = source("bg/SubscriptionUpdater.kt")
        assertTrue(bg.contains("UpdateOutcome.SKIPPED -> Logs.d"))
        assertTrue(bg.contains("applyAutoUpdateResult(profile.id, outcome)"))
    }

    @Test
    fun f18F19F21FixesStayInPlace() {
        assertTrue(source("database/DataStore.kt").contains("?.id ?: current.id"))
        val store = source("database/preference/RoomPreferenceDataStore.kt")
        assertTrue(store.contains("synchronized(writeLock)"))
        val settings = source("ui/SettingsPreferenceFragment.kt")
        assertTrue(settings.contains("remote_dns_https_required"))
        assertTrue(source("fmt/ConfigBuilder.kt").contains("upgradeLegacyPlainHttpDns"))
    }
}
