// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet.fmt

import moe.matsuri.nb4a.SingBoxOptions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/**
 * sing-box v1.15.0-beta.7 NetBird schema: the endpoint and DNS server POJOs emit the
 * kernel's JSON keys (option/netbird.go) and leave unset fields out.
 */
class NetBirdOptionsTest {

    @Test
    fun endpointSerializesKernelKeysAndShapes() {
        val map = SingBoxOptions.Endpoint_NetBirdOptions().apply {
            type = "netbird"
            tag = "nb"
            management_url = "https://netbird.example"
            setup_key = "synthetic-setup-key"
            hostname = "phone"
            mtu = 1280
            udp_timeout = "5m"
            extra_dns_labels = listOf("a", "b")
            post_quantum = "preferred"
            relay_dialer = SingBoxOptions.DialerOptions().apply { detour = "proxy" }
            wireguard_dialer = SingBoxOptions.DialerOptions().apply { bind_interface = "wlan0" }
            connect_timeout = "10s"
        }.asMap()

        assertEquals("netbird", map["type"])
        assertEquals("nb", map["tag"])
        assertEquals("https://netbird.example", map["management_url"])
        assertEquals("synthetic-setup-key", map["setup_key"])
        assertEquals("phone", map["hostname"])
        assertEquals(1280, (map["mtu"] as Number).toInt())
        assertEquals("duration stays a string", "5m", map["udp_timeout"])
        assertEquals("10s", map["connect_timeout"])
        assertEquals(listOf("a", "b"), map["extra_dns_labels"])
        assertEquals("preferred", map["post_quantum"])
        assertEquals(mapOf("detour" to "proxy"), map["relay_dialer"])
        assertEquals(mapOf("bind_interface" to "wlan0"), map["wireguard_dialer"])
        for (unset in listOf("system", "listen_port", "exit_node", "pre_shared_key", "on_demand", "state_directory")) {
            assertFalse("$unset must not be emitted when unset", map.containsKey(unset))
        }
    }

    @Test
    fun dnsServerCarriesNetBirdFields() {
        val map = SingBoxOptions.DNSServerOptions().apply {
            type = "netbird"
            tag = "dns-nb"
            endpoint = "nb"
            accept_search_domain = true
        }.asMap()

        assertEquals(
            mapOf("type" to "netbird", "tag" to "dns-nb", "endpoint" to "nb", "accept_search_domain" to true),
            map,
        )
    }

    @Test
    fun otherDnsServersDoNotGainNetBirdKeys() {
        val map = SingBoxOptions.DNSServerOptions().apply {
            type = "udp"
            tag = "dns-direct"
            server = "223.5.5.5"
        }.asMap()

        for (key in listOf("endpoint", "accept_default_resolvers", "accept_search_domain")) {
            assertFalse(map.containsKey(key))
        }
    }
}
