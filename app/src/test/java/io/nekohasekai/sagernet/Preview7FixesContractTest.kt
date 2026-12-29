// @author 雾晚
package io.nekohasekai.sagernet

import io.nekohasekai.sagernet.ui.MoreMenuTapAction
import io.nekohasekai.sagernet.ui.MoreMenuWaitAction
import io.nekohasekai.sagernet.ui.moreMenuActionAfterWait
import io.nekohasekai.sagernet.ui.moreMenuTapAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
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
        val nodes = (1..20).map { idx ->
            io.nekohasekai.sagernet.fmt.socks.SOCKSBean().apply {
                protocol = 5
                name = if (idx == 1) "Alpha" else "Beta$idx"
                serverAddress = "10.0.0.$idx"
                serverPort = 1000 + idx
                initializeDefaultValues()
            }
        }
        val snapshotBefore = nodes.map { Triple(it.displayName(), it.serverAddress, it.serverPort) }
        // INCLUDE 无匹配 -> NO_NODES (抛出而非返回空集)
        try {
            io.nekohasekai.sagernet.group.SubscriptionFilterPolicy.apply(nodes, SubscriptionFilterMode.INCLUDE, "NoSuchNode")
            fail("INCLUDE without match must throw NO_NODES")
        } catch (e: io.nekohasekai.sagernet.group.SubscriptionUpdateException) {
            assertEquals(io.nekohasekai.sagernet.group.SubscriptionFailureReason.NO_NODES, e.reason)
        }
        // EXCLUDE 滤光 -> NO_NODES
        try {
            io.nekohasekai.sagernet.group.SubscriptionFilterPolicy.apply(nodes, SubscriptionFilterMode.EXCLUDE, "Alpha|Beta")
            fail("EXCLUDE filtering all nodes must throw NO_NODES")
        } catch (e: io.nekohasekai.sagernet.group.SubscriptionUpdateException) {
            assertEquals(io.nekohasekai.sagernet.group.SubscriptionFailureReason.NO_NODES, e.reason)
        }
        // 非法正则 -> INVALID_FILTER
        try {
            io.nekohasekai.sagernet.group.SubscriptionFilterPolicy.apply(nodes, SubscriptionFilterMode.INCLUDE, "[unclosed")
            fail("invalid regex must throw INVALID_FILTER")
        } catch (e: io.nekohasekai.sagernet.group.SubscriptionUpdateException) {
            assertEquals(io.nekohasekai.sagernet.group.SubscriptionFailureReason.INVALID_FILTER, e.reason)
        }
        assertEquals(snapshotBefore, nodes.map { Triple(it.displayName(), it.serverAddress, it.serverPort) })
        // 过滤器实际生效时才关闭熔断（保留 1/20 不触发熔断）；未生效时同样缩减触发熔断
        val filtered = io.nekohasekai.sagernet.group.SubscriptionFilterPolicy.apply(nodes, SubscriptionFilterMode.INCLUDE, "Alpha")
        assertTrue(filtered.filterApplied)
        assertEquals(1, filtered.nodes.size)
        assertEquals(19, filtered.filteredOut)
        assertFalse(io.nekohasekai.sagernet.group.SubscriptionFilterPolicy.isShrunkTooMuch(filtered.filterApplied, nodes.size, filtered.nodes.size))
        assertTrue(io.nekohasekai.sagernet.group.SubscriptionFilterPolicy.isShrunkTooMuch(false, 20, 5))
        assertFalse(io.nekohasekai.sagernet.group.SubscriptionFilterPolicy.isShrunkTooMuch(false, 20, 15))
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
        // Behavioral check through the real transaction body (pure Store fake):
        // live group re-read, user-renamed group name preserved, baseline userinfo protected.
        var group = io.nekohasekai.sagernet.database.ProxyGroup(
            id = 7L, name = "User Custom Name",
            subscription = io.nekohasekai.sagernet.database.SubscriptionBean().apply {
                link = "https://sub.example/list"
                subscriptionUserinfo = "upload=10"
                lastUpdated = 2000
            }
        )
        val initial = io.nekohasekai.sagernet.database.ProxyEntity(
            id = 11L, groupId = 7L, type = io.nekohasekai.sagernet.database.ProxyEntity.TYPE_SOCKS, userOrder = 1L
        ).apply { putBean(io.nekohasekai.sagernet.fmt.socks.SOCKSBean().apply { protocol = 5; name = "A"; serverAddress = "10.0.0.1"; serverPort = 1001; initializeDefaultValues() }) }
        val rows = mutableListOf(initial)
        val store = object : io.nekohasekai.sagernet.group.SubscriptionReconcile.Store {
            override fun groupById(id: Long) = if (group.id == id) io.nekohasekai.sagernet.database.ProxyGroup(
                id = group.id, name = group.name,
                subscription = io.nekohasekai.sagernet.database.SubscriptionBean().apply {
                    link = group.subscription!!.link
                    subscriptionUserinfo = group.subscription!!.subscriptionUserinfo
                    lastUpdated = group.subscription!!.lastUpdated
                }
            ) else null
            override fun proxiesByGroup(groupId: Long) = rows.filter { it.groupId == groupId }.map { it.copy() }
            override fun addProxy(entity: io.nekohasekai.sagernet.database.ProxyEntity) { rows.add(entity) }
            override fun updateProxies(entities: List<io.nekohasekai.sagernet.database.ProxyEntity>) {
                entities.forEach { e -> val i = rows.indexOfFirst { it.id == e.id }; if (i >= 0) rows[i] = e.copy() }
            }
            override fun deleteProxies(entities: List<io.nekohasekai.sagernet.database.ProxyEntity>) {
                val ids = entities.map { it.id }.toSet(); rows.removeAll { it.id in ids }
            }
            override fun updateGroup(g: io.nekohasekai.sagernet.database.ProxyGroup) { group = g }
            override fun removeDeletedMembers(ids: Set<Long>) {}
            override fun currentProfile() = 0L
            override fun setCurrentProfile(id: Long) {}
        }
        val baseline = io.nekohasekai.sagernet.group.SubscriptionReconcile.BaselineUserinfo.of(group.subscription!!)
        // concurrent userinfo write after baseline snapshot
        group.subscription!!.subscriptionUserinfo = "upload=99"
        group.subscription!!.lastUpdated = 3000
        val bean = io.nekohasekai.sagernet.fmt.socks.SOCKSBean().apply { protocol = 5; name = "A"; serverAddress = "10.0.0.2"; serverPort = 1001; initializeDefaultValues() }
        val res = io.nekohasekai.sagernet.group.SubscriptionReconcile.commit(
            store,
            io.nekohasekai.sagernet.group.SubscriptionReconcile.Params(
                groupId = 7L, expectedLink = "https://sub.example/list",
                snapshotExists = listOf(initial), fetchedSubscription = io.nekohasekai.sagernet.database.SubscriptionBean().apply {
                    subscriptionUserinfo = "upload=55"; lastUpdated = 2500
                },
                responseUserinfoHeader = "upload=55", baseline = baseline, fetched = listOf(bean),
                filterApplied = false, groupNameCandidate = "AutoExtractedName",
                checkPending = {}, cleanName = { io.nekohasekai.sagernet.group.SubscriptionCleanup.cleanName(it) },
                dedupHash = { moe.matsuri.nb4a.Protocols.Deduplication(it, it.javaClass.name).hash() },
                isDefaultGroupName = { it.isNullOrBlank() || it == "My group" },
            )
        )
        assertEquals("User Custom Name", group.name)
        assertEquals("upload=99", group.subscription!!.subscriptionUserinfo)
        assertEquals(3000, group.subscription!!.lastUpdated)
        assertEquals(1, res.remainingCount)
    }

    @Test
    fun f15MoreMenuTimeoutFallsBackAndSecondClickOpensImmediately() {
        val text = source("ui/ConfigurationFragment.kt")
        assertTrue(text.contains("OPEN_WITH_TIMEOUT_FALLBACK"))
        // Second tap while waiting: cancel the wait and let AppCompat's synchronous submenu open run.
        assertTrue(text.contains("MoreMenuTapAction.OPEN_NOW -> {\n                // A second tap while waiting is an explicit request, not a tap to swallow:\n                // cancel the pending settle wait; AppCompat opens the submenu right after this returns.\n                moreMenuOpenJob?.cancel()\n                moreMenuOpenJob = null"))
        assertTrue(moreMenuTapAction(waitPending = true, windowSettled = false) == MoreMenuTapAction.OPEN_NOW)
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
        assertTrue(source("fmt/ConfigBuilder.kt").contains("buildDnsServerOptions("))
        assertTrue(source("fmt/DnsServerOptionsBuilder.kt").contains("upgradeLegacyPlainHttpDns"))
    }
}
