// @author 雾晚
package io.nekohasekai.sagernet.group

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
        // 既有覆写保留契约不变
        assertTrue(text.contains("bean.customOutboundJson = existsBean.customOutboundJson"))
        assertTrue(text.contains("bean.customConfigJson = existsBean.customConfigJson"))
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
