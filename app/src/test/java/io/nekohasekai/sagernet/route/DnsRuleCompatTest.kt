// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet.route

import com.google.gson.JsonPrimitive
import moe.matsuri.nb4a.SingBoxOptions
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * sing-box v1.15.0-beta.7 `ip_match_ptr`: the DNS rule POJO carries the field and
 * DnsRuleCompat reports the same mutual exclusions as the kernel (dns/router.go).
 */
class DnsRuleCompatTest {
    private val matchResponseConflict = "`ip_match_ptr` and `match_response` are mutually exclusive"
    private val matchSourceConflict = "`ip_match_ptr` and `rule_set_ip_cidr_match_source` are mutually exclusive"

    private fun problems(json: String) = DnsRuleCompat.problems(JSONObject(json))

    @Test fun ipMatchPtrRuleSerializesAndIsValid() {
        val map = SingBoxOptions.DNSRule_DefaultOptions().apply {
            ip_match_ptr = true
            ip_cidr = listOf("203.0.113.0/24")
            server = "dns-direct"
        }.asMap()
        assertEquals(true, map["ip_match_ptr"])
        assertEquals(listOf("203.0.113.0/24"), map["ip_cidr"])
        assertFalse("unset fields stay out of the JSON", map.containsKey("match_response"))
        assertEquals(emptyList<String>(), DnsRuleCompat.problems(JSONObject(map)))
    }

    @Test fun matchResponseKeepsBooleanAndTagForms() {
        val tagged = SingBoxOptions.DNSRule_DefaultOptions().apply { match_response = JsonPrimitive("tag1") }.asMap()
        assertEquals("tag1", tagged["match_response"])
        val enabled = SingBoxOptions.DNSRule_DefaultOptions().apply { match_response = JsonPrimitive(true) }.asMap()
        assertEquals(true, enabled["match_response"])
    }

    @Test fun ipMatchPtrConflictsWithEnabledMatchResponse() {
        assertEquals(listOf(matchResponseConflict), problems("""{"ip_match_ptr":true,"match_response":true,"server":"dns-direct"}"""))
        assertEquals(listOf(matchResponseConflict), problems("""{"ip_match_ptr":true,"match_response":"tag1","server":"dns-direct"}"""))
        assertEquals(emptyList<String>(), problems("""{"ip_match_ptr":true,"match_response":false,"ip_cidr":["203.0.113.0/24"]}"""))
    }

    @Test fun ipMatchPtrConflictsWithRuleSetIpCidrMatchSource() {
        assertEquals(listOf(matchSourceConflict), problems("""{"ip_match_ptr":true,"rule_set_ip_cidr_match_source":true}"""))
    }

    @Test fun ipv6PtrRuleHasNoProblems() {
        assertEquals(emptyList<String>(), problems("""{"ip_match_ptr":true,"ip_cidr":["2001:db8::/32"],"server":"dns-direct"}"""))
    }

    @Test fun matchResponseEnabledFollowsKernelForms() {
        assertTrue(DnsRuleCompat.matchResponseEnabled(true))
        assertTrue(DnsRuleCompat.matchResponseEnabled("tag1"))
        assertFalse(DnsRuleCompat.matchResponseEnabled(false))
        assertFalse(DnsRuleCompat.matchResponseEnabled(""))
        assertFalse(DnsRuleCompat.matchResponseEnabled(null))
        assertFalse(DnsRuleCompat.matchResponseEnabled(JSONObject.NULL))
    }
}
