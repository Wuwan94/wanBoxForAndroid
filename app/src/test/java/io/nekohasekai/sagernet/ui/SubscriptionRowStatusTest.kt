// @author 雾晚
package io.nekohasekai.sagernet.ui

import io.nekohasekai.sagernet.core.contracts.SubscriptionReasonCount
import io.nekohasekai.sagernet.core.contracts.SubscriptionUpdateOutcome
import io.nekohasekai.sagernet.core.contracts.SubscriptionUpdateRecord
import org.junit.Assert.*
import org.junit.Test

/** 批次 4：订阅行结果只来自已持久化记录；失败时说明保留旧节点；链接默认掩码。 */
class SubscriptionRowStatusTest {
    private fun record(outcome: SubscriptionUpdateOutcome, failed: Int = 0, reasons: List<String> = emptyList()) =
        SubscriptionUpdateRecord(7, 1_000, 2_000, outcome, updated = 3, failed = failed, skipped = 0,
            reasons = reasons.map { SubscriptionReasonCount(it, 1) })

    @Test fun updatingWinsOverAnyStoredResult() {
        assertEquals(SubscriptionRowResult.Updating,
            SubscriptionRowStatus.resolve(record(SubscriptionUpdateOutcome.FAILED, reasons = listOf("tls_error")), true, 5))
    }

    @Test fun failedUpdateKeepsExistingNodesAndNamesTheSafeReason() {
        assertEquals(SubscriptionRowResult.Failed("network_timeout", 12),
            SubscriptionRowStatus.resolve(record(SubscriptionUpdateOutcome.FAILED, reasons = listOf("network_timeout")), false, 12))
        assertEquals(SubscriptionRowResult.Failed(null, 0),
            SubscriptionRowStatus.resolve(record(SubscriptionUpdateOutcome.FAILED), false, -1))
    }

    @Test fun partialReportsFailedCountAndSuccessOrNeverAddsNoLine() {
        assertEquals(SubscriptionRowResult.Partial(2, "node_parse_failed"),
            SubscriptionRowStatus.resolve(record(SubscriptionUpdateOutcome.PARTIAL, failed = 2, reasons = listOf("node_parse_failed")), false, 9))
        assertEquals(SubscriptionRowResult.None, SubscriptionRowStatus.resolve(record(SubscriptionUpdateOutcome.SUCCESS), false, 9))
        assertEquals(SubscriptionRowResult.None, SubscriptionRowStatus.resolve(null, false, 0))
    }

    @Test fun linkMaskHidesTokensCredentialsPathAndQuery() {
        assertEquals("https://sub.example.com/•••", SubscriptionLinkMask.mask("https://sub.example.com/api/v1/client/subscribe?token=abc123"))
        assertEquals("https://sub.example.com:8443/•••", SubscriptionLinkMask.mask("https://user:pass@sub.example.com:8443"))
        assertEquals("https://sub.example.com", SubscriptionLinkMask.mask("https://sub.example.com"))
        assertEquals("content://•••", SubscriptionLinkMask.mask("content://com.android.providers/document/42"))
        assertEquals("•••", SubscriptionLinkMask.mask("not a link with secret"))
        assertNull(SubscriptionLinkMask.mask("  "))
        for (masked in listOf(
            SubscriptionLinkMask.mask("https://a.example/s?token=abc123"),
            SubscriptionLinkMask.mask("https://u:abc123@a.example/x#abc123"),
        )) assertFalse(masked!!.contains("abc123"))
    }
}
