// @author 雾晚
package io.nekohasekai.sagernet

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** preview.29 UI 精简：设置子页按 key 平铺、瘦管理器隐藏依赖内嵌核心的入口。 @author 雾晚 */
class UiCleanupContractTest {
    private fun source(path: String) = File("src/main/$path").readText()

    @Test fun everySettingsSectionKeyExistsInPreferenceXml() {
        val fragment = source("java/io/nekohasekai/sagernet/ui/SettingsSections.kt")
        val block = fragment.substringAfter("val sectionKeys").substringBefore("// Old restored navigation")
        val xmlKeys = Regex("app:key=\"([^\"]+)\"").findAll(source("res/xml/global_preferences.xml"))
            .map { it.groupValues[1] }.toSet()
        // Phase 2：section 名从源码推导（"x" to listOf/emptyList），不再硬编码，
        // 否则新增的 connection/core/security/testing/maintenance 会被当成 key。
        val sectionNames = Regex("\"([A-Za-z0-9_]+)\" to (?:listOf|emptyList)").findAll(block)
            .map { it.groupValues[1] }.toSet()
        assertEquals(
            setOf("connection", "core", "dns", "network", "security", "testing", "appearance", "maintenance"),
            sectionNames,
        )
        // categoryKey 是运行时折叠组的稳定 key，不是 XML 叶子 key（XML 容器 key 不参与归属）。
        val keys = Regex("\"([A-Za-z0-9_]+)\"").findAll(block).map { it.groupValues[1] }
            .filter { it !in sectionNames && !it.startsWith("category") }.toList()
        assertTrue(keys.isNotEmpty())
        keys.forEach { assertTrue("section key missing from XML: $it", it in xmlKeys) }
        // 旧实现按已不存在的分组 key 过滤，导致子页空白
        assertFalse(fragment.contains("setOf(\"categoryDNS\")"))
    }

    @Test fun coreOnlyEntriesAreHiddenInThinManager() {
        val nodes = source("java/io/nekohasekai/sagernet/ui/ConfigurationFragment.kt")
        // phase2 D1 已由 B5（N1）反转：停核测速改走 Root 短生命周期测试会话后，
        // 配置页工具栏与单节点弹出菜单的测速入口不再移除（瘦管理器也能测速），
        // 服务停下时节点列表另有提示；其余依赖内嵌核心的入口仍隐藏。
        assertTrue(nodes.contains("toolbar.menu.findItem(R.id.action_connection_url_test)?.setTitle(R.string.menu_url_test_all)"))
        assertTrue(nodes.contains("toolbar.menu.findItem(R.id.action_speed_test_group)?.setTitle(R.string.menu_speed_test_all)"))
        assertTrue(nodes.contains("R.id.action_test_profile_speed -> {"))
        assertTrue(nodes.contains("R.string.stopped_nodes_hint"))
        assertFalse(nodes.contains("toolbar.menu.removeItem(R.id.action_connection_url_test)"))
        assertFalse(nodes.contains("toolbar.menu.removeItem(R.id.action_speed_test_group)"))
        assertFalse(nodes.contains("popup.menu.removeItem(R.id.action_test_profile_speed)"))
        assertTrue(source("java/io/nekohasekai/sagernet/ui/NetworkFragment.kt")
            .contains("binding.stunCard.isVisible = CoreRuntime.available"))
        // phase2 D2: StunActivity closes immediately in thin builds; D5: legacy drawer deleted
        assertTrue(source("java/io/nekohasekai/sagernet/ui/StunActivity.kt").contains("if (!CoreRuntime.available) {"))
        assertFalse(File("src/main/res/menu/main_drawer_menu.xml").exists())
    }

    @Test fun subscriptionSelectionIsPermanentAndSingleGroupTabsAreHidden() {
        val groups = source("java/io/nekohasekai/sagernet/ui/GroupFragment.kt")
        // phase2 D10c: checkboxes are permanent, long-press multi-select removed, update clears selection
        assertTrue(groups.contains("val selectionMode = true"))
        assertFalse(groups.contains("setOnLongClickListener"))
        assertTrue(groups.contains("fun clearSelection()"))
        assertTrue(groups.contains("fragment.selectionMode && group.type == GroupType.SUBSCRIPTION"))

        val nodes = source("java/io/nekohasekai/sagernet/ui/ConfigurationFragment.kt")
        assertTrue(nodes.contains("val hideTab = realGroupCount < 2"))
        assertTrue(nodes.contains("tabLayout.isGone = hideTab"))
        assertTrue(nodes.contains("tabLayout.isGone = groupList.count { it.id != ALL_GROUPS_SENTINEL_ID } < 2"))
    }

    @Test fun networkDiagnosticsDoNotClaimDnsSafetyFromTraceReachability() {
        val network = source("java/io/nekohasekai/sagernet/ui/NetworkFragment.kt")
        assertTrue(network.contains("viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO)"))
        assertTrue(network.contains("it.startsWith(\"198.18.\") || it.startsWith(\"198.19.\")"))
        // Phase 3 §P3.3：诊断文案迁到资源，源码不再硬编码中文；安全提示仍在，两种语言都保留语义。
        assertTrue(network.contains("R.string.dns_trace_not_leak_proof"))
        assertFalse(network.contains("不代表无 DNS 泄漏"))
        assertFalse(network.contains("getString(R.string.dns_safe)"))
        val englishStrings = source("res/values/strings.xml")
        assertTrue(englishStrings.contains("does not prove there is no DNS leak"))
        val chineseStrings = source("res/values-zh-rCN/strings.xml")
        assertTrue(chineseStrings.contains("不代表无 DNS 泄漏"))
        assertTrue(chineseStrings.contains("不等同于完整 DNS 泄漏检测"))
        assertFalse(chineseStrings.contains("DNS 解析安全（无泄漏）"))
    }

    /**
     * Cancellation and fallback semantics are covered by behaviour tests in
     * SubscriptionRouteTest (policy level) and SubscriptionFetchPreflightTest
     * (peer level). The old source-string version of this check pinned an outer
     * `withTimeoutOrNull(60_000L)` wrapper that A3 removed on purpose, and its
     * `indexOf` comparisons silently passed when a marker was missing.
     */
    @Test fun cancelledSubscriptionRequestsAreNotRetriedOrSentDirectly() {
        val groupUpdater = source("java/io/nekohasekai/sagernet/group/GroupUpdater.kt")
        assertTrue(groupUpdater.contains("catch (cancelled: CancellationException)"))
        val batchUi = source("java/io/nekohasekai/sagernet/ui/GroupFragment.kt")
        assertTrue(batchUi.contains("catch (cancelled: CancellationException)"))
        val http = source("java/io/nekohasekai/sagernet/core/WanHttp.kt")
        assertTrue(http.contains("continuation.invokeOnCancellation { call.cancel() }"))
        // The outer wrapper that swallowed both attempts is gone; each attempt owns its budget.
        val updater = source("java/io/nekohasekai/sagernet/group/RawUpdater.kt")
        assertFalse(updater.contains("withTimeoutOrNull(60_000L)"))
        assertTrue(updater.contains("setCallTimeout(ATTEMPT_TIMEOUT_SECONDS"))
    }
}
