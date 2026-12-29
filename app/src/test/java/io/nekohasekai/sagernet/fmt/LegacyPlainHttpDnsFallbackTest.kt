// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet.fmt

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * 复审 P3-3：存量带端口明文 HTTP DNS 每次 buildConfig 都会回退默认 DoH，
 * 同一槽位在配置不变的连续构建中只提示一次；回退结果本身每次都相同。
 * 提醒的完整生命周期（旧 → 正常 → 旧、大量订阅 resolver、并发）见 [LegacyDnsWarningLifecycleTest]。
 */
class LegacyPlainHttpDnsFallbackTest {
    private fun countingNotice(): Pair<LegacyDnsFallbackNotice, MutableList<String>> {
        val shown = java.util.Collections.synchronizedList(mutableListOf<String>())
        return LegacyDnsFallbackNotice { shown += it } to shown
    }

    @Test
    fun repeatedBuildsWithTheSameLegacyDirectAddressWarnOnceButAlwaysFallBack() {
        val (notice, shown) = countingNotice()
        repeat(5) {
            assertEquals("https://223.5.5.5/dns-query", prepareDirectDnsAddress("http://127.0.0.1:8053/dns-query", notice))
        }
        assertEquals(1, shown.size)
        // 复审 P3：提示只给脱敏地址（scheme + host:port，路径折叠为 /…），不再回显完整原文。
        assertTrue(shown.single(), shown.single().contains("http://127.0.0.1:8053/…"))
        assertFalse(shown.single(), shown.single().contains("/dns-query\""))
        assertTrue(shown.single(), shown.single().contains("https://223.5.5.5/dns-query"))
    }

    @Test
    fun remoteSlotFallsBackToRemoteDohAndWarnsOnce() {
        val (notice, shown) = countingNotice()
        repeat(3) {
            assertEquals(
                "https://8.8.8.8/dns-query",
                prepareRemoteDnsAddress("http://[::1]:8053/dns-query", notice) { fail(it) },
            )
        }
        assertEquals(1, shown.size)
        assertTrue(shown.single(), shown.single().contains("remote DNS"))
    }

    @Test
    fun subscriptionResolverFallsBackPerEntry() {
        val (notice, shown) = countingNotice()
        assertEquals(
            listOf("https://223.5.5.5/dns-query", "https://dns.example/dns-query", "local", "https://223.5.5.5/dns-query"),
            prepareSubscriptionResolverAddresses(
                listOf("http://10.9.0.1:8053/dns-query", "https://dns.example/dns-query", "hosts", "http://[fd00::53]:8053/q"),
                notice,
            ),
        )
        assertEquals(1, shown.size)
        assertTrue(shown.single(), shown.single().contains("2 subscription DNS resolvers"))
        assertFalse(shown.single(), shown.single().contains("more"))
    }

    @Test
    fun aDifferentAddressOrADifferentSlotWarnsAgain() {
        val (notice, shown) = countingNotice()
        prepareDirectDnsAddress("http://127.0.0.1:8053/dns-query", notice)
        prepareRemoteDnsAddress("http://127.0.0.1:8053/dns-query", notice) { fail(it) }
        prepareDirectDnsAddress("http://127.0.0.1:9053/dns-query", notice)
        // 复审 P3：去重只在「当前设置」的生命周期内有效。direct 改成 9053 后再改回 8053，
        // 是一次新的设置，必须重新提示。
        prepareDirectDnsAddress("http://127.0.0.1:8053/dns-query", notice)
        assertEquals(4, shown.size)
    }

    private val synthetic = listOf("synthUser", "synthPass7Q", "synthQueryTok")

    @Test
    fun warningNeverShowsUserinfoPathOrQuery() {
        // 入口层已拒绝带凭据的地址，这里直接检查提醒文本生成本身也不会回显 userinfo、路径或查询。
        val messages = listOf(
            legacyPlainHttpDnsWarning(DnsEntryPoint.DIRECT, listOf("http://127.0.0.1:8053/dns-query?key=synthQueryTok")),
            legacyPlainHttpDnsWarning(DnsEntryPoint.REMOTE, listOf("http://synthUser:synthPass7Q@10.0.0.1:8053/x?t=synthQueryTok")),
            legacyPlainHttpDnsWarning(
                DnsEntryPoint.SUBSCRIPTION_RESOLVER,
                (1..5).map { "http://synthUser:synthPass7Q@10.0.0.$it:8053/x?t=synthQueryTok" },
            ),
        )
        messages.forEach { message ->
            synthetic.forEach { assertFalse("'$it' leaked: $message", message.contains(it)) }
            assertFalse(message, message.contains("dns-query?"))
        }
        assertTrue(messages[0], messages[0].contains("http://127.0.0.1:8053/…"))
        assertTrue(messages[1], messages[1].contains("http://***@10.0.0.1:8053/…"))
        assertTrue(messages[2], messages[2].contains("5 subscription DNS resolvers") && messages[2].contains("and 2 more"))
    }

    @Test
    fun observableDedupStateHoldsNoRawAddress() {
        val (notice, _) = countingNotice()
        prepareDirectDnsAddress("http://127.0.0.1:8053/dns-query?key=synthQueryTok", notice)
        prepareRemoteDnsAddress("http://10.0.0.1:8053/x?t=synthQueryTok", notice) { fail(it) }
        prepareSubscriptionResolverAddresses(listOf("http://[fd00::53]:8053/dns-query"), notice)
        val keys = notice.retainedKeysSnapshot()
        assertEquals(3, keys.size)
        keys.forEach { key ->
            assertTrue(key, Regex("^(DIRECT|REMOTE|SUBSCRIPTION_RESOLVER):[0-9a-f]{24}$").matches(key))
        }
    }

    @Test
    fun repeatedSettingChangesStayWithinTheBoundAndStillWarn() {
        val (notice, shown) = countingNotice()
        repeat(500) { i ->
            prepareDirectDnsAddress("http://10.0.${i / 250}.${i % 250}:8053/dns-query", notice)
            prepareRemoteDnsAddress("http://10.1.${i / 250}.${i % 250}:8053/dns-query", notice) { fail(it) }
            prepareSubscriptionResolverAddresses(listOf("http://10.2.${i / 250}.${i % 250}:8053/dns-query"), notice)
        }
        // 每次更换设置都提示了一次……
        assertEquals(1500, shown.size)
        // ……而保留量始终有上限：每个槽位只记当前集合的 1 个指纹。
        assertEquals(LegacyDnsFallbackNotice.MAX_RETAINED, notice.retainedKeysSnapshot().size)
        assertEquals(3, LegacyDnsFallbackNotice.MAX_RETAINED)
        // 换回最早的设置：该提示仍会再次出现，不会因去重永久消失。
        prepareDirectDnsAddress("http://10.0.0.0:8053/dns-query", notice)
        assertEquals(1501, shown.size)
    }

    @Test
    fun severalSubscriptionResolversInOneConfigDoNotRewarnEveryBuild() {
        val (notice, shown) = countingNotice()
        repeat(10) {
            prepareSubscriptionResolverAddresses(
                listOf("http://10.9.0.1:8053/dns-query", "http://10.9.0.2:8053/dns-query", "http://10.9.0.3:8053/dns-query"),
                notice,
            )
        }
        assertEquals(1, shown.size)
        assertTrue(shown.single(), shown.single().contains("3 subscription DNS resolvers"))
    }

    @Test
    fun nonLegacyAddressesAreNotReplacedAndDoNotWarn() {
        val (notice, shown) = countingNotice()
        listOf(
            "https://dns.example/dns-query",
            "http://dns.example/dns-query",
            "http://user:pass@dns.example/dns-query",
            "tls://1.1.1.1",
            "udp://1.1.1.1:53",
            "hosts",
        ).forEach { assertNull(it, legacyPlainHttpDnsFallback(it, DnsEntryPoint.DIRECT)) }
        listOf("https://dns.example/dns-query", "http://dns.example/dns-query", "tls://1.1.1.1", "hosts").forEach {
            prepareDirectDnsAddress(it, notice)
        }
        assertEquals(0, shown.size)
        assertTrue(notice.retainedKeysSnapshot().isEmpty())
    }

    @Test
    fun concurrentBuildsStillWarnOnlyOnce() {
        val count = AtomicInteger()
        val notice = LegacyDnsFallbackNotice { count.incrementAndGet() }
        val pool = Executors.newFixedThreadPool(8)
        val start = CountDownLatch(1)
        try {
            repeat(64) {
                pool.execute {
                    start.await()
                    prepareDirectDnsAddress("http://10.0.0.1:8053/dns-query", notice)
                }
            }
            start.countDown()
        } finally {
            pool.shutdown()
            assertTrue(pool.awaitTermination(10, TimeUnit.SECONDS))
        }
        assertEquals(1, count.get())
    }
}
