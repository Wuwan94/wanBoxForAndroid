// @author 雾晚
package io.nekohasekai.sagernet.group

import io.nekohasekai.sagernet.database.ProxyEntity
import io.nekohasekai.sagernet.database.ProxyGroup
import io.nekohasekai.sagernet.database.SubscriptionBean
import io.nekohasekai.sagernet.fmt.AbstractBean
import io.nekohasekai.sagernet.fmt.socks.SOCKSBean
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * R10/F14 behavioral tests over the real production reconciliation body.
 * [InMemoryStore] mimics Room semantics: detached rows on read, full-row writes on
 * update, PK auto-generation on insert, and transaction rollback on exception.
 */
class SubscriptionReconcileTest {

    private class InMemoryStore(initialGroups: List<ProxyGroup>, initialNodes: List<ProxyEntity>) : SubscriptionReconcile.Store {
        val groups = initialGroups.associateBy { it.id }.mapValues { (_, v) ->
            ProxyGroup(id = v.id, name = v.name, subscription = v.subscription?.let { copySub(it) })
        }.toMutableMap()
        val rows = linkedMapOf<Long, ProxyEntity>()
        private var nextId = (initialNodes.maxOfOrNull { it.id } ?: 0L) + 1L
        val deletedMemberCalls = mutableListOf<Set<Long>>()
        var currentProfileId: Long = 0L

        init {
            initialNodes.forEach { rows[it.id] = it.copy() }
        }

        override fun groupById(id: Long): ProxyGroup? = groups[id]?.let { g ->
            ProxyGroup(id = g.id, name = g.name, subscription = g.subscription?.let { copySub(it) })
        }

        override fun proxiesByGroup(groupId: Long): List<ProxyEntity> =
            rows.values.filter { it.groupId == groupId }.sortedBy { it.userOrder }.map { it.copy() }

        override fun addProxy(entity: ProxyEntity) {
            val id = if (entity.id == 0L) nextId++ else entity.id
            check(!rows.containsKey(id)) { "PK conflict for $id" }
            rows[id] = entity.copy(id = id)
            entity.id = id
        }

        override fun updateProxies(entities: List<ProxyEntity>) {
            entities.forEach { e ->
                if (rows.containsKey(e.id)) rows[e.id] = e.copy()
            }
        }

        override fun deleteProxies(entities: List<ProxyEntity>) {
            entities.forEach { rows.remove(it.id) }
        }

        override fun updateGroup(group: ProxyGroup) {
            val existing = groups[group.id] ?: return
            existing.name = group.name
            existing.subscription = group.subscription?.let { copySub(it) }
        }

        override fun removeDeletedMembers(ids: Set<Long>) {
            if (ids.isNotEmpty()) deletedMemberCalls.add(ids.toSet())
        }

        override fun currentProfile(): Long = currentProfileId
        override fun setCurrentProfile(id: Long) { currentProfileId = id }

        fun <T> runInTransaction(block: () -> T): T {
            val groupsBackup = groups.mapValues { (_, g) -> ProxyGroup(id = g.id, name = g.name, subscription = g.subscription?.let { copySub(it) }) }
            val rowsBackup = rows.mapValues { (_, e) -> e.copy() }
            val profileBackup = currentProfileId
            val callsBackup = deletedMemberCalls.map { it.toSet() }
            try {
                return block()
            } catch (t: Throwable) {
                groups.clear()
                groups.putAll(groupsBackup)
                rows.clear()
                rows.putAll(rowsBackup)
                currentProfileId = profileBackup
                deletedMemberCalls.clear()
                deletedMemberCalls.addAll(callsBackup)
                throw t
            }
        }

        private fun copySub(s: SubscriptionBean) = SubscriptionBean().apply {
            type = s.type
            link = s.link
            lastUpdated = s.lastUpdated
            subscriptionUserinfo = s.subscriptionUserinfo
            bytesUsed = s.bytesUsed
            bytesRemaining = s.bytesRemaining
            expiryDate = s.expiryDate
        }
    }

    private fun node(id: Long, groupId: Long, name: String, port: Int = 1080, order: Long = id, ping: Int = 0): ProxyEntity {
        val b = SOCKSBean().apply {
            protocol = 5
            this.name = name
            serverAddress = "10.0.0.$id"
            serverPort = port
            initializeDefaultValues()
        }
        return ProxyEntity(id = id, groupId = groupId, type = ProxyEntity.TYPE_SOCKS, userOrder = order, ping = ping).apply { putBean(b) }
    }

    private fun bean(name: String, port: Int = 1080, addressSuffix: String = "1"): SOCKSBean = SOCKSBean().apply {
        protocol = 5
        this.name = name
        serverAddress = "10.0.0.$addressSuffix"
        serverPort = port
        initializeDefaultValues()
    }

    private fun defaultParams(
        groupId: Long = 10L,
        snapshotExists: List<ProxyEntity>,
        fetched: List<AbstractBean>,
        fetchedSub: SubscriptionBean,
        responseHeader: String? = null,
        baseline: SubscriptionReconcile.BaselineUserinfo,
        filterApplied: Boolean = false,
    ) = SubscriptionReconcile.Params(
        groupId = groupId,
        expectedLink = "https://sub.example/list",
        snapshotExists = snapshotExists,
        fetchedSubscription = fetchedSub,
        responseUserinfoHeader = responseHeader,
        baseline = baseline,
        fetched = fetched,
        filterApplied = filterApplied,
        groupNameCandidate = null,
        checkPending = {},
        cleanName = { SubscriptionCleanup.cleanName(it) },
        dedupHash = { moe.matsuri.nb4a.Protocols.Deduplication(it, it.javaClass.name).hash() },
        isDefaultGroupName = { it.isNullOrBlank() || it == "My group" },
    )

    private fun fetchedSub(userinfo: String?, lastUpdated: Int, bytesRemaining: Long? = null) = SubscriptionBean().apply {
        this.lastUpdated = lastUpdated
        subscriptionUserinfo = userinfo
        this.bytesRemaining = bytesRemaining
    }

    @Test
    fun subscriptionLinkChangedDuringFetchThrowsAndRollsBackWithoutTouchingNodes() {
        val initialNodes = listOf(
            node(1, 10, "Alpha", port = 1001, order = 1),
            node(2, 10, "Beta", port = 1002, order = 2),
        )
        val group = ProxyGroup(id = 10, name = "My group", subscription = SubscriptionBean().apply {
            link = "https://sub.example/list"
            lastUpdated = 1000
        })
        val store = InMemoryStore(listOf(group), initialNodes)
        val snapshot = store.proxiesByGroup(10)
        val baseline = SubscriptionReconcile.BaselineUserinfo.of(store.groupById(10)!!.subscription!!)

        // Subscription URL changed by user while HTTP fetch was in flight.
        store.groups.getValue(10).subscription!!.link = "https://sub.example/other"

        try {
            store.runInTransaction {
                SubscriptionReconcile.commit(
                    store,
                    defaultParams(
                        snapshotExists = snapshot,
                        fetched = listOf(bean("BrandNew", addressSuffix = "99")),
                        fetchedSub = fetchedSub("upload=99", lastUpdated = 9999),
                        baseline = baseline,
                    ),
                )
            }
            fail("link change must abort subscription commit")
        } catch (e: IllegalStateException) {
            assertEquals("subscription_changed", e.message)
        }
        assertEquals(listOf("Alpha", "Beta"), store.proxiesByGroup(10).map { it.displayName() })
        assertTrue(store.deletedMemberCalls.isEmpty())
        assertEquals("https://sub.example/other", store.groupById(10)!!.subscription!!.link)

        // Group deleted concurrently -> also aborts with subscription_changed and never inserts.
        store.groups.remove(10)
        store.rows.clear()
        try {
            store.runInTransaction {
                SubscriptionReconcile.commit(
                    store,
                    defaultParams(
                        snapshotExists = snapshot,
                        fetched = listOf(bean("BrandNew", addressSuffix = "99")),
                        fetchedSub = fetchedSub(null, lastUpdated = 9999),
                        baseline = baseline,
                    ),
                )
            }
            fail("missing group must abort subscription commit")
        } catch (e: IllegalStateException) {
            assertEquals("subscription_changed", e.message)
        }
        assertTrue(store.proxiesByGroup(10).isEmpty())
    }

    @Test
    fun concurrentNodeAddDeleteMoveDuringFetchAreNotRolledBack() {
        val initialNodes = listOf(
            node(1, 10, "Alpha", port = 1001, order = 1),
            node(2, 10, "Beta", port = 1002, order = 2),
            node(3, 10, "Gamma", port = 1003, order = 3),
        )
        val group = ProxyGroup(id = 10, name = "Sub", subscription = SubscriptionBean().apply {
            link = "https://sub.example/list"
            subscriptionUserinfo = "upload=1; download=2"
            lastUpdated = 1000
        })
        val store = InMemoryStore(listOf(group), initialNodes)

        // Snapshot captured before the fetch window begins (what the old updater used outside tx).
        val baselineRows = store.proxiesByGroup(10)
        val baseline = SubscriptionReconcile.BaselineUserinfo.of(store.groupById(10)!!.subscription!!)

        // --- Concurrent mutations while HTTP fetch is in flight ---
        // 1. User adds node 50 to group 10 (and adds node 51 which matches new fetched node Delta!).
        val manual = node(50, 10, "ManualNode", port = 5000, order = 50).copy()
        store.rows[50] = manual
        store.rows[51] = node(51, 10, "Delta", port = 1080, order = 51)
        // 2. User moves node 2 (Beta) to another group 20 — must NOT be deleted or yanked back.
        val moved = store.rows.getValue(2).copy(groupId = 20)
        store.rows[2] = moved
        // 3. User deletes node 3 (Gamma) from group 10 — must stay deleted (not updated nor re-inserted).
        store.rows.remove(3)
        // 4. User also edits node 1's live non-bean columns (ping/latency test result during fetch).
        store.rows[1] = store.rows.getValue(1).copy(ping = 42)

        // --- Fetch finishes and updater commits ---
        // Subscription still lists Alpha (new port so bean differs), Beta, Gamma (deleted by user) and Delta.
        val fetched = listOf(
            bean("Alpha", port = 1001, addressSuffix = "99"),
            bean("Beta", port = 1002, addressSuffix = "2"),
            bean("Gamma", port = 1003, addressSuffix = "3"),
            bean("Delta", port = 1080, addressSuffix = "1"),
        )
        val result = store.runInTransaction {
            SubscriptionReconcile.commit(
                store,
                defaultParams(
                    snapshotExists = baselineRows,
                    fetched = fetched,
                    fetchedSub = fetchedSub("upload=9; download=9", lastUpdated = 1001),
                    responseHeader = "upload=9; download=9",
                    baseline = baseline,
                )
            )
        }

        val groupTen = store.proxiesByGroup(10)
        val idsAndNames = groupTen.map { it.id to it.displayName() }.toSet()
        assertTrue("concurrently added ManualNode must survive: $idsAndNames", idsAndNames.any { it.second == "ManualNode" })
        assertTrue("user-moved node 2 must NOT be deleted from group 20: ${store.rows[2]}", store.rows[2]?.groupId == 20L)
        assertFalse("deleted node 3 must not be updated back into group 10", store.rows.containsKey(3) && store.rows.getValue(3).groupId == 10L)
        assertFalse("deleted Gamma must not be resurrected as a new row in group 10: $idsAndNames",
            groupTen.any { it.displayName() == "Gamma" })
        assertEquals("concurrently added matching Delta must be reused (no duplicate): $idsAndNames",
            1, groupTen.count { it.displayName() == "Delta" })
        assertTrue("Alpha update must not clobber live ping=42", groupTen.first { it.displayName() == "Alpha" }.ping == 42)
        assertNotNull(result)
    }

    @Test
    fun concurrentNewerUserinfoIsNotOverwrittenAndMissingHeaderKeepsExistingUserinfo() {
        val initialNodes = listOf(node(1, 10, "Alpha", port = 1001, order = 1))
        val group = ProxyGroup(id = 10, name = "Sub", subscription = SubscriptionBean().apply {
            link = "https://sub.example/list"
            subscriptionUserinfo = "upload=1; download=1; total=100"
            bytesUsed = 2L
            bytesRemaining = 98L
            expiryDate = 1800000000
            lastUpdated = 1000
        })
        val store = InMemoryStore(listOf(group), initialNodes)
        val baselineRows = store.proxiesByGroup(10)
        val baseline = SubscriptionReconcile.BaselineUserinfo.of(store.groupById(10)!!.subscription!!)

        // Concurrent writer (e.g. another refresh finishing earlier? No: fresher userinfo arrives) updates userinfo mid-fetch.
        val concurrentSub = group.subscription!!
        concurrentSub.subscriptionUserinfo = "upload=77; download=88; total=999"
        concurrentSub.bytesUsed = 70L
        concurrentSub.bytesRemaining = 929L
        concurrentSub.expiryDate = 1900000000
        concurrentSub.lastUpdated = 5000
        store.updateGroup(group)

        store.runInTransaction {
            SubscriptionReconcile.commit(
                store,
                defaultParams(
                    snapshotExists = baselineRows,
                    fetched = listOf(bean("Alpha", port = 1001, addressSuffix = "1")),
                    fetchedSub = fetchedSub("upload=9; download=9; total=100", lastUpdated = 1001, bytesRemaining = 91L),
                    responseHeader = "upload=9; download=9; total=100",
                    baseline = baseline,
                )
            )
        }
        val after = store.groupById(10)!!.subscription!!
        assertEquals("concurrent newer userinfo rolled back", "upload=77; download=88; total=999", after.subscriptionUserinfo)
        assertEquals(929L, after.bytesRemaining)
        assertEquals(70L, after.bytesUsed)
        assertEquals(1900000000, after.expiryDate)
        assertEquals("lastUpdated must never move backwards", 5000, after.lastUpdated)

        // Case 2: no concurrent write, response omitted Subscription-Userinfo header -> existing userinfo kept.
        store.runInTransaction {
            SubscriptionReconcile.commit(
                store,
                defaultParams(
                    snapshotExists = store.proxiesByGroup(10),
                    fetched = listOf(bean("Alpha", port = 1001, addressSuffix = "1")),
                    fetchedSub = fetchedSub(null, lastUpdated = 6000),
                    responseHeader = null,
                    baseline = SubscriptionReconcile.BaselineUserinfo.of(after),
                )
            )
        }
        val afterNoHeader = store.groupById(10)!!.subscription!!
        assertEquals("upload=77; download=88; total=999", afterNoHeader.subscriptionUserinfo)
        assertEquals(929L, afterNoHeader.bytesRemaining)
        assertEquals(6000, afterNoHeader.lastUpdated)
    }

    @Test
    fun recomputeEmptyThrowsNoNodesAndRollsBackGroupUntouched() {
        val initialNodes = listOf(node(1, 10, "Alpha", port = 1001, order = 1))
        val group = ProxyGroup(id = 10, name = "Sub", subscription = SubscriptionBean().apply {
            link = "https://sub.example/list"
            lastUpdated = 1000
        })
        val store = InMemoryStore(listOf(group), initialNodes)
        val beforeRows = store.rows.values.map { "${it.id}:${it.groupId}:${it.displayName()}" }
        try {
            store.runInTransaction {
                SubscriptionReconcile.commit(
                    store,
                    defaultParams(
                        snapshotExists = store.proxiesByGroup(10),
                        fetched = emptyList(),
                        fetchedSub = fetchedSub("x=1", lastUpdated = 2000),
                        responseHeader = "x=1",
                        baseline = SubscriptionReconcile.BaselineUserinfo.of(group.subscription!!),
                        filterApplied = true,
                    )
                )
            }
            fail("expected NO_NODES")
        } catch (e: SubscriptionUpdateException) {
            assertEquals(SubscriptionFailureReason.NO_NODES, e.reason)
        }
        val afterRows = store.rows.values.map { "${it.id}:${it.groupId}:${it.displayName()}" }
        assertEquals(beforeRows, afterRows)
        assertEquals(1000, store.groupById(10)!!.subscription!!.lastUpdated)
    }
}
