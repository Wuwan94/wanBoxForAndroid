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
}
