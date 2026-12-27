package io.nekohasekai.sagernet.fmt

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LanDirectCidrsTest {
    @Test
    fun ipv4PrivateAndCgnatRemainCovered() {
        assertTrue(LAN_DIRECT_CIDRS.containsAll(listOf(
            "10.0.0.0/8", "100.64.0.0/10", "172.16.0.0/12", "192.168.0.0/16", "169.254.0.0/16",
        )))
    }

    @Test
    fun ipv6UlaExcludesFakeIpRange() {
        assertEquals(listOf("fc00:4000::/18", "fc00:8000::/17", "fd00::/8", "fe80::/10"), LAN_DIRECT_CIDRS.takeLast(4))
        assertFalse(LAN_DIRECT_CIDRS.contains("fc00::/7"))
    }
}
