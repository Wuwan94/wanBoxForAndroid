// @author 雾晚
package io.nekohasekai.sagernet.group

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * D/E：真实订阅刷新路径（手动 GroupUpdater.startUpdate / 后台 SubscriptionUpdater）
 * 的接线契约。这些入口依赖 Android 运行时，本地无 Robolectric/模拟器，
 * 按仓库惯例以源码契约锁定接线，行为本身由 core-domain 与纯 JVM 单测覆盖。
 */
class SubscriptionUpdateWiringContractTest {

    private fun source(path: String) = File("src/main/java/io/nekohasekai/sagernet/$path").readText()

    private fun executeUpdateBody(): String {
        val text = source("group/GroupUpdater.kt")
        val start = text.indexOf("suspend fun executeUpdate(")
        val end = text.indexOf("suspend fun finishUpdate(", start)
        assertTrue(start >= 0 && end > start)
        return text.substring(start, end)
    }

    @Test
    fun executeUpdateRecordsCompletedFailedAndCancelledAttempts() {
        val body = executeUpdateBody()
        assertTrue(body.contains("SubscriptionUpdateAttempt.Completed("))
        assertTrue(body.contains("SubscriptionUpdateAttempt.Failed("))
        assertTrue(body.contains("SubscriptionUpdateAttempt.Cancelled("))
        assertTrue(body.contains("SubscriptionUpdateHistory.record("))
        assertTrue(body.contains("throw cancelled"))
    }

    @Test
    fun executeUpdateFailureUsesSafeReasonInsteadOfRawException() {
        val body = executeUpdateBody()
        assertTrue(body.contains("SubscriptionFailureReason.classify("))
        assertFalse("raw exception must not reach logs", body.contains("Logs.w(e)"))
        assertFalse("raw message must not reach the user", body.contains("e.readableMessage"))
    }

    @Test
    fun rawUpdaterReturnsCommittedCountsAndKeepsOverridePreservation() {
        val text = source("group/RawUpdater.kt")
        assertTrue(text.contains("): SubscriptionUpdateCounts {"))
        assertTrue(text.contains("SubscriptionUpdateCounts.of("))

        // 行为验证：事务内提交沿用用户自定义覆写（customOutboundJson / customConfigJson）不被订阅覆盖。
        val customOut = "{\"outbound\":\"custom-override\"}"
        val customCfg = "{\"cfg\":\"custom-override\"}"
        val existingBean = io.nekohasekai.sagernet.fmt.socks.SOCKSBean().apply {
            protocol = 5; name = "NodeA"; serverAddress = "10.0.0.1"; serverPort = 1000
            customOutboundJson = customOut; customConfigJson = customCfg
            initializeDefaultValues()
        }
        val existingRow = io.nekohasekai.sagernet.database.ProxyEntity(
            id = 7, groupId = 10, type = io.nekohasekai.sagernet.database.ProxyEntity.TYPE_SOCKS, userOrder = 1
        ).apply { putBean(existingBean) }
        val incoming = io.nekohasekai.sagernet.fmt.socks.SOCKSBean().apply {
            protocol = 5; name = "NodeA"; serverAddress = "10.0.0.2"; serverPort = 2000
            initializeDefaultValues()
        }
        var storedRows = listOf(existingRow.copy())
        val group = io.nekohasekai.sagernet.database.ProxyGroup(id = 10, name = "My group", subscription =
            io.nekohasekai.sagernet.database.SubscriptionBean().apply { link = "https://sub.example/list" })
        val fakeStore = object : SubscriptionReconcile.Store {
            override fun groupById(id: Long) = if (id == 10L) group else null
            override fun proxiesByGroup(groupId: Long) = storedRows.filter { it.groupId == groupId }.map { it.copy() }
            override fun addProxy(entity: io.nekohasekai.sagernet.database.ProxyEntity) {
                storedRows = storedRows + entity.copy(id = 99)
            }
            override fun updateProxies(entities: List<io.nekohasekai.sagernet.database.ProxyEntity>) {
                storedRows = entities.map { it.copy() }
            }
            override fun deleteProxies(entities: List<io.nekohasekai.sagernet.database.ProxyEntity>) {
                val ids = entities.map { it.id }.toSet()
                storedRows = storedRows.filterNot { it.id in ids }
            }
            override fun updateGroup(group: io.nekohasekai.sagernet.database.ProxyGroup) {}
            override fun removeDeletedMembers(ids: Set<Long>) {}
            override fun currentProfile() = 0L
            override fun setCurrentProfile(id: Long) {}
        }
        SubscriptionReconcile.commit(
            fakeStore,
            SubscriptionReconcile.Params(
                groupId = 10L,
                expectedLink = "https://sub.example/list",
                snapshotExists = listOf(existingRow.copy()),
                fetchedSubscription = io.nekohasekai.sagernet.database.SubscriptionBean().apply { lastUpdated = 2000 },
                responseUserinfoHeader = null,
                baseline = SubscriptionReconcile.BaselineUserinfo.of(group.subscription!!),
                fetched = listOf(incoming),
                filterApplied = false,
                groupNameCandidate = null,
                checkPending = {},
                cleanName = { SubscriptionCleanup.cleanName(it) },
                dedupHash = { moe.matsuri.nb4a.Protocols.Deduplication(it, it.javaClass.name).hash() },
                isDefaultGroupName = { true },
            ),
        )
        assertTrue(storedRows.isNotEmpty())
        val committedBean = storedRows.first().requireBean()
        assertEquals(customOut, committedBean.customOutboundJson)
        assertEquals(customCfg, committedBean.customConfigJson)
    }

    @Test
    fun subscriptionLogsDoNotCarryUrlsConfigOrExceptionMessages() {
        val raw = source("group/RawUpdater.kt")
        assertFalse(raw.contains("readableMessage"))
        assertFalse(raw.contains("regex=\$filterRegex"))
        assertFalse(raw.contains("regex '\$filterRegex'"))
        val formats = source("ktx/Formats.kt")
        assertFalse("node links must not be logged", Regex("Logs\\.d\\(\"Try parse [^\"]*\\\$this").containsMatchIn(formats))
        assertFalse(formats.contains(".onFailure {\n                Logs.w(it)"))
    }

    @Test
    fun pendingCatchUpPropagatesCancellation() {
        val text = source("bg/SubscriptionUpdater.kt")
        val start = text.indexOf("fun checkPendingUpdates(")
        val body = text.substring(start, text.indexOf("class UpdateTask", start))
        assertFalse("runCatching swallows cancellation", body.contains("runCatching"))
        assertTrue(body.contains("catch (cancelled: CancellationException)"))
    }

    @Test
    fun groupSettingsShowsLastUpdateAndDeleteCleansIt() {
        val activity = source("ui/GroupSettingsActivity.kt")
        assertTrue(activity.contains("SubscriptionUpdateHistory.read("))
        assertTrue(activity.contains("SubscriptionUpdateSummary.text("))
        val xml = File("src/main/res/xml/group_preferences.xml").readText()
        assertTrue(xml.contains("app:key=\"subscriptionLastUpdate\""))
        assertTrue(xml.contains("app:persistent=\"false\""))
        val manager = source("database/GroupManager.kt")
        assertTrue(manager.contains("SubscriptionUpdateHistory.delete("))
    }
}
