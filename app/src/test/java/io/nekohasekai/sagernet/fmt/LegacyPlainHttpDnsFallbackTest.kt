// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet.fmt

import org.junit.Assert.assertEquals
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
        assertTrue(shown.single(), shown.single().contains("http://127.0.0.1:8053/dns-query"))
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
        legacyPlainHttpDnsFallback("http://127.0.0.1:8053/dns-query", DnsEntryPoint.DIRECT, notice)
        assertEquals(3, shown.size)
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
