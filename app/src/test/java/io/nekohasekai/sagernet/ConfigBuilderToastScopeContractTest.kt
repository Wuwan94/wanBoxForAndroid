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
        // 复审 P3-3：两个槽位的明文 HTTP 回退都必须经去重钩子，不得再直接 showToastOnMain。
        // 归一化逻辑已移到 DnsServerOptionsBuilder.kt（可 JVM 单测）；ConfigBuilder 只负责把进程级去重钩子传进去。
        val builder = source("fmt/ConfigBuilder.kt")
        val dns = source("fmt/DnsServerOptionsBuilder.kt")
        assertTrue(builder.contains("private val legacyDnsFallbackNotice = LegacyDnsFallbackNotice"))
        assertTrue(builder.contains("prepareDirectDnsAddress(address, legacyDnsFallbackNotice)"))
        assertTrue(builder.contains("prepareRemoteDnsAddress(address, legacyDnsFallbackNotice)"))
        assertTrue(dns.contains("legacyPlainHttpDnsFallback(address, LegacyDnsSlot.DIRECT, notice)"))
        assertTrue(dns.contains("legacyPlainHttpDnsFallback(address, LegacyDnsSlot.REMOTE, notice)"))
        assertFalse(builder.contains("is a plain-HTTP DNS address"))
        assertFalse(dns.contains("is a plain-HTTP DNS address"))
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
    fun globalScopeBaselineIsEmpty() {
        val baseline = File("../tools/global_scope_baseline.json").readText().trim()
        assertEquals("{}", baseline)
    }
}
