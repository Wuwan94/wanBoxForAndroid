// @author 雾晚
package io.nekohasekai.sagernet.group

import org.junit.Assert.assertEquals
import org.junit.Test

/** E：RawUpdater 计数口径（只计事务内真正提交/保留的节点）。 */
class SubscriptionUpdateCountsTest {

    @Test
    fun committedChangesAreUpdatedAndKeptNodesAreSkipped() {
        val counts = SubscriptionUpdateCounts.of(
            inserted = 2, changed = 1, deleted = 1, unchanged = 5,
            duplicates = 1, filteredOut = 2, deletionSkipped = 0, parseFailures = 0,
        )
        assertEquals(SubscriptionUpdateCounts(updated = 4, failed = 0, skipped = 8, reasons = emptyList()), counts)
    }

    @Test
    fun parseFailuresAndCircuitBreakerAreReportedAsSafeReasons() {
        val counts = SubscriptionUpdateCounts.of(
            inserted = 3, changed = 0, deleted = 0, unchanged = 0,
            duplicates = 0, filteredOut = 0, deletionSkipped = 4, parseFailures = 2,
        )
        assertEquals(3, counts.updated)
        assertEquals(2, counts.failed)
        assertEquals(4, counts.skipped)
        assertEquals(
            listOf("node_parse_failed", "node_parse_failed", "deletion_skipped"),
            counts.reasons,
        )
    }

    @Test
    fun parseFailureCounterOnlyKeepsTheAdoptedStrategy() {
        val sink = SubscriptionParseFailures()
        sink.commit(3) // e.g. Clash strategy produced nodes with 3 bad entries
        sink.commit(1)
        assertEquals(4, sink.count)
    }
}
