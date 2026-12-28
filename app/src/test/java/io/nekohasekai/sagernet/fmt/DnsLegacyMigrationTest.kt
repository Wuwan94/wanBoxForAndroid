package io.nekohasekai.sagernet.fmt

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * upgradeLegacyPlainHttpDns 保留带显式端口的 http:// 只是为了让调用方识别；生成配置前由
 * normalizeDnsAddress / normalizeRemoteDnsAddress 用角色默认 DoH 替代并 Toast，buildDnsServer
 * 再有 scheme 防守，不会生成非法 udp server。
 */
class DnsLegacyMigrationTest {
    @Test
    fun legacyPlainHttpIsUpgradedPerLineWithoutDroppingOthers() {
        assertEquals(
            "https://dns.example/dns-query\n tls://1.1.1.1\ndns.example",
            upgradeLegacyPlainHttpDns("http://dns.example/dns-query\n tls://1.1.1.1\ndns.example"),
        )
    }

    @Test
    fun explicitPortPlainHttpDnsIsPreservedBecauseLocalPlainResolversDoNotSpeakTls() {
        assertEquals(
            "http://127.0.0.1:8053/dns-query\nhttp://[::1]:8053/dns-query\nhttps://dns.example/dns-query\nhttps://[::1]/dns-query",
            upgradeLegacyPlainHttpDns("http://127.0.0.1:8053/dns-query\nhttp://[::1]:8053/dns-query\nhttp://dns.example/dns-query\nhttp://[::1]/dns-query"),
        )
    }

    @Test
    fun explicitPortPlainHttpIsDetectedForRoleFallback() {
        assertTrue(isLegacyPlainHttpDnsWithExplicitPort("http://127.0.0.1:8053/dns-query"))
        assertTrue(isLegacyPlainHttpDnsWithExplicitPort("http://[::1]:8053/dns-query"))
        assertFalse(isLegacyPlainHttpDnsWithExplicitPort("http://dns.example/dns-query"))
        assertFalse(isLegacyPlainHttpDnsWithExplicitPort("https://dns.example:8443/dns-query"))
        assertFalse(isLegacyPlainHttpDnsWithExplicitPort("udp://1.1.1.1:53"))
        assertFalse(isLegacyPlainHttpDnsWithExplicitPort("local"))
    }
}
