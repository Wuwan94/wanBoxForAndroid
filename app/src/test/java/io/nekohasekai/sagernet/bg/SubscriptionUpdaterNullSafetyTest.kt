// @author 雾晚
package io.nekohasekai.sagernet.bg

import io.nekohasekai.sagernet.database.ProxyGroup
import io.nekohasekai.sagernet.database.SubscriptionBean
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * L3: SubscriptionUpdater must never dereference the nullable subscription
 * column with !!. Legacy rows / failed migrations / interrupted writes can
 * leave type=SUBSCRIPTION groups whose subscription is null, and the bean's
 * boxed fields can be null as well; scheduling and the worker must degrade
 * to "no auto-update" instead of crashing with an NPE.
 */
class SubscriptionUpdaterNullSafetyTest {

    private fun bean(
        autoUpdate: Boolean? = null,
        autoUpdateDelay: Int? = null,
        lastUpdated: Int? = null,
        updateWhenConnectedOnly: Boolean? = null,
    ): SubscriptionBean = SubscriptionBean().apply {
        this.autoUpdate = autoUpdate
        this.autoUpdateDelay = autoUpdateDelay
        this.lastUpdated = lastUpdated
        this.updateWhenConnectedOnly = updateWhenConnectedOnly
    }

    private fun group(id: Long, subscription: SubscriptionBean?): ProxyGroup =
        ProxyGroup(id = id, subscription = subscription)

    @Test
    fun nullSubscriptionIsExcluded() {
        val groups = listOf(group(1, null), group(2, bean(autoUpdate = true)))
        val active = SubscriptionUpdater.activeSubscriptions(groups)
        assertEquals(listOf(2L), active.map { it.first.id })
    }

    @Test
    fun autoUpdateNullCountsAsDisabled() {
        val groups = listOf(group(1, bean(autoUpdate = null)))
        assertTrue(SubscriptionUpdater.activeSubscriptions(groups).isEmpty())
    }

    @Test
    fun autoUpdateFalseIsExcluded() {
        val groups = listOf(group(1, bean(autoUpdate = false)))
        assertTrue(SubscriptionUpdater.activeSubscriptions(groups).isEmpty())
    }

    @Test
    fun autoUpdateTrueIsKeptWithSameInstances() {
        val subscription = bean(autoUpdate = true)
        val profile = group(7, subscription)
        val active = SubscriptionUpdater.activeSubscriptions(listOf(profile))
        assertEquals(1, active.size)
        assertSame(profile, active[0].first)
        assertSame(subscription, active[0].second)
    }

    @Test
    fun emptyAndAllInvalidYieldEmpty() {
        assertTrue(SubscriptionUpdater.activeSubscriptions(emptyList()).isEmpty())
        assertTrue(
            SubscriptionUpdater.activeSubscriptions(
                listOf(group(1, null), group(2, bean(autoUpdate = false)))
            ).isEmpty()
        )
    }

    @Test
    fun scheduleEntryFallsBackToBeanDefaultsForNullFields() {
        val entry = SubscriptionUpdater.scheduleEntry(bean(autoUpdate = true))
        assertEquals(1440, entry.intervalMinutes)
        assertEquals(0, entry.lastUpdatedSeconds)
    }

    @Test
    fun scheduleEntryPassesThroughExplicitValues() {
        val entry = SubscriptionUpdater.scheduleEntry(
            bean(autoUpdate = true, autoUpdateDelay = 60, lastUpdated = 12345)
        )
        assertEquals(60, entry.intervalMinutes)
        assertEquals(12345, entry.lastUpdatedSeconds)
    }

    @Test
    fun updaterSourceHasNoForceUnwrappedSubscription() {
        val source = File(
            "src/main/java/io/nekohasekai/sagernet/bg/SubscriptionUpdater.kt"
        ).readText()
        assertFalse(source.contains("subscription!!"))
    }

    @Test
    fun legacyNullDelayAndTimestampMatchExplicitDefaultOnBothDuePaths() {
        val legacy = bean(autoUpdate = true, autoUpdateDelay = null, lastUpdated = null)
        val explicit = bean(autoUpdate = true, autoUpdateDelay = 1440, lastUpdated = 0)
        val now = 1_000_000L
        assertEquals(SubscriptionUpdater.scheduleEntry(explicit), SubscriptionUpdater.scheduleEntry(legacy))
        assertEquals(
            SubscriptionSchedule.isDue(SubscriptionUpdater.scheduleEntry(explicit), now),
            SubscriptionSchedule.isDue(SubscriptionUpdater.scheduleEntry(legacy), now),
        )
        val source = File("src/main/java/io/nekohasekai/sagernet/bg/SubscriptionUpdater.kt").readText()
        assertTrue(source.substringAfter("fun checkPendingUpdates(").substringBefore("class UpdateTask")
            .contains("SubscriptionSchedule.isDue(scheduleEntry(subscription), now)"))
        assertTrue(source.substringAfter("class UpdateTask").contains("SubscriptionSchedule.isDue(scheduleEntry(subscription), nowSeconds)"))
    }
}
