// @author 雾晚
package io.nekohasekai.sagernet.fmt

import moe.matsuri.nb4a.SingBoxOptions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** beta.5 配置 schema 对齐回归：生成侧只使用上游仍接受的字段与形态。 */
class Beta5SchemaAlignmentTest {
    @Test fun tunOptionsUseBeta5FieldsWithoutLegacySniffDomainOrStack() {
        val tun = SingBoxOptions.Inbound_TunOptions().apply {
            type = "tun"
            tag = "tun-in"
            interface_name = "tun0"
            mtu = 9000
            address = listOf("172.19.0.1/30")
            dns_mode = "hijack"
            dns_address = listOf("172.19.0.1")
            auto_route = true
            auto_redirect = true
            auto_redirect_output_mark = "0x2023"
            strict_route = true
            route_address = listOf("0.0.0.0/0", "::/0")
            exclude_uid = listOf(0)
            udp_timeout = "5m"
            multi_queue = true
        }
        val map = tun.asMap()
        assertEquals("hijack", map["dns_mode"])
        assertEquals("0x2023", map["auto_redirect_output_mark"])
        assertEquals("5m", map["udp_timeout"])
        assertTrue(map.containsKey("route_address"))
        assertFalse("已删除的旧字段不得出现在 beta.5 生成配置", map.containsKey("sniff"))
        assertFalse("已删除的旧字段不得出现在 beta.5 生成配置", map.containsKey("domain_strategy"))
        assertFalse("已删除的旧字段不得出现在 beta.5 生成配置", map.containsKey("inet4_route_address"))
        assertFalse("已废弃的 stack 不得出现在生成配置", map.containsKey("stack"))
    }

    @Test fun wireGuardEndpointPeerCarriesBeta5TagAndNonEmptyAllowedIps() {
        val endpoint = SingBoxOptions.Endpoint_WireGuardOptions().apply {
            type = "wireguard"
            tag = "wg"
            address = listOf("10.0.0.2/32")
            private_key = "private-fixture"
            peers = listOf(SingBoxOptions.Endpoint_WireGuardPeer().apply {
                tag = "peer-a"
                public_key = "public-fixture"
                allowed_ips = listOf("0.0.0.0/0", "::/0")
            })
        }
        val map = endpoint.asMap()
        @Suppress("UNCHECKED_CAST")
        val peer = (map["peers"] as List<Map<String, Any>>).single()
        assertEquals("peer-a", peer["tag"])
        assertEquals(listOf("0.0.0.0/0", "::/0"), peer["allowed_ips"])
    }

    @Test fun ruleTypedFieldsSerializeBeta5DnsItems() {
        val rule = SingBoxOptions.Rule_DefaultOptions().apply {
            domain = listOf("example.com")
            dns_server_address = mapOf("type" to listOf("udp"))
            dns_search_domain = mapOf("type" to listOf("example.com"))
            action = "reject"
        }
        val map = rule.asMap()
        assertTrue(map.containsKey("dns_server_address"))
        assertTrue(map.containsKey("dns_search_domain"))
        assertEquals("reject", map["action"])
    }
}
