// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet.core.domain

import io.nekohasekai.sagernet.core.contracts.SubscriptionReasonCount
import io.nekohasekai.sagernet.core.contracts.SubscriptionUpdateAttempt
import io.nekohasekai.sagernet.core.contracts.SubscriptionUpdateOutcome
import io.nekohasekai.sagernet.core.contracts.SubscriptionUpdateRecord
import io.nekohasekai.sagernet.core.contracts.SubscriptionUpdateRecordStore
import io.nekohasekai.sagernet.core.testing.FakeSubscriptionUpdateRecordStore
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** E：每个订阅组「上次更新」结果的领域契约。 */
class SubscriptionUpdateRecordTest {

    private val store = FakeSubscriptionUpdateRecordStore()
    private val record = RecordSubscriptionUpdateUseCase(store)

    @Test
    fun `首次未运行没有记录`() = runBlocking {
        assertNull(store.read(1L))
    }

    @Test
    fun `全部成功记为成功并保存计数`() = runBlocking {
        record(SubscriptionUpdateAttempt.Completed(1L, 100L, 150L, updated = 12, failed = 0, skipped = 3, reasons = emptyList()))

        assertEquals(
            SubscriptionUpdateRecord(1L, 100L, 150L, SubscriptionUpdateOutcome.SUCCESS, 12, 0, 3, emptyList()),
            store.read(1L),
        )
    }

    @Test
    fun `有提交也有失败记为部分成功并按分类聚合原因`() = runBlocking {
        record(
            SubscriptionUpdateAttempt.Completed(
                1L, 100L, 150L, updated = 3, failed = 2, skipped = 1,
                reasons = listOf("node_parse_failed", "deletion_skipped", "node_parse_failed"),
            ),
        )

        val saved = store.read(1L)!!
        assertEquals(SubscriptionUpdateOutcome.PARTIAL, saved.outcome)
        assertEquals(listOf(3, 2, 1), listOf(saved.updated, saved.failed, saved.skipped))
        assertEquals(
            listOf(SubscriptionReasonCount("node_parse_failed", 2), SubscriptionReasonCount("deletion_skipped", 1)),
            saved.reasons,
        )
    }

    @Test
    fun `整体失败记为失败并只保留安全分类`() = runBlocking {
        record(SubscriptionUpdateAttempt.Failed(1L, 100L, 160L, reason = "network_timeout"))

        val saved = store.read(1L)!!
        assertEquals(SubscriptionUpdateOutcome.FAILED, saved.outcome)
        assertEquals(listOf(0, 0, 0), listOf(saved.updated, saved.failed, saved.skipped))
        assertEquals(listOf(SubscriptionReasonCount("network_timeout", 1)), saved.reasons)
    }

    @Test
    fun `只有失败没有任何提交或跳过时记为失败`() = runBlocking {
        record(SubscriptionUpdateAttempt.Completed(1L, 100L, 150L, updated = 0, failed = 4, skipped = 0, reasons = listOf("node_parse_failed")))

        assertEquals(SubscriptionUpdateOutcome.FAILED, store.read(1L)!!.outcome)
    }

    @Test
    fun `不安全的原因码归一为 unknown`() = runBlocking {
        record(SubscriptionUpdateAttempt.Failed(1L, 100L, 160L, reason = "https://sub.example/?token=SECRET"))

        assertEquals(listOf(SubscriptionReasonCount("unknown", 1)), store.read(1L)!!.reasons)
    }

    @Test
    fun `原因最多保留 10 条且按次数从多到少`() = runBlocking {
        val reasons = (1..12).flatMap { index -> List(index) { "reason_${'a' + index}" } }
        record(SubscriptionUpdateAttempt.Completed(1L, 100L, 150L, updated = 1, failed = 78, skipped = 0, reasons = reasons))

        val saved = store.read(1L)!!.reasons
        assertEquals(10, saved.size)
        assertEquals(SubscriptionReasonCount("reason_m", 12), saved.first())
        assertEquals(SubscriptionReasonCount("reason_d", 3), saved.last())
    }

    @Test
    fun `取消不覆盖上次有效结果`() = runBlocking {
        record(SubscriptionUpdateAttempt.Completed(1L, 100L, 150L, updated = 5, failed = 0, skipped = 0, reasons = emptyList()))
        val before = store.read(1L)

        val after = record(SubscriptionUpdateAttempt.Cancelled(1L, 200L))

        assertEquals(before, store.read(1L))
        assertEquals(before, after)
    }

    @Test
    fun `同组旧请求晚到不覆盖新结果`() = runBlocking {
        // R2 晚开始、先结束
        record(SubscriptionUpdateAttempt.Completed(1L, 200L, 250L, updated = 7, failed = 0, skipped = 0, reasons = emptyList()))
        // R1 早开始、晚结束且失败
        record(SubscriptionUpdateAttempt.Failed(1L, 100L, 300L, reason = "network_timeout"))

        val saved = store.read(1L)!!
        assertEquals(200L, saved.startedAtMillis)
        assertEquals(SubscriptionUpdateOutcome.SUCCESS, saved.outcome)
    }

    @Test
    fun `较新的请求覆盖较旧结果`() = runBlocking {
        record(SubscriptionUpdateAttempt.Completed(1L, 100L, 150L, updated = 7, failed = 0, skipped = 0, reasons = emptyList()))
        record(SubscriptionUpdateAttempt.Failed(1L, 200L, 260L, reason = "tls_error"))

        assertEquals(SubscriptionUpdateOutcome.FAILED, store.read(1L)!!.outcome)
    }

    @Test
    fun `跨组隔离`() = runBlocking {
        record(SubscriptionUpdateAttempt.Completed(1L, 100L, 150L, updated = 2, failed = 0, skipped = 0, reasons = emptyList()))
        val groupA = store.read(1L)

        record(SubscriptionUpdateAttempt.Failed(2L, 300L, 360L, reason = "network_unreachable"))

        assertEquals(groupA, store.read(1L))
        assertEquals(SubscriptionUpdateOutcome.FAILED, store.read(2L)!!.outcome)
    }

    private class CountingStore(
        private val delegate: SubscriptionUpdateRecordStore,
    ) : SubscriptionUpdateRecordStore {
        var readCalls = 0
        var updateCalls = 0

        override suspend fun read(groupId: Long): SubscriptionUpdateRecord? {
            readCalls++
            return delegate.read(groupId)
        }

        override suspend fun update(
            groupId: Long,
            transform: (SubscriptionUpdateRecord?) -> SubscriptionUpdateRecord?,
        ): SubscriptionUpdateRecord? {
            updateCalls++
            return delegate.update(groupId, transform)
        }
    }

    @Test
    fun `组已删除时不访问存储并返回 null`() = runBlocking {
        val counting = CountingStore(FakeSubscriptionUpdateRecordStore())
        val useCase = RecordSubscriptionUpdateUseCase(counting) { false }

        val result = useCase(
            SubscriptionUpdateAttempt.Completed(9L, 100L, 150L, updated = 3, failed = 0, skipped = 0, reasons = emptyList())
        )

        assertNull(result)
        assertEquals(0, counting.readCalls)
        assertEquals(0, counting.updateCalls)
    }

    @Test
    fun `组存在检查按组生效`() = runBlocking {
        val useCase = RecordSubscriptionUpdateUseCase(store) { groupId -> groupId == 1L }

        useCase(SubscriptionUpdateAttempt.Completed(1L, 100L, 150L, updated = 2, failed = 0, skipped = 0, reasons = emptyList()))
        val rejected = useCase(SubscriptionUpdateAttempt.Failed(2L, 100L, 150L, reason = "network_timeout"))

        assertEquals(SubscriptionUpdateOutcome.SUCCESS, store.read(1L)!!.outcome)
        assertNull(rejected)
        assertNull(store.read(2L))
    }

    @Test
    fun `编码只含数字与分类码并可往返`() {
        val value = SubscriptionUpdateRecord(
            42L, 1_700_000_000_000L, 1_700_000_005_000L, SubscriptionUpdateOutcome.PARTIAL, 3, 2, 1,
            listOf(SubscriptionReasonCount("node_parse_failed", 2), SubscriptionReasonCount("deletion_skipped", 1)),
        )

        val encoded = SubscriptionUpdateRecordCodec.encode(value)

        assertEquals("v1|42|1700000000000|1700000005000|partial|3|2|1|node_parse_failed:2,deletion_skipped:1", encoded)
        assertEquals(value, SubscriptionUpdateRecordCodec.decode(encoded))
    }

    @Test
    fun `损坏或未知版本的编码视为未更新`() {
        assertNull(SubscriptionUpdateRecordCodec.decode(null))
        assertNull(SubscriptionUpdateRecordCodec.decode(""))
        assertNull(SubscriptionUpdateRecordCodec.decode("v9|1|2|3|success|0|0|0|"))
        assertNull(SubscriptionUpdateRecordCodec.decode("v1|x|2|3|success|0|0|0|"))
        assertNull(SubscriptionUpdateRecordCodec.decode("v1|1|2|3|weird|0|0|0|"))
        assertNull(SubscriptionUpdateRecordCodec.decode("v1|1|2|3|failed|0|0|0|https://x?token=a:1"))
    }
}
