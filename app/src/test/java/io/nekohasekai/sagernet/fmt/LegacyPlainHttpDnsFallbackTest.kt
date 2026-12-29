// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet.fmt

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * 复审 P3-3：存量带端口明文 HTTP DNS 每次 buildConfig 都会回退默认 DoH，
 * 但同一槽位的同一存量地址在进程内只提示一次；回退结果本身每次都相同。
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
            assertEquals(
                "https://223.5.5.5/dns-query",
                legacyPlainHttpDnsFallback("http://127.0.0.1:8053/dns-query", DnsEntryPoint.DIRECT, notice),
            )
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
                legacyPlainHttpDnsFallback("http://[::1]:8053/dns-query", DnsEntryPoint.REMOTE, notice),
            )
        }
        assertEquals(1, shown.size)
        assertTrue(shown.single(), shown.single().contains("remote DNS"))
    }

    @Test
    fun aDifferentAddressOrADifferentSlotWarnsAgain() {
        val (notice, shown) = countingNotice()
        legacyPlainHttpDnsFallback("http://127.0.0.1:8053/dns-query", DnsEntryPoint.DIRECT, notice)
        legacyPlainHttpDnsFallback("http://127.0.0.1:8053/dns-query", DnsEntryPoint.REMOTE, notice)
        legacyPlainHttpDnsFallback("http://127.0.0.1:9053/dns-query", DnsEntryPoint.DIRECT, notice)
        // 复审 P3：去重只在「当前设置」的生命周期内有效。direct 改成 9053 后再改回 8053，
        // 是一次新的设置，必须重新提示（旧口径进程内永久静默，此处原为 3）。
        legacyPlainHttpDnsFallback("http://127.0.0.1:8053/dns-query", DnsEntryPoint.DIRECT, notice)
        assertEquals(4, shown.size)
    }

    private val synthetic = listOf("synthUser", "synthPass7Q", "synthQueryTok")

    @Test
    fun warningNeverShowsUserinfoPathOrQuery() {
        val (notice, shown) = countingNotice()
        legacyPlainHttpDnsFallback("http://127.0.0.1:8053/dns-query?key=synthQueryTok", DnsEntryPoint.DIRECT, notice)
        // 入口层已拒绝带凭据的地址；这里直接调用回退函数，确认它自身也不会回显 userinfo。
        legacyPlainHttpDnsFallback("http://synthUser:synthPass7Q@10.0.0.1:8053/x?t=synthQueryTok", DnsEntryPoint.REMOTE, notice)
        assertEquals(2, shown.size)
        shown.forEach { message ->
            synthetic.forEach { assertFalse("'$it' leaked: $message", message.contains(it)) }
            assertFalse(message, message.contains("dns-query?"))
        }
        assertTrue(shown[0], shown[0].contains("http://127.0.0.1:8053/…"))
        assertTrue(shown[1], shown[1].contains("http://***@10.0.0.1:8053/…"))
    }

    @Test
    fun observableDedupStateHoldsNoRawAddress() {
        val (notice, _) = countingNotice()
        legacyPlainHttpDnsFallback("http://127.0.0.1:8053/dns-query?key=synthQueryTok", DnsEntryPoint.DIRECT, notice)
        legacyPlainHttpDnsFallback("http://synthUser:synthPass7Q@10.0.0.1:8053/x", DnsEntryPoint.REMOTE, notice)
        legacyPlainHttpDnsFallback("http://[fd00::53]:8053/dns-query", DnsEntryPoint.SUBSCRIPTION_RESOLVER, notice)
        val keys = notice.retainedKeysSnapshot()
        assertEquals(3, keys.size)
        keys.forEach { key ->
            (synthetic + listOf("127.0.0.1", "10.0.0.1", "fd00", "8053", "dns-query", "http")).forEach {
                assertFalse("dedup key '$key' retains '$it'", key.contains(it))
            }
        }
    }

    @Test
    fun repeatedSettingChangesStayWithinTheBoundAndStillWarn() {
        val (notice, shown) = countingNotice()
        repeat(500) { i ->
            legacyPlainHttpDnsFallback("http://10.0.${i / 250}.${i % 250}:8053/dns-query", DnsEntryPoint.DIRECT, notice)
            legacyPlainHttpDnsFallback("http://10.1.${i / 250}.${i % 250}:8053/dns-query", DnsEntryPoint.REMOTE, notice)
            legacyPlainHttpDnsFallback("http://10.2.${i / 250}.${i % 250}:8053/dns-query", DnsEntryPoint.SUBSCRIPTION_RESOLVER, notice)
        }
        // 每次更换设置都提示了一次……
        assertEquals(1500, shown.size)
        // ……而保留量始终有上限：direct / remote 各只记当前设置 1 条，订阅 resolver 最多 8 条。
        val keys = notice.retainedKeysSnapshot()
        assertEquals(LegacyDnsFallbackNotice.MAX_RETAINED, keys.size)
        assertEquals(10, LegacyDnsFallbackNotice.MAX_RETAINED)
        // 换回最早的设置：该提示仍会再次出现，不会因去重永久消失。
        legacyPlainHttpDnsFallback("http://10.0.0.0:8053/dns-query", DnsEntryPoint.DIRECT, notice)
        assertEquals(1501, shown.size)
    }

    @Test
    fun severalSubscriptionResolversInOneConfigDoNotRewarnEveryBuild() {
        val (notice, shown) = countingNotice()
        repeat(10) {
            legacyPlainHttpDnsFallback("http://10.9.0.1:8053/dns-query", DnsEntryPoint.SUBSCRIPTION_RESOLVER, notice)
            legacyPlainHttpDnsFallback("http://10.9.0.2:8053/dns-query", DnsEntryPoint.SUBSCRIPTION_RESOLVER, notice)
            legacyPlainHttpDnsFallback("http://10.9.0.3:8053/dns-query", DnsEntryPoint.SUBSCRIPTION_RESOLVER, notice)
        }
        assertEquals(3, shown.size)
        assertTrue(shown.all { it.contains("subscription DNS resolver") })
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
        ).forEach { assertNull(it, legacyPlainHttpDnsFallback(it, DnsEntryPoint.DIRECT, notice)) }
        assertEquals(0, shown.size)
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
                    legacyPlainHttpDnsFallback("http://10.0.0.1:8053/dns-query", DnsEntryPoint.DIRECT, notice)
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
