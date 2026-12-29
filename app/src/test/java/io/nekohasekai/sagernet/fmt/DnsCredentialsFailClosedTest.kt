// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet.fmt

import moe.matsuri.nb4a.SingBoxOptions.DNSServerOptions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * v3.0.23-preview.2 复审 P2：带 userinfo 的 DNS 地址（典型：旧 http://user:pass@host/dns-query）
 * 升级后生成的 DoH server 只有 server/port/path，认证被静默丢弃。
 *
 * 已核实：sing-box v1.15.0-beta.6 的 https DNS 传输（dns/transport/https.go）用
 * http.RoundTripper 直接发请求，URL userinfo 不会变成 Authorization；旧 sing-dns 也是 RoundTrip，
 * 同样从未发送过。内核虽有 `headers` 字段，但 DoH（RFC 8484）没有 userinfo 认证语义，
 * 不能凭猜测把凭据改写成 Basic 头发给服务器。故口径为：明确拒绝、失败关闭。
 *
 * 本测试按 buildConfig 的真实组合（prepare* → buildDnsServerOptions）覆盖三个入口：
 * dns-direct、dns-remote（detour = 节点）与订阅 resolver（dns-sub-<gid>）。凭据均为合成值。
 */
class DnsCredentialsFailClosedTest {
    private val user = "synthUser"
    private val pass = "synthPass7Q"
    private val queryValue = "synthQueryTok"
    private val secrets = listOf(user, pass, queryValue, "us%40er", "p%3Ass", "us@er", "p:ss")

    private val shown = mutableListOf<String>()
    private val notice = LegacyDnsFallbackNotice { shown += it }
    private val warned = mutableListOf<String>()

    private fun direct(address: String): DNSServerOptions = buildDnsServerOptions(
        address = prepareDirectDnsAddress(address, notice),
        tag = "dns-direct", detour = "direct", domainResolver = "dns-local", domainStrategy = "prefer_ipv4",
    )

    private fun remote(address: String): DNSServerOptions = buildDnsServerOptions(
        address = prepareRemoteDnsAddress(address, notice) { warned += it },
        tag = "dns-remote", detour = "proxy-main", domainResolver = "dns-direct", domainStrategy = "prefer_ipv4",
    )

    private fun subscription(address: String): DNSServerOptions = buildDnsServerOptions(
        address = prepareDirectDnsAddress(address, notice, DnsEntryPoint.SUBSCRIPTION_RESOLVER),
        tag = "dns-sub-7", detour = "direct", domainResolver = "dns-direct", domainStrategy = "prefer_ipv4",
    )

    private val entries: List<Pair<String, (String) -> DNSServerOptions>> = listOf(
        "direct DNS" to ::direct,
        "remote DNS" to ::remote,
        "subscription DNS resolver" to ::subscription,
    )

    private val credentialed = listOf(
        "http://$user:$pass@dns.example/dns-query",
        "http://$user:$pass@dns.example:8053/dns-query",
        "https://$user:$pass@dns.example/dns-query?token=$queryValue",
        "https://$user:$pass@dns.example:8443/custom/path",
        "http://$user:$pass@[2001:db8::53]/dns-query",
        "http://$user:$pass@[2001:db8::53]:8053/dns-query",
        "http://us%40er:p%3Ass@dns.example/dns-query",
        "http://us@er:p:ss@dns.example/dns-query",
        "http://$user@dns.example/dns-query",
        "  HTTP://$user:$pass@dns.example/dns-query  ",
        "h3://$user:$pass@dns.example/dns-query",
        "tls://$user:$pass@dns.example",
        "quic://$user:$pass@dns.example:853",
        "tcp://$user:$pass@192.0.2.53:53",
        "udp://$user:$pass@192.0.2.53",
    )

    private fun assertRejected(label: String, build: (String) -> DNSServerOptions, address: String) {
        val failure = try {
            val server = build(address)
            fail("$label must refuse an address with credentials instead of producing $server")
            return
        } catch (expected: UnsupportedDnsCredentialsException) {
            expected
        }
        val message = failure.message.orEmpty()
        assertTrue(message, message.contains(label))
        assertTrue(message, message.contains("username or password"))
        secrets.forEach { assertFalse("'$it' leaked into: $message", message.contains(it)) }
        assertFalse(message, message.contains("dns-query"))
        assertFalse(message, message.contains("/custom/path"))
        assertFalse(failure.toString(), secrets.any { failure.toString().contains(it) })
        assertTrue("Rejection must not borrow a fallback warning: $shown", shown.isEmpty())
        assertTrue("Rejection must not borrow the remote-local warning: $warned", warned.isEmpty())
    }

    @Test
    fun everyEntryPointRefusesCredentialedAddressesWithARedactedMessage() {
        entries.forEach { (label, build) -> credentialed.forEach { assertRejected(label, build, it) } }
    }

    @Test
    fun theRedactedMessageStillNamesSchemeAndHostSoTheUserCanFindTheEntry() {
        val message = try {
            remote("https://$user:$pass@dns.example:8443/custom/path?token=$queryValue")
            fail("expected rejection"); return
        } catch (e: UnsupportedDnsCredentialsException) {
            e.message.orEmpty()
        }
        assertTrue(message, message.contains("https://***@dns.example:8443/…"))
    }

    @Test
    fun remoteRejectionNeverDegradesToLocalOrAPublicFallback() {
        // 失败关闭：remote 不得返回任何 server（local / 8.8.8.8 / 明文），只能抛出。
        listOf(
            "http://$user:$pass@dns.example/dns-query",
            "http://$user:$pass@127.0.0.1:8053/dns-query",
        ).forEach { address ->
            var produced: DNSServerOptions? = null
            try {
                produced = remote(address)
            } catch (_: UnsupportedDnsCredentialsException) {
            }
            assertEquals("remote produced $produced for a credentialed address", null, produced)
        }
    }

    @Test
    fun buildDnsServerOptionsIsFailClosedForCallersThatSkipPreparation() {
        try {
            buildDnsServerOptions("http://$user:$pass@dns.example/dns-query", "dns-new", "proxy-main")
            fail("buildDnsServerOptions must refuse credentials on its own")
        } catch (e: UnsupportedDnsCredentialsException) {
            secrets.forEach { assertFalse(e.message.orEmpty().contains(it)) }
            assertTrue(e.message.orEmpty(), e.message.orEmpty().contains("dns-new"))
        }
    }

    @Test
    fun addressesWithoutCredentialsStillMigrateAsBefore() {
        direct("http://dns.example/dns-query").let {
            assertEquals("https", it.type); assertEquals("dns.example", it.server)
            assertEquals(443, it.server_port); assertEquals("/dns-query", it.path)
            assertEquals("direct", it.detour); assertEquals("dns-local", it.domain_resolver)
        }
        remote("http://dns.example/dns-query").let {
            assertEquals("https", it.type); assertEquals("dns.example", it.server)
            assertEquals("proxy-main", it.detour)
        }
        remote("http://[2001:db8::53]/dns-query").let {
            assertEquals("https", it.type); // 现状：java.net.URI.host 保留方括号；内核 M.ParseSocksaddrHostPort 会 unwrapIPv6Address，等价于 2001:db8::53。
            assertEquals("[2001:db8::53]", it.server); assertEquals(443, it.server_port)
        }
        subscription("https://dns.example:8443/custom").let {
            assertEquals("https", it.type); assertEquals(8443, it.server_port); assertEquals("/custom", it.path)
            assertEquals("dns-sub-7", it.tag)
        }
        // '@' 只出现在 path / query / fragment 中不是 userinfo。
        remote("https://dns.example/dns-query?x=a@b").let {
            assertEquals("https", it.type); assertEquals("dns.example", it.server)
        }
        remote("https://dns.example/p@th/dns-query").let { assertEquals("dns.example", it.server) }
        remote("https://dns.example#frag@x").let { assertEquals("dns.example", it.server) }
        direct("tls://1.1.1.1").let { assertEquals("tls", it.type); assertEquals(853, it.server_port) }
        direct("udp://223.5.5.5:53").let { assertEquals("udp", it.type); assertEquals("223.5.5.5", it.server) }
        direct("223.5.5.5").let { assertEquals("udp", it.type) }
        direct("hosts").let { assertEquals("local", it.type) }
        assertTrue(shown.isEmpty())
        assertTrue(warned.isEmpty())
    }

    @Test
    fun legacyExplicitPortWithoutCredentialsKeepsItsSlotFallback() {
        direct("http://127.0.0.1:8053/dns-query").let {
            assertEquals("https", it.type); assertEquals("223.5.5.5", it.server)
        }
        remote("http://[::1]:8053/dns-query").let {
            assertEquals("https", it.type); assertEquals("8.8.8.8", it.server); assertEquals("proxy-main", it.detour)
        }
        assertEquals(2, shown.size)
    }

    @Test
    fun remoteLocalPlaceholdersAreNeverResolvedLocally() {
        listOf("hosts", "local", "localhost", "fakeip").forEach { placeholder ->
            val server = remote(placeholder)
            assertNotEquals("local", server.type)
            assertEquals("https", server.type)
            assertEquals("8.8.8.8", server.server)
            assertEquals("proxy-main", server.detour)
        }
        assertEquals(4, warned.size)
    }
}
