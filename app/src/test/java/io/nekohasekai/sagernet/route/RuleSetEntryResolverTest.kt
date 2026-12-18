// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet.route

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * preview.1 复审 P2-3：无法识别的规则集条目单条跳过并记录，
 * 不再抛异常拖垮整份配置构建。
 */
class RuleSetEntryResolverTest {

    private fun fakeResolve(entry: String): Triple<String, Boolean, String> = when (entry) {
        "geosite:cn" -> Triple("https://example.com/geosite-cn.srs", false, "geosite-cn")
        "geoip:cn" -> Triple("https://example.com/geoip-cn.srs", true, "geoip-cn")
        else -> throw IllegalArgumentException("unrecognized rule-set entry: $entry")
    }

    @Test
    fun mixedEntriesKeepValidInOrderAndRecordFailures() {
        val (successes, failures) = resolveRuleSetEntries(
            ruleId = 42L,
            ruleName = "我的规则",
            raw = "geosite:cn\ndirty-entry, geoip:cn",
            resolve = ::fakeResolve,
        )

        assertEquals(listOf("geosite:cn", "geoip:cn"), successes.map { it.entry })
        assertEquals(listOf(false, true), successes.map { it.isIPRuleset })
        assertEquals(listOf("geosite-cn", "geoip-cn"), successes.map { it.preferredTag })
        assertTrue(successes.all { it.ruleId == 42L && it.ruleName == "我的规则" })
        assertEquals(
            listOf(RuleSetEntryFailure("我的规则", "dirty-entry")),
            failures,
        )
    }

    @Test
    fun allInvalidEntriesYieldNoSuccessesAndCompleteFailures() {
        val (successes, failures) = resolveRuleSetEntries(
            ruleId = null,
            ruleName = "Rule 7",
            raw = "nope-a\nnope-b",
            resolve = ::fakeResolve,
        )

        assertTrue(successes.isEmpty())
        assertEquals(
            listOf(
                RuleSetEntryFailure("Rule 7", "nope-a"),
                RuleSetEntryFailure("Rule 7", "nope-b"),
            ),
            failures,
        )
    }

    @Test
    fun resolverExceptionsNeverEscape() {
        val (successes, failures) = resolveRuleSetEntries(
            ruleId = 1L,
            ruleName = "boom",
            raw = "geosite:cn\nkaboom",
        ) { entry ->
            if (entry == "kaboom") throw IllegalStateException("resolver exploded")
            fakeResolve(entry)
        }

        assertEquals(listOf("geosite:cn"), successes.map { it.entry })
        assertEquals(listOf(RuleSetEntryFailure("boom", "kaboom")), failures)
    }

    @Test
    fun configBuilderNoLongerResolvesEntriesBare() {
        // 源码契约：ConfigBuilder 必须经 resolveRuleSetEntries 收口，
        // 不得在规则循环里裸调 resolveEntry 让单条脏数据拖垮整份配置。
        val builder = File(
            "src/main/java/io/nekohasekai/sagernet/fmt/ConfigBuilder.kt"
        ).readText()
        assertTrue(builder.contains("resolveRuleSetEntries("))
        assertTrue(!builder.contains("RuleSetCatalog.resolveEntry(origUrl)"))
    }
}
