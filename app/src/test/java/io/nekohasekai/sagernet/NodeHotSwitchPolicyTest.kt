// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet

import io.nekohasekai.sagernet.bg.RootModuleClient
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** Node hot-switch policy: runtime selector move first, full apply only as fallback. @author 雾晚 */
class NodeHotSwitchPolicyTest {

    @Test fun moduleConfigAlwaysBuildsTopLevelSelector() {
        val source = File("src/main/java/io/nekohasekai/sagernet/fmt/ConfigBuilder.kt").readText()
        assertTrue(source.contains("val buildSelector = !forTest && !forExport"))
        assertFalse(source.contains("group?.isSelector == true && !forExport"))
    }
    

    @Test fun moduleConfigAlwaysExposesClashApiOnLoopback() {
        val source = File("src/main/java/io/nekohasekai/sagernet/fmt/ConfigBuilder.kt").readText()
        assertTrue(source.contains("if (!forExport || DataStore.enableClashAPI || DataStore.allowAccess)"))
        // P1-10(b): the controller port is persisted per install, not hardcoded.
        assertTrue(source.contains("external_controller = \"127.0.0.1:\${ClashControllerPort.current()}\""))
        // The secret must be stable or every snapshot would differ and defeat
        // identicalSnapshotContent.
        assertTrue(source.contains("secret = DataStore.clashApiSecret"))
    }

    @Test fun snapshotPublishesProfileTagsForHotSwitch() {
        val source = File("src/main/java/io/nekohasekai/sagernet/bg/RootModuleClient.kt").readText()
        // Staged via the Files channel (not the strict snapshot schema) so older
        // modules still accept the snapshot.
        
        assertTrue(source.contains("addBytes(\"files/profile_tags.json\""))
        assertTrue(source.contains("instance.config.profileTagMap"))
    }

    @Test fun selectNodeCommandIsWhitelistedAndFast() {
        val source = File("src/main/java/io/nekohasekai/sagernet/bg/RootModuleClient.kt").readText()
        assertTrue(source.contains("suspend fun selectNode(profileId: Long): Status"))
        assertTrue(source.contains("call(\"node select \$profileId\")"))
        assertTrue(source.contains("command.startsWith(\"node select \")"))
    }

    @Test fun nodeSelectRejectsInjectionBeforeSpawning() = runBlocking {
        // require() throws before any su process is spawned.
        try { RootModuleClient.call("node select"); fail() } catch (_: IllegalArgumentException) {}
        try { RootModuleClient.call("node select abc"); fail() } catch (_: IllegalArgumentException) {}
        try { RootModuleClient.call("node select 1;id"); fail() } catch (_: IllegalArgumentException) {}
        try { RootModuleClient.call("node select 0"); fail() } catch (_: IllegalArgumentException) {}
        try { RootModuleClient.call("node select -5"); fail() } catch (_: IllegalArgumentException) {}
    }

    @Test fun profileSelectionTriesHotSwitchBeforeFullReload() {
        val source = File("src/main/java/io/nekohasekai/sagernet/SagerNet.kt").readText()
        val client = File("src/main/java/io/nekohasekai/sagernet/bg/RootModuleClient.kt").readText()
        assertTrue(source.contains("RootModuleClient.selectNodeOrRebuild(id)"))
        val switch = client.substringAfter("private suspend fun selectNodeOrRebuildLocked(")
            .substringBefore("internal suspend fun finishInstallerSelection(")
        val hot = switch.indexOf("call(\"node select \$profileId\")")
        val rebuild = switch.indexOf("targetProfileId = target")
        assertTrue("hot switch must precede the target-specific rebuild", hot >= 0 && rebuild > hot)
        assertTrue(switch.contains("it.connected && it.profileId == profileId"))
    }

    @Test fun profileSelectionFailureKeepsOldSelection() {
        val source = File("src/main/java/io/nekohasekai/sagernet/SagerNet.kt").readText()
        val connectedSelection = source.substringAfter("// 运行时：通过控制器串行确认")
            .substringBefore("}, onError = ::reportModuleError")
        val success = connectedSelection.substringBefore("} else {")
        val failure = connectedSelection.substringAfter("} else {", "")
        assertTrue(success.contains("s.connected && s.profileId == id"))
        assertTrue(success.indexOf("DataStore.selectedProxy = id") > success.indexOf("if (ok)"))
        assertTrue(failure.contains("throw java.io.IOException"))
        assertFalse(failure.contains("DataStore.selectedProxy ="))
    }

    @Test fun profileSelectionValidatesTargetId() {
        // @author 雾晚：验证目标 id 的行为测试
        val client = File("src/main/java/io/nekohasekai/sagernet/bg/RootModuleClient.kt").readText()
        // selectNode 要求 profileId > 0，防止非法 id
        assertTrue(client.contains("require(profileId > 0)"))
    }

    @Test fun wanboxctlExposesNodeSelectCommand() {
        val source = File("../rootmodule/cmd/wanboxctl/main.go").readText()
        assertTrue(source.contains("args[0] == \"node\" && args[1] == \"select\""))
        assertTrue(source.contains("r.SelectNode(ctx, id)"))
    }

    @Test fun goSelectNodeHasExplicitFailureContract() {
        val source = File("../rootmodule/node_select.go").readText()
        for (code in listOf("module_not_running", "node_tag_not_found", "clash_api_disabled",
            "node_select_failed", "node_select_unsupported", "node_select_not_confirmed")) {
            assertTrue("missing $code", source.contains("\"$code\""))
        }
        // Switch must be confirmed by reading the selector back.
        assertTrue(source.contains("confirmed.Now == pt.Tag"))
        assertTrue(source.contains("confirmedOK"))
        // Only selector outbounds accept a runtime switch; urltest/loadbalance fall back.
        assertTrue(source.contains("strings.EqualFold(current.Type, \"selector\")"))
        // The actually running node is published for UI; the persisted selection
        // stays the source of truth.
        assertTrue(source.contains("s.ProfileID = profileID"))
    }

    @Test fun hotSwitchErrorsMapToDedicatedMessage() {
        val source = File("src/main/java/io/nekohasekai/sagernet/bg/RootModuleErrors.kt").readText()
        // C3：node_select_not_confirmed 从通用「热切换失败」拆出，走专属文案——
        // 它表示模块未确认、节点根本没切，而非已回退到完整应用。
        assertTrue(source.contains("\"node_tag_not_found\", \"node_select_failed\","))
        assertTrue(source.contains("R.string.root_module_node_switch_failed"))
        val en = File("src/main/res/values/root_module.xml").readText()
        val zh = File("src/main/res/values-zh-rCN/root_module.xml").readText()
        assertTrue(en.contains("name=\"root_module_node_switch_failed\""))
        assertTrue(zh.contains("name=\"root_module_node_switch_failed\""))
    }

    @Test fun resolveScopedToDirectBoundIpRules() {
        val source = File("src/main/java/io/nekohasekai/sagernet/fmt/ConfigBuilder.kt").readText()
        // The blanket resolve must not run for proxy-bound IP rules (poisoned
        // direct-DNS answers would be acted on).
        assertTrue(source.contains("if (rule.outbound == -1L || rule.outbound == -2L)"))
    }

    @Test fun perAppRulesCoverSecondaryUsers() {
        val cache = File("src/main/java/io/nekohasekai/sagernet/utils/PackageCache.kt").readText()
        assertTrue(cache.contains("fun uidsForPackage(packageName: String)"))
        assertTrue(cache.contains("pm list users"))
        val builder = File("src/main/java/io/nekohasekai/sagernet/fmt/ConfigBuilder.kt").readText()
        // B6（N5）：分应用名单按 <userId>:<package> 解析，ConfigBuilder 里原来两处
        // 内联的 `.flatMap { PackageCache.uidsForPackage(it) }`（eBPF 入站与 Root TUN
        // 的选中应用 UID 计算）已由 PerUserApps.resolveUids 取代，按用户查
        // package service 后合并；路由规则生成仍用聚合的 uidsForPackage(pkg)。
        assertTrue(builder.contains("PerUserApps.resolveUids(PerUserApps.currentRefs())"))
        assertTrue(builder.contains("PackageCache.uidsForPackage(pkg)"))
        val perUser = File("src/main/java/io/nekohasekai/sagernet/bg/PerUserApps.kt").readText()
        assertTrue(perUser.contains("PackageCache.uidsForUserPackage(ref.userId, ref.packageName)"))
        val client = File("src/main/java/io/nekohasekai/sagernet/bg/RootModuleClient.kt").readText()
        assertTrue(client.contains("PackageCache.refreshMultiUserUids()"))
    }

    @Test fun revisionConflictSurfacedToUser() {
        val source = File("src/main/java/io/nekohasekai/sagernet/bg/RootModuleErrors.kt").readText()
        assertTrue(source.contains("\"revision_conflict\" -> R.string.root_module_revision_conflict"))
        val en = File("src/main/res/values/root_module.xml").readText()
        val zh = File("src/main/res/values-zh-rCN/root_module.xml").readText()
        assertTrue(en.contains("name=\"root_module_revision_conflict\""))
        assertTrue(zh.contains("name=\"root_module_revision_conflict\""))
    }
}
