// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * R4: ConfigBuilder must not launch Toasts through the deprecated GlobalScope
 * wrapper. Config building runs on IO coroutines, so the three warnings are
 * posted on the application-lifetime scope with Dispatchers.Main.immediate.
 */
class ConfigBuilderToastScopeContractTest {

    private fun source(path: String) =
        File("src/main/java/io/nekohasekai/sagernet/$path").readText().replace("\r\n", "\n")

    @Test
    fun configBuilderNoLongerUsesTheGlobalToastWrapper() {
        val builder = source("fmt/ConfigBuilder.kt")
        assertFalse(builder.contains("runOnMainDispatcher"))
        assertFalse(builder.contains("GlobalScope"))
    }

    @Test
    fun configBuilderPostsAllWarningsOnTheApplicationScope() {
        val builder = source("fmt/ConfigBuilder.kt")
        assertTrue(builder.contains("applicationScope.launch(Dispatchers.Main.immediate)"))
        // Count call sites only; the `private fun showToastOnMain(` declaration
        // line does not start with the call.
        val calls = builder.lines().count { it.trimStart().startsWith("showToastOnMain(") }
        // P2-3 新增规则集条目跳过提示一处；v3.0.22 复审 P2-1 新增的 direct/remote 明文 HTTP DNS
        // 回退提示两处，经复审 P3-3 合并为去重提示钩子里的一处（6 → 5）。
        assertEquals(5, calls)
    }

    @Test
    fun legacyPlainHttpDnsFallbackWarnsThroughTheDedupHook() {
        // 复审 P3-3：三个槽位的明文 HTTP 回退都必须经去重钩子，不得再直接 showToastOnMain。
        // 归一化逻辑已移到 DnsServerOptionsBuilder.kt（可 JVM 单测）；ConfigBuilder 只负责把进程级去重钩子传进去。
        // PR #254 复审：每次构建都要向钩子报告本槽位的观察结果（含空集合），提醒状态才能随设置结束、重新开始。
        val builder = source("fmt/ConfigBuilder.kt")
        val dns = source("fmt/DnsServerOptionsBuilder.kt")
        assertTrue(builder.contains("private val legacyDnsFallbackNotice = LegacyDnsFallbackNotice"))
        assertTrue(builder.contains("prepareDirectDnsAddress(address, legacyDnsFallbackNotice)"))
        assertTrue(builder.contains("prepareRemoteDnsAddress(address, legacyDnsFallbackNotice)"))
        assertTrue(dns.contains("notice.observe(DnsEntryPoint.DIRECT, listOfNotNull(address.takeIf { fallback != null }))"))
        assertTrue(dns.contains("notice.observe(DnsEntryPoint.REMOTE, listOfNotNull(address.takeIf { fallback != null }))"))
        assertTrue(dns.contains("notice.observe(entry, resolvers.filterIndexed { index, _ -> fallbacks[index] != null })"))
        assertFalse(builder.contains("is a plain-HTTP DNS address"))
        assertFalse(dns.contains("is a plain-HTTP DNS address"))
    }

    @Test
    fun subscriptionResolversAreObservedOncePerNonTestBuildAsOneSet() {
        // PR #254 复审：订阅 resolver 按「本次构建的整体集合」一次性准备（空集合也调用），
        // 不得回到逐条调用（≥9 条时逐条去重会反复提醒），也不得只在非空时调用（旧 → 正常 → 旧会漏提醒）。
        val builder = source("fmt/ConfigBuilder.kt")
        assertTrue(
            builder.contains(
                "            val subscriptionAddresses = prepareSubscriptionResolverAddresses(\n" +
                    "                activeSubscriptionResolvers.map { it.second }, legacyDnsFallbackNotice,\n" +
                    "            )"
            )
        )
        assertEquals(1, Regex("prepareSubscriptionResolverAddresses\\(").findAll(builder).count())
        assertFalse(builder.contains("DnsEntryPoint.SUBSCRIPTION_RESOLVER"))
        assertFalse(builder.contains("activeSubscriptionResolvers.isNotEmpty()"))
    }

    @Test
    fun buildDnsServerKeepsTheHttpsSchemeGuard() {
        // 复审 P3-4：buildDnsServer 对漏网 http:// 的口径是静默升 https（fail-closed），不得删去。
        val builder = source("fmt/ConfigBuilder.kt")
        val dns = source("fmt/DnsServerOptionsBuilder.kt")
        assertTrue(builder.contains("= buildDnsServerOptions(address, tag, detour, domainResolver, domainStrategy)"))
        assertTrue(dns.contains("val legacyUpgraded = upgradeLegacyPlainHttpDns(address.trim())"))
        assertTrue(dns.contains("\"https://\" + legacyUpgraded.substring(7)"))
    }

    @Test
    fun allThreeDnsEntryPointsGoThroughTheCredentialCheckingPreparation() {
        // 复审 P2：dns-direct、dns-remote、订阅 resolver 三个真实入口都必须先经 prepare*（含凭据拒绝），
        // 再交给同样带兜底检查的 buildDnsServerOptions。
        val builder = source("fmt/ConfigBuilder.kt")
        assertTrue(builder.contains("val normalizedDirect = normalizeDnsAddress(directAddress)"))
        assertTrue(builder.contains("val normalizedRemote = normalizeRemoteDnsAddress(remoteAddress)"))
        assertTrue(builder.contains("val subscriptionAddresses = prepareSubscriptionResolverAddresses("))
        val dns = source("fmt/DnsServerOptionsBuilder.kt")
        assertTrue(dns.contains("    requireNoDnsCredentials(address, DnsEntryPoint.DIRECT)\n    val fallback = legacyPlainHttpDnsFallback(address, DnsEntryPoint.DIRECT)"))
        assertTrue(dns.contains("    requireNoDnsCredentials(address, DnsEntryPoint.REMOTE)\n    val fallback = legacyPlainHttpDnsFallback(address, DnsEntryPoint.REMOTE)"))
        assertTrue(dns.contains("    resolvers.forEach { requireNoDnsCredentials(it, entry) }\n    val fallbacks"))
        assertTrue(dns.contains("    requireNoDnsCredentials(address, tag)\n    val legacyUpgraded"))
    }

    @Test
    fun globalScopeBaselineIsEmpty() {
        val baseline = File("../tools/global_scope_baseline.json").readText().trim()
        assertEquals("{}", baseline)
    }
}
