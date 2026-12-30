// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet.route

import org.json.JSONObject

/**
 * App-side contract for sing-box v1.15.0-beta.7 DNS rule items that the kernel
 * validates in dns/router.go. There is no DNS rule editor yet; custom full
 * configs pass `ip_match_ptr` through unchanged and the kernel stays the final
 * arbiter. Error texts match the kernel's.
 */
object DnsRuleCompat {
    const val MATCH_RESPONSE_CONFLICT = "`ip_match_ptr` and `match_response` are mutually exclusive"
    const val MATCH_SOURCE_CONFLICT = "`ip_match_ptr` and `rule_set_ip_cidr_match_source` are mutually exclusive"

    /** Same as option.DNSRuleMatchResponse.IsEnabled: true, or a non-empty evaluate tag. */
    fun matchResponseEnabled(value: Any?): Boolean = when (value) {
        is Boolean -> value
        is String -> value.isNotEmpty()
        else -> false
    }

    fun problems(rule: JSONObject): List<String> {
        if (!rule.optBoolean("ip_match_ptr")) return emptyList()
        val found = mutableListOf<String>()
        if (matchResponseEnabled(rule.opt("match_response"))) found += MATCH_RESPONSE_CONFLICT
        if (rule.optBoolean("rule_set_ip_cidr_match_source")) found += MATCH_SOURCE_CONFLICT
        return found
    }
}
