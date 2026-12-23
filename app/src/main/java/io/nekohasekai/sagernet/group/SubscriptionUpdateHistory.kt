// @author 雾晚
package io.nekohasekai.sagernet.group

import android.content.Context
import androidx.annotation.WorkerThread
import androidx.room.withTransaction
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.core.contracts.SubscriptionUpdateAttempt
import io.nekohasekai.sagernet.core.contracts.SubscriptionUpdateRecord
import io.nekohasekai.sagernet.core.contracts.SubscriptionUpdateRecordStore
import io.nekohasekai.sagernet.core.domain.RecordSubscriptionUpdateUseCase
import io.nekohasekai.sagernet.core.domain.SubscriptionUpdateRecordCodec
import io.nekohasekai.sagernet.database.SagerDatabase
import io.nekohasekai.sagernet.database.preference.KeyValuePair
import io.nekohasekai.sagernet.database.preference.PublicDatabase
import io.nekohasekai.sagernet.ktx.Logs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * E：每个订阅组「上次更新」结果的持久化，复用 PublicDatabase 键值表（无 schema 变更）。
 * 每组一个键，只存 [SubscriptionUpdateRecordCodec] 编码（数字 + 分类码）。
 * 读-合并-写在一个 Room 事务内完成，main 与 :bg 进程并发写入也按开始时间取新。
 */
object SubscriptionUpdateHistory : SubscriptionUpdateRecordStore {

    fun key(groupId: Long) = SubscriptionUpdateRecordKeys.key(groupId)

    override suspend fun read(groupId: Long): SubscriptionUpdateRecord? =
        SubscriptionUpdateRecordCodec.decode(PublicDatabase.kvPairDao.getAsync(key(groupId))?.string)
            ?.takeIf { it.groupId == groupId }

    /**
     * Synchronous read for callers already on a worker thread (IO / Room transaction).
     * Never call from the main thread or Dispatchers.Default; suspend callers use [read].
     */
    @WorkerThread
    fun readNow(groupId: Long): SubscriptionUpdateRecord? =
        SubscriptionUpdateRecordCodec.decode(PublicDatabase.kvPairDao[key(groupId)]?.string)
            ?.takeIf { it.groupId == groupId }

    override suspend fun update(
        groupId: Long,
        transform: (SubscriptionUpdateRecord?) -> SubscriptionUpdateRecord?,
    ): SubscriptionUpdateRecord? = PublicDatabase.instance.withTransaction {
        // Read/write through the suspend DAO inside the transaction; never re-enter update().
        val current = SubscriptionUpdateRecordCodec.decode(
            PublicDatabase.kvPairDao.getAsync(key(groupId))?.string
        )?.takeIf { it.groupId == groupId }
        val next = transform(current)
        if (next == null || next == current) return@withTransaction current
        PublicDatabase.kvPairDao.putAsync(KeyValuePair(key(groupId)).put(SubscriptionUpdateRecordCodec.encode(next)))
        next
    }

    suspend fun delete(groupId: Long) {
        PublicDatabase.kvPairDao.deleteAsync(key(groupId))
    }

    /**
     * L2：删除组已不存在的历史键。删除时的 best-effort 清理与写入前的存在性
     * 检查之间仍有竞态（两个数据库无法同一事务），晚到的记录可能把孤儿键写回；
     * 本清理是兜底，由 SubscriptionUpdater.reconfigureUpdater 在调度重配时调用。
     */
    suspend fun sweepOrphanedRecords(existingGroupIds: Set<Long>) {
        for (pair in PublicDatabase.kvPairDao.allAsync()) {
            val groupId = SubscriptionUpdateRecordKeys.groupIdOf(pair.key) ?: continue
            if (groupId !in existingGroupIds) delete(groupId)
        }
    }

    /** Never lets a storage problem change the outcome of the refresh itself. */
    suspend fun record(attempt: SubscriptionUpdateAttempt) {
        if (attempt is SubscriptionUpdateAttempt.Cancelled) return // not a result; keep the last one
        try {
            RecordSubscriptionUpdateUseCase(this) { groupId ->
                // L2: a refresh finishing after its group was deleted must not
                // write the record back. getById is a blocking Room query, so
                // the existence check runs on IO, never on Main/Default.
                withContext(Dispatchers.IO) { SagerDatabase.groupDao.getById(groupId) != null }
            }(attempt)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            Logs.w("Subscription last-update record failed: group=${attempt.groupId} (${e.javaClass.simpleName})")
        }
    }

    fun reasonText(context: Context, code: String): String = context.getString(
        when (code) {
            SubscriptionFailureReason.NETWORK_TIMEOUT -> R.string.subscription_reason_network_timeout
            SubscriptionFailureReason.NETWORK_UNREACHABLE -> R.string.subscription_reason_network_unreachable
            SubscriptionFailureReason.TLS_ERROR -> R.string.subscription_reason_tls_error
            SubscriptionFailureReason.INSECURE_LINK -> R.string.subscription_reason_insecure_link
            SubscriptionFailureReason.INVALID_LINK -> R.string.subscription_reason_invalid_link
            SubscriptionFailureReason.NO_NODES -> R.string.subscription_reason_no_nodes
            SubscriptionFailureReason.INVALID_FILTER -> R.string.subscription_reason_invalid_filter
            SubscriptionFailureReason.DATA_UPDATE_PENDING -> R.string.subscription_reason_data_update_pending
            SubscriptionFailureReason.SUBSCRIPTION_CHANGED -> R.string.subscription_reason_subscription_changed
            SubscriptionFailureReason.STORAGE_ERROR -> R.string.subscription_reason_storage_error
            SubscriptionFailureReason.PROXY_UNTRUSTED -> R.string.subscription_reason_proxy_untrusted
            SubscriptionFailureReason.HTTP_AUTH -> R.string.subscription_reason_http_auth
            SubscriptionFailureReason.HTTP_NOT_FOUND -> R.string.subscription_reason_http_not_found
            SubscriptionFailureReason.HTTP_RATE_LIMITED -> R.string.subscription_reason_http_rate_limited
            SubscriptionFailureReason.HTTP_SERVER -> R.string.subscription_reason_http_server
            SubscriptionFailureReason.HTTP_CLIENT -> R.string.subscription_reason_http_client
            SubscriptionFailureReason.HTTP_ERROR -> R.string.subscription_reason_http_error
            SubscriptionFailureReason.RESPONSE_TOO_LARGE -> R.string.subscription_reason_response_too_large
            SubscriptionFailureReason.NODE_PARSE_FAILED -> R.string.subscription_reason_node_parse_failed
            SubscriptionFailureReason.DELETION_SKIPPED -> R.string.subscription_reason_deletion_skipped
            else -> R.string.subscription_reason_unknown
        },
    )

    fun labels(context: Context) = SubscriptionUpdateSummary.Labels(
        notUpdated = context.getString(R.string.subscription_last_update_never),
        success = context.getString(R.string.subscription_last_update_success),
        partial = context.getString(R.string.subscription_last_update_partial),
        failed = context.getString(R.string.subscription_last_update_failed),
        headline = context.getString(R.string.subscription_last_update_headline),
        counts = context.getString(R.string.subscription_last_update_counts),
        expandHint = context.getString(R.string.subscription_last_update_expand),
        reasonLine = context.getString(R.string.subscription_last_update_reason_line),
        reasonText = SubscriptionUpdateSummary.REASON_CODES.associateWith { reasonText(context, it) },
    )
}
