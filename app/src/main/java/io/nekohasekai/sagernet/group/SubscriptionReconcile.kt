// @author 雾晚
package io.nekohasekai.sagernet.group

import io.nekohasekai.sagernet.database.ProxyEntity
import io.nekohasekai.sagernet.database.ProxyGroup
import io.nekohasekai.sagernet.database.SubscriptionBean
import io.nekohasekai.sagernet.fmt.AbstractBean

/**
 * Pure reconciliation of a fetched subscription into a group's live rows.
 *
 * Kept free of Android / Room / SagerDatabase statics so plain JVM unit tests run the
 * exact production transaction body against an in-memory transactional [Store].
 *
 * R10/F14 three-way merge (base = pre-fetch [Params.snapshotExists], ours = live rows
 * read inside the write transaction, theirs = fetched beans):
 *  - live rows are always re-read via [Store.proxiesByGroup] inside the transaction;
 *  - user-added rows after fetch start survive and can absorb matching fetched beans in place;
 *  - rows deleted/moved away after fetch start stay deleted/moved (never re-inserted from stale diff);
 *  - userinfo is written only when it was not concurrently modified and this run actually received
 *    non-null values, with lastUpdated never moving backwards.
 */
object SubscriptionReconcile {

    interface Store {
        fun groupById(id: Long): ProxyGroup?
        fun proxiesByGroup(groupId: Long): List<ProxyEntity>
        fun addProxy(entity: ProxyEntity)
        fun updateProxies(entities: List<ProxyEntity>)
        fun deleteProxies(entities: List<ProxyEntity>)
        fun updateGroup(group: ProxyGroup)
        fun removeDeletedMembers(ids: Set<Long>)
        fun currentProfile(): Long
        fun setCurrentProfile(id: Long)
    }

    data class BaselineUserinfo(
        val subscriptionUserinfo: String?,
        val bytesUsed: Long?,
        val bytesRemaining: Long?,
        val expiryDate: Int?,
        val lastUpdated: Int?,
    ) {
        companion object {
            fun of(s: SubscriptionBean) = BaselineUserinfo(
                subscriptionUserinfo = s.subscriptionUserinfo,
                bytesUsed = s.bytesUsed,
                bytesRemaining = s.bytesRemaining,
                expiryDate = s.expiryDate,
                lastUpdated = s.lastUpdated,
            )
        }
    }

    data class Params(
        val groupId: Long,
        val expectedLink: String?,
        /** Nodes observed before the fetch window (three-way merge base). */
        val snapshotExists: List<ProxyEntity>,
        /** Fetched subscription metadata values this run wants to write. */
        val fetchedSubscription: SubscriptionBean,
        /** Raw Subscription-Userinfo header from this fetch (null when response omitted it). */
        val responseUserinfoHeader: String?,
        /** Userinfo fields snapshot captured before fetch started (optimistic version). */
        val baseline: BaselineUserinfo,
        val fetched: List<AbstractBean>,
        val filterApplied: Boolean,
        val groupNameCandidate: String?,
        val checkPending: () -> Unit,
        val cleanName: (String) -> String,
        val dedupHash: (AbstractBean) -> String,
        val isDefaultGroupName: (String?) -> Boolean,
    )

    data class Result(
        val changed: Int,
        val unchanged: Int,
        val added: List<String>,
        val updated: MutableMap<String, String>,
        val deleted: List<String>,
        val insertedCount: Int,
        val updatedCount: Int,
        val deletionSkipped: Int,
        val remainingCount: Int,
        val targetCount: Int,
        val finalGroupName: String?,
    )

    /** Must be invoked inside the database write transaction. */
    fun commit(store: Store, p: Params): Result {
        p.checkPending()
        if (p.fetched.isEmpty()) {
            throw SubscriptionUpdateException(SubscriptionFailureReason.NO_NODES)
        }
        val live: ProxyGroup = store.groupById(p.groupId) ?: error("subscription_changed")
        val liveSubscription: SubscriptionBean = live.subscription ?: error("subscription_changed")
        check(liveSubscription.link == p.expectedLink) { "subscription_changed" }

        // Recompute live membership INSIDE the transaction (never trust pre-fetch diff).
        val liveRows = store.proxiesByGroup(p.groupId)
        val remainingLive = liveRows.toMutableList()
        val baseById = p.snapshotExists.associateBy { it.id }
        val removedOrMovedDuringFetch = p.snapshotExists.filter { base -> liveRows.none { it.id == base.id } }

        val toInsert = mutableListOf<ProxyEntity>()
        val toUpdate = mutableListOf<ProxyEntity>()
        val added = mutableListOf<String>()
        val updated = mutableMapOf<String, String>()
        var userOrder = 1L
        var changed = 0
        var unchanged = 0

        for (bean in p.fetched) {
            val name = bean.displayName()
            // Skip beans that correspond to nodes the user deleted or moved out during fetch.
            val removedConcurrently = removedOrMovedDuringFetch.firstOrNull {
                p.dedupHash(it.requireBean()) == p.dedupHash(bean)
            } ?: removedOrMovedDuringFetch.firstOrNull {
                p.cleanName(it.displayName()) == name
            }
            if (removedConcurrently != null) {
                unchanged++
                continue
            }
            val existingIndex = remainingLive.indexOfFirst {
                p.cleanName(it.displayName()) == name &&
                    p.dedupHash(it.requireBean()) == p.dedupHash(bean)
            }.takeIf { it >= 0 } ?: remainingLive.indexOfFirst {
                p.cleanName(it.displayName()) == name
            }
            if (existingIndex >= 0) {
                val entity = remainingLive.removeAt(existingIndex)
                val existsBean = entity.requireBean()
                bean.customOutboundJson = existsBean.customOutboundJson
                bean.customConfigJson = existsBean.customConfigJson
                when {
                    existsBean != bean -> {
                        changed++
                        entity.putBean(bean)
                        entity.userOrder = userOrder
                        toUpdate.add(entity)
                        updated[entity.displayName()] = name
                    }
                    entity.userOrder != userOrder -> {
                        changed++
                        entity.putBean(bean)
                        entity.userOrder = userOrder
                        toUpdate.add(entity)
                    }
                    else -> {
                        unchanged++
                    }
                }
            } else {
                changed++
                toInsert.add(
                    ProxyEntity(
                        groupId = p.groupId,
                        userOrder = userOrder
                    ).apply {
                        putBean(bean)
                    }
                )
                added.add(name)
            }
            userOrder++
        }

        // Only rows that were present at fetch start may be deleted as subscription-pruned;
        // concurrently added rows (not in snapshot) always survive.
        val staleUnmatched = remainingLive.filter { baseById.containsKey(it.id) }
        val filterApplied = p.filterApplied
        val isShrunkTooMuch = SubscriptionFilterPolicy.isShrunkTooMuch(
            filterApplied, liveRows.size, p.fetched.size
        )
        val toDelete = if (isShrunkTooMuch) emptyList() else staleUnmatched
        val deletionSkipped = if (isShrunkTooMuch) staleUnmatched.size else 0

        // Recompute post-merge group size; an empty live recompute fails closed with NO_NODES.
        val survivors = liveRows.size - toDelete.size + toInsert.size
        if (survivors == 0 && deletionSkipped == 0) {
            throw SubscriptionUpdateException(SubscriptionFailureReason.NO_NODES)
        }

        toInsert.forEach { store.addProxy(it) }
        if (toUpdate.isNotEmpty()) store.updateProxies(toUpdate)
        if (toDelete.isNotEmpty()) {
            store.deleteProxies(toDelete)
            store.removeDeletedMembers(toDelete.map { it.id }.toSet())
        }

        val currentId = store.currentProfile()
        if (currentId > 0 && toDelete.any { it.id == currentId }) {
            val fallback = store.proxiesByGroup(p.groupId).firstOrNull()
            if (fallback != null) store.setCurrentProfile(fallback.id)
        }

        // userinfo optimistic baseline guard: never clobber a concurrent writer, never null-out on missing header.
        val userinfoConcurrentlyModified =
            liveSubscription.subscriptionUserinfo != p.baseline.subscriptionUserinfo ||
                liveSubscription.bytesUsed != p.baseline.bytesUsed ||
                liveSubscription.bytesRemaining != p.baseline.bytesRemaining ||
                liveSubscription.expiryDate != p.baseline.expiryDate
        if (!userinfoConcurrentlyModified) {
            val f = p.fetchedSubscription
            if (f.subscriptionUserinfo != null) liveSubscription.subscriptionUserinfo = f.subscriptionUserinfo
            if (f.bytesUsed != null) liveSubscription.bytesUsed = f.bytesUsed
            if (f.bytesRemaining != null) liveSubscription.bytesRemaining = f.bytesRemaining
            if (f.expiryDate != null) liveSubscription.expiryDate = f.expiryDate
        }
        val fetchedUpdated = p.fetchedSubscription.lastUpdated ?: 0
        val liveUpdated = liveSubscription.lastUpdated ?: 0
        liveSubscription.lastUpdated = maxOf(liveUpdated, fetchedUpdated)

        if (!p.groupNameCandidate.isNullOrBlank() && p.isDefaultGroupName(live.name.orEmpty().trim())) {
            live.name = p.groupNameCandidate
        }
        store.updateGroup(live)

        val remainingCount = store.proxiesByGroup(p.groupId).size
        return Result(
            changed = changed,
            unchanged = unchanged,
            added = added,
            updated = updated,
            deleted = toDelete.map { it.displayName() },
            insertedCount = toInsert.size,
            updatedCount = toUpdate.size,
            deletionSkipped = deletionSkipped,
            remainingCount = remainingCount,
            targetCount = p.fetched.size,
            finalGroupName = live.name,
        )
    }
}
