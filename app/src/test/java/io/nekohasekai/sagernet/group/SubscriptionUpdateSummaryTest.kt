// @author 雾晚
package io.nekohasekai.sagernet.group

import io.nekohasekai.sagernet.core.contracts.SubscriptionReasonCount
import io.nekohasekai.sagernet.core.contracts.SubscriptionUpdateOutcome
import io.nekohasekai.sagernet.core.contracts.SubscriptionUpdateRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** E：分组设置页「上次更新」摘要文本（与 values / values-zh-rCN 字符串同形的标签）。 */
class SubscriptionUpdateSummaryTest {

    private val zh = SubscriptionUpdateSummary.Labels(
        notUpdated = "未更新",
        success = "成功",
        partial = "部分成功",
        failed = "失败",
        headline = "%1\$s · %2\$s",
        counts = "已更新 %1\$d · 失败 %2\$d · 跳过 %3\$d",
        expandHint = "点按查看 %1\$d 类原因",
        reasonLine = "• %1\$s ×%2\$d",
        reasonText = mapOf(
            "node_parse_failed" to "节点无法解析",
            "network_timeout" to "网络超时",
            "unknown" to "未知错误",
        ),
    )

    private val time: (Long) -> String = { "2026-11-29 16:40" }

    private fun record(
        outcome: SubscriptionUpdateOutcome,
        updated: Int = 0, failed: Int = 0, skipped: Int = 0,
        reasons: List<SubscriptionReasonCount> = emptyList(),
    ) = SubscriptionUpdateRecord(1L, 100L, 200L, outcome, updated, failed, skipped, reasons)

    @Test
    fun noRecordShowsNotUpdated() {
        assertEquals("未更新", SubscriptionUpdateSummary.text(null, expanded = false, labels = zh, formatTime = time))
        assertEquals("未更新", SubscriptionUpdateSummary.text(null, expanded = true, labels = zh, formatTime = time))
    }

    @Test
    fun successShowsTimeOutcomeAndCountsWithoutHint() {
        val text = SubscriptionUpdateSummary.text(
            record(SubscriptionUpdateOutcome.SUCCESS, updated = 12, skipped = 3),
            expanded = false, labels = zh, formatTime = time,
        )
        assertEquals("2026-11-29 16:40 · 成功\n已更新 12 · 失败 0 · 跳过 3", text)
    }

    @Test
    fun partialCollapsedShowsHintAndExpandedListsReasons() {
        val value = record(
            SubscriptionUpdateOutcome.PARTIAL, updated = 3, failed = 2, skipped = 1,
            reasons = listOf(SubscriptionReasonCount("node_parse_failed", 2), SubscriptionReasonCount("deletion_skipped", 1)),
        )
        assertEquals(
            "2026-11-29 16:40 · 部分成功\n已更新 3 · 失败 2 · 跳过 1\n点按查看 2 类原因",
            SubscriptionUpdateSummary.text(value, expanded = false, labels = zh, formatTime = time),
        )
        // 未翻译的分类回落到「未知错误」，不显示原始码以外的任何内容
        assertEquals(
            "2026-11-29 16:40 · 部分成功\n已更新 3 · 失败 2 · 跳过 1\n• 节点无法解析 ×2\n• 未知错误 ×1",
            SubscriptionUpdateSummary.text(value, expanded = true, labels = zh, formatTime = time),
        )
    }

    @Test
    fun failedShowsReasons() {
        val value = record(SubscriptionUpdateOutcome.FAILED, reasons = listOf(SubscriptionReasonCount("network_timeout", 1)))
        assertEquals(
            "2026-11-29 16:40 · 失败\n已更新 0 · 失败 0 · 跳过 0\n• 网络超时 ×1",
            SubscriptionUpdateSummary.text(value, expanded = true, labels = zh, formatTime = time),
        )
    }

    @Test
    fun expandedListNeverExceedsTenLinesOfReasons() {
        val reasons = (1..12).map { SubscriptionReasonCount("reason_$it", 1) }
        val text = SubscriptionUpdateSummary.text(
            record(SubscriptionUpdateOutcome.PARTIAL, updated = 1, failed = 12, reasons = reasons),
            expanded = true, labels = zh, formatTime = time,
        )
        assertEquals(10, text.lines().count { it.startsWith("• ") })
    }

    @Test
    fun appStringsProvideEveryLabelAndReasonInBothLocales() {
        val en = java.io.File("src/main/res/values/strings.xml").readText()
        val zhRes = java.io.File("src/main/res/values-zh-rCN/strings.xml").readText()
        val keys = listOf(
            "subscription_last_update", "subscription_last_update_never", "subscription_last_update_success",
            "subscription_last_update_partial", "subscription_last_update_failed", "subscription_last_update_headline",
            "subscription_last_update_counts", "subscription_last_update_expand", "subscription_last_update_reason_line",
        ) + SubscriptionUpdateSummary.REASON_CODES.map { "subscription_reason_$it" }
        for (key in keys) {
            assertTrue("values missing $key", en.contains("name=\"$key\""))
            assertTrue("values-zh-rCN missing $key", zhRes.contains("name=\"$key\""))
        }
        assertFalse(SubscriptionUpdateSummary.REASON_CODES.isEmpty())
    }
}
