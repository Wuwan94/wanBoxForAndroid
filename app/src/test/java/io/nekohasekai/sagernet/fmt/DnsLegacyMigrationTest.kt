package io.nekohasekai.sagernet.fmt

import org.junit.Assert.assertEquals
import org.junit.Test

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
}
