// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet.core.testing

import io.nekohasekai.sagernet.core.contracts.SubscriptionUpdateRecord
import io.nekohasekai.sagernet.core.contracts.SubscriptionUpdateRecordStore

/** 内存版每组最新结果存储；transform 返回 null 表示保持原值。 */
class FakeSubscriptionUpdateRecordStore : SubscriptionUpdateRecordStore {
    private val records = linkedMapOf<Long, SubscriptionUpdateRecord>()

    override suspend fun read(groupId: Long): SubscriptionUpdateRecord? = synchronized(records) { records[groupId] }

    override suspend fun update(
        groupId: Long,
        transform: (SubscriptionUpdateRecord?) -> SubscriptionUpdateRecord?,
    ): SubscriptionUpdateRecord? = synchronized(records) {
        val current = records[groupId]
        val next = transform(current) ?: return current
        records[groupId] = next
        next
    }
}
