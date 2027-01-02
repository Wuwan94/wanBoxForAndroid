// @author 雾晚
package io.nekohasekai.sagernet.ui

import io.nekohasekai.sagernet.ui.NodeTestBatch.FailureKind
import io.nekohasekai.sagernet.ui.NodeTestBatch.State
import io.nekohasekai.sagernet.ui.NodeTestBatch.Target
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 批 A-2：批量测速面板的纯模型——计数、分桶、中位、最快 3、失败分类、仅本次排序、重试与停止。 */
class NodeTestBatchTest {
    private fun batch(n: Int) = NodeTestBatch((1..n).map { Target(it.toLong(), "N$it") }, NodeTestBatch.Kind.URL_TEST, "G", startedAt = 1_000L)

    @Test fun countsAddUpToTotal() {
        val b = batch(5)
        assertEquals(5, b.total); assertEquals(0, b.done)
        b.markRunning(1); assertEquals(State.RUNNING, b.stateOf(1)); assertEquals(0, b.done)
        b.markOk(1, 40); b.markFailed(2, FailureKind.TIMEOUT); b.markSkipped(3)
        b.markOk(4, 90); b.markFailed(5, FailureKind.DNS)
        assertEquals(2, b.ok); assertEquals(2, b.failed); assertEquals(1, b.skipped)
        assertEquals(b.total, b.done)
        assertEquals(b.ok + b.failed + b.skipped, b.total)
    }

    @Test fun duplicateTargetsAreCountedOnce() {
        val b = NodeTestBatch(listOf(Target(1, "a"), Target(1, "a"), Target(2, "b")), NodeTestBatch.Kind.TCP_PING, "G", 0L)
        assertEquals(2, b.total)
        b.markOk(9, 10) // 不属于本轮的 id 被忽略
        assertEquals(0, b.done)
    }

    @Test fun bucketBoundariesAreRightClosed() {
        val cases = mapOf(
            0 to 0, 50 to 0, 51 to 1, 100 to 1, 101 to 2, 150 to 2, 151 to 3, 200 to 3, 201 to 4,
            250 to 4, 251 to 5, 300 to 5, 301 to 6, 500 to 6, 501 to 7, 1000 to 7, 1001 to 8,
            2000 to 8, 2001 to 9, 60_000 to 9,
        )
        cases.forEach { (ping, bucket) -> assertEquals("ping=$ping", bucket, NodeTestBatch.bucketOf(ping)) }
        val b = batch(4)
        b.markOk(1, 50); b.markOk(2, 51); b.markOk(3, 2001); b.markFailed(4, FailureKind.OTHER)
        val buckets = b.buckets()
        assertEquals(10, buckets.size)
        assertEquals(listOf(1, 1, 0, 0, 0, 0, 0, 0, 0, 1), buckets)
    }

    @Test fun medianOddEvenAndEmpty() {
        val odd = batch(3); odd.markOk(1, 300); odd.markOk(2, 10); odd.markOk(3, 20)
        assertEquals(20, odd.median())
        val even = batch(4); even.markOk(1, 10); even.markOk(2, 21); even.markOk(3, 40); even.markOk(4, 100)
        assertEquals(30, even.median()) // (21 + 40) / 2 = 30.5 向下取整
        val none = batch(2); none.markFailed(1, FailureKind.TIMEOUT)
        assertNull(none.median())
    }

    @Test fun fastestIsStableAndCapped() {
        val b = batch(6)
        b.markOk(1, 80); b.markOk(2, 30); b.markOk(3, 30); b.markOk(4, 10); b.markOk(5, 500); b.markFailed(6, FailureKind.REFUSED)
        assertEquals(listOf(4L, 2L, 3L), b.fastest(3).map { it.id })
        assertEquals("N4", b.fastest(3).first().name)
        val few = batch(3); few.markOk(2, 70)
        assertEquals(listOf(NodeTestBatch.Fastest(2, "N2", 70)), few.fastest(3))
        assertTrue(batch(2).fastest(3).isEmpty())
    }

    @Test fun classifyMapsToFourKindsOnly() {
        assertEquals(FailureKind.TIMEOUT, NodeTestBatch.classify(null, "dial tcp: i/o timeout"))
        assertEquals(FailureKind.TIMEOUT, NodeTestBatch.classify(null, "context deadline exceeded"))
        assertEquals(FailureKind.TIMEOUT, NodeTestBatch.classify("TIMEOUT", null))
        assertEquals(FailureKind.TIMEOUT, NodeTestBatch.classify(null, "Connection Timed Out"))
        assertEquals(FailureKind.DNS, NodeTestBatch.classify(null, "lookup node.invalid: no such host"))
        assertEquals(FailureKind.DNS, NodeTestBatch.classify(null, "DNS query failed"))
        assertEquals(FailureKind.DNS, NodeTestBatch.classify(null, "failed to resolve"))
        assertEquals(FailureKind.REFUSED, NodeTestBatch.classify(null, "connect: connection refused"))
        assertEquals(FailureKind.REFUSED, NodeTestBatch.classify("ECONNREFUSED", null))
        assertEquals(FailureKind.OTHER, NodeTestBatch.classify(null, "EOF"))
        assertEquals(FailureKind.OTHER, NodeTestBatch.classify(null, null))
        assertEquals(FailureKind.OTHER, NodeTestBatch.classify("", "tls: handshake failure"))
    }

    @Test fun failureCountsAndFailedIds() {
        val b = batch(5)
        b.markFailed(1, FailureKind.TIMEOUT); b.markFailed(2, FailureKind.TIMEOUT); b.markFailed(3, FailureKind.DNS)
        b.markOk(4, 10); b.markFailed(5, FailureKind.OTHER)
        assertEquals(listOf(2, 1, 0, 1), b.failureCounts())
        assertEquals(listOf(1L, 2L, 3L, 5L), b.failedIds())
    }

    @Test fun orderByDelayOnlyReordersAndKeepsUnknowns() {
        val b = batch(5)
        b.markOk(2, 90); b.markOk(4, 20); b.markOk(5, 20); b.markFailed(1, FailureKind.TIMEOUT); b.markSkipped(3)
        val input = listOf(1L, 2L, 3L, 99L, 4L, 5L)
        val copy = input.toList()
        assertEquals(listOf(4L, 5L, 2L, 1L, 3L, 99L), b.orderByDelay(input))
        assertEquals(copy, input)
    }

    @Test fun retryFailedIsAFreshRound() {
        val b = batch(4)
        b.markOk(1, 10); b.markFailed(2, FailureKind.TIMEOUT); b.markFailed(3, FailureKind.DNS); b.markOk(4, 20)
        b.finish(5_000L)
        val retry = b.retryFailed(startedAt = 6_000L)
        assertEquals(listOf(2L, 3L), retry.targetIds())
        assertEquals(2, retry.total); assertEquals(0, retry.done); assertEquals(0, retry.ok)
        assertTrue(retry.fastest(3).isEmpty())
        assertFalse(retry.isFinished)
        assertEquals("G", retry.label)
    }

    @Test fun stopKeepsResultsAndMarksRestSkipped() {
        val b = batch(5)
        b.markOk(1, 10); b.markFailed(2, FailureKind.REFUSED); b.markRunning(3)
        b.cancel(now = 4_000L)
        assertTrue(b.cancelled); assertTrue(b.isFinished)
        assertEquals(1, b.ok); assertEquals(1, b.failed); assertEquals(3, b.skipped)
        assertEquals(3, b.untested)
        assertEquals(b.total, b.done)
        assertEquals(3_000L, b.elapsedMs(now = 9_999L))
        // 结束后晚到的结果不再改写本轮
        b.markOk(3, 5)
        assertEquals(1, b.ok)
    }

    @Test fun finishIsIdempotent() {
        val b = batch(1); b.markOk(1, 10)
        b.finish(2_000L); b.finish(3_000L); b.cancel(4_000L)
        assertEquals(1_000L, b.elapsedMs(now = 10_000L))
        assertFalse(b.cancelled)
    }

    @Test fun snapshotCarriesWhatThePanelShows() {
        val b = batch(3); b.markOk(1, 60); b.markFailed(2, FailureKind.DNS)
        val s = b.snapshot(now = 3_500L)
        assertEquals(3, s.total); assertEquals(2, s.done); assertEquals(1, s.ok); assertEquals(1, s.failed)
        assertEquals(0, s.skipped); assertFalse(s.finished); assertEquals(2_500L, s.elapsedMs)
        assertEquals(listOf(0, 1, 0, 0, 0, 0, 0, 0, 0, 0), s.buckets)
        assertEquals(listOf(0, 1, 0, 0), s.failures)
        assertEquals(1, s.fastest.size); assertEquals(1, s.failedCount); assertTrue(s.hasOk)
    }

    @Test fun lockIsReleasedWhenNoJobOwnsIt() {
        assertFalse(NodeTestLock.reconcile(runningTest = true, hasActiveJob = false))
        assertTrue(NodeTestLock.reconcile(runningTest = true, hasActiveJob = true))
        assertFalse(NodeTestLock.reconcile(runningTest = false, hasActiveJob = true))
        assertFalse(NodeTestLock.reconcile(runningTest = false, hasActiveJob = false))
    }
}
