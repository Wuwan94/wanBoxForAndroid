package io.nekohasekai.sagernet.fmt

import io.nekohasekai.sagernet.database.ProxyEntity
import io.nekohasekai.sagernet.fmt.internal.BalancerBean
import io.nekohasekai.sagernet.fmt.socks.SOCKSBean
import moe.matsuri.nb4a.SingBoxOptions.Rule_DefaultOptions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress

/** F12/F2 configuration snapshot behavior tests (pure JVM, real builder helpers). */
class F2F12RouteSnapshotTest {

    private fun cidrContains(cidr: String, ip: String): Boolean {
        val addr = InetAddress.getByName(ip)
        val net = cidr.substringBefore('/')
        val prefix = cidr.substringAfter('/', "-1").toInt()
        val netBytes = InetAddress.getByName(net).address
        val addrBytes = addr.address
        if (netBytes.size != addrBytes.size || prefix < 0 || prefix > netBytes.size * 8) return false
        val fullBytes = prefix / 8
        val remBits = prefix % 8
        for (i in 0 until fullBytes) if (netBytes[i] != addrBytes[i]) return false
        if (remBits == 0) return true
        val mask = (0xFF shl (8 - remBits)) and 0xFF
        return (netBytes[fullBytes].toInt() and mask) == (addrBytes[fullBytes].toInt() and mask)
    }

    /** First-match evaluation over a rule list built in the same order ConfigBuilder appends. */
    private fun firstMatchOutbound(rules: List<Rule_DefaultOptions>, ip: String): String? {
        for (r in rules) {
            val cidrs = r.ip_cidr.orEmpty()
            if (cidrs.isNotEmpty() && cidrs.any { cidrContains(it, ip) }) return r.outbound
            if (r.clash_mode != null) return r.outbound // mode rule matches all traffic in that mode
        }
        return null
    }

    @Test
    fun f2FourSwitchCombinationsTimesRuleAndGlobalModeSnapshotsIncludeFakeIpPassthrough() {
        val cases = listOf(
            // (bypassLan, bypassLanInCore, expectedLanRulesSnapshot)
            Triple(false, false, "none"),
            Triple(false, true, "bypass"),
            Triple(true, false, "direct"),
            Triple(true, true, "direct"),
        )
        val expectedLanCidrs = listOf(
            "10.0.0.0/8", "100.64.0.0/10", "172.16.0.0/12", "192.168.0.0/16", "169.254.0.0/16",
            "fc00:4000::/18", "fc00:8000::/17", "fd00::/8", "fe80::/10",
        )
        val snapshots = LinkedHashMap<String, String>()
        for ((bypassLan, inCore, expected) in cases) {
            val lanRules = lanDirectRules(bypassLan, inCore)
            if (expected == "none") {
                assertTrue(lanRules.isEmpty())
            } else {
                assertEquals(1, lanRules.size)
                assertEquals("bypass".let { if (expected == "direct") TAG_DIRECT else TAG_BYPASS }, lanRules.single().outbound)
                assertEquals(expectedLanCidrs, lanRules.single().ip_cidr)
            }
            for (mode in listOf("rule", "global")) {
                val modeOutbound = if (mode == "global") TAG_PROXY else "direct"
                val modeRules = listOf(Rule_DefaultOptions().apply {
                    clash_mode = mode
                    outbound = modeOutbound
                })
                val orderedRules = lanRules + modeRules // matches ConfigBuilder: LAN before clash_mode
                val expectedLanHit = if (expected == "direct") TAG_DIRECT else TAG_BYPASS

                // LAN IPv4, CGNAT, link-local and non-FakeIP ULA are bypassed according to switches in BOTH modes.
                for (lanIp in listOf("192.168.1.50", "100.64.1.1", "169.254.1.1", "fc00:4000::10", "fd12::1", "fe80::1")) {
                    val expectedHit = if (expected == "none") modeOutbound else expectedLanHit
                    assertEquals("$bypassLan/$inCore/$mode/$lanIp", expectedHit, firstMatchOutbound(orderedRules, lanIp))
                }
                // IPv4 FakeIP (198.18.0.0/15) and IPv6 FakeIP (fc00::/18) must NEVER be bypassed:
                // they fall through LAN rules and reach the mode rule (so FakeIP routing stays intact).
                assertEquals(modeOutbound, firstMatchOutbound(orderedRules, "198.18.0.5"))
                assertEquals(modeOutbound, firstMatchOutbound(orderedRules, "fc00::1234"))
                assertFalse(cidrContains("fc00:4000::/18", "fc00::1234"))
                assertFalse(cidrContains("fc00:8000::/17", "fc00::1234"))

                snapshots["$bypassLan|$inCore|$mode"] =
                    "lan=${lanRules.map { "${it.outbound}:${it.ip_cidr}" }}, fakeV4=${firstMatchOutbound(orderedRules, "198.18.0.5")}, fakeV6=${firstMatchOutbound(orderedRules, "fc00::1234")}"
            }
        }
        // 8 combination snapshots (4 switches x 2 modes), exact values.
        assertEquals(setOf(
            "false|false|rule", "false|false|global",
            "false|true|rule", "false|true|global",
            "true|false|rule", "true|false|global",
            "true|true|rule", "true|true|global",
        ), snapshots.keys)
        assertEquals("lan=[direct:[10.0.0.0/8, 100.64.0.0/10, 172.16.0.0/12, 192.168.0.0/16, 169.254.0.0/16, fc00:4000::/18, fc00:8000::/17, fd00::/8, fe80::/10]], fakeV4=proxy, fakeV6=proxy",
            snapshots["true|true|global"])
        assertEquals("lan=[bypass:[10.0.0.0/8, 100.64.0.0/10, 172.16.0.0/12, 192.168.0.0/16, 169.254.0.0/16, fc00:4000::/18, fc00:8000::/17, fd00::/8, fe80::/10]], fakeV4=direct, fakeV6=direct",
            snapshots["false|true|rule"])
    }

    private fun entity(id: Long, name: String): ProxyEntity {
        val bean = SOCKSBean().apply {
            this.name = name
            serverAddress = "198.51.100.$id"
            serverPort = 1080
            initializeDefaultValues()
        }
        return ProxyEntity(id = id, groupId = 10L, type = ProxyEntity.TYPE_SOCKS, status = 1, ping = 50, socksBean = bean)
    }

    private fun balancer(mode: String): BalancerBean = BalancerBean().apply {
        selectionMode = mode
        initializeDefaultValues()
        selectionMode = mode
    }

    @Test
    fun f12InnerAutoSelectOutboundsDeduplicateAndMatchSnapshot() {
        val members = listOf(entity(1L, "A"), entity(2L, "A-dup"), entity(3L, "B"), entity(4L, "C"))
        val duplicatedTags = listOf("chain-a", "chain-a", "chain-b", "chain-c")
        val priorityOut = buildAutoSelectOutbound(
            balancer(BalancerBean.SELECTION_PRIORITY), members, duplicatedTags,
            customTag = "custom-urltest", defaultTestUrl = "https://example.com/204",
        )
        assertEquals(listOf("chain-a", "chain-b", "chain-c"), priorityOut.outbounds)
        assertEquals(3, priorityOut.outbounds.toSet().size)
        assertEquals("custom-urltest", priorityOut.tag)
        assertEquals("https://example.com/204", priorityOut.url)

        // Group chain inner tag dedup helper used by memberTagPairs mapping.
        assertEquals(listOf("chain-a", "chain-b"), distinctChainMemberTags(listOf("chain-a", "chain-b", "chain-a")))
        assertEquals(listOf(TAG_DIRECT), distinctChainMemberTags(emptyList()))
    }
}
