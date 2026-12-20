// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet.route

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

    @Test
    fun redactionRemovesUrlCredentialsQueryAndFragmentWithoutThrowing() {
        val redacted = redactRuleSetEntryForLog(
            "https://user:pass@example.com/a.srs?token=secret#frag",
        )
        assertTrue(redacted.contains("https://example.com/a.srs"))
        for (secret in listOf("user", "pass", "token", "secret", "frag")) {
            assertFalse("redacted value leaked $secret", redacted.contains(secret))
        }

        val userOnly = redactRuleSetEntryForLog("https://user@example.com/path?x=1")
        assertFalse(userOnly.contains("user@"))
        assertFalse(userOnly.contains("x=1"))

        val malformed = redactRuleSetEntryForLog("https://user:pass @example.com/path?token=secret#frag")
        assertFalse(malformed.contains("user:pass"))
        assertFalse(malformed.contains("token=secret"))
        assertFalse(malformed.contains("#frag"))

        assertEquals("local:my.srs", redactRuleSetEntryForLog("local:my.srs"))
        assertEquals(5, redactRuleSetEntryForLog("local:" + "x".repeat(50), maxLength = 5).length)
    }

    @Test
    fun failureDigestIsBoundedAndCountsOmittedEntries() {
        val empty = digestRuleSetFailures(emptyList())
        assertEquals("", empty.text)
        assertEquals(0, empty.shownCount)
        assertEquals(0, empty.omittedCount)

        val single = digestRuleSetFailures(listOf(RuleSetEntryFailure("Rule A", "local:one.srs")))
        assertEquals("Rule A: local:one.srs", single.text)
        assertEquals(1, single.shownCount)
        assertEquals(0, single.omittedCount)

        val failures = listOf(
            RuleSetEntryFailure("Rule A", "https://user:pass@example.com/" + "a".repeat(100) + "?token=secret#frag"),
            RuleSetEntryFailure("Rule B", "local:bad.srs"),
            RuleSetEntryFailure("Rule C", "local:third.srs"),
            RuleSetEntryFailure("Rule D", "local:fourth.srs"),
            RuleSetEntryFailure("Rule E", "local:fifth.srs"),
        )
        val digest = digestRuleSetFailures(failures, maxItems = 2, maxEntryChars = 30, maxTextChars = 100)
        assertEquals(2, digest.shownCount)
        assertEquals(3, digest.omittedCount)
        assertTrue(digest.text.length <= 100)
        assertTrue(digest.text.contains("Rule A"))
        assertTrue(digest.text.contains("Rule B"))
        assertFalse(digest.text.contains("Rule C"))
        for (secret in listOf("user", "pass", "token", "secret", "frag")) {
            assertFalse("digest leaked $secret", digest.text.contains(secret))
        }

        val oneLongEntry = digestRuleSetFailures(
            listOf(RuleSetEntryFailure("A", "https://example.com/" + "z".repeat(500))),
            maxTextChars = 20,
        )
        assertTrue(oneLongEntry.text.length <= 20)
    }

    @Test
    fun configBuilderAggregatesRuleSetFailuresAndUsesRedactedLogValues() {
        val builder = File("src/main/java/io/nekohasekai/sagernet/fmt/ConfigBuilder.kt").readText()
        assertTrue(builder.contains("rulesetFailures"))
        assertFalse(builder.contains("failedEntries.joinToString"))
        assertTrue(builder.contains("redactRuleSetEntryForLog("))
    }
}
