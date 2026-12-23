package io.nekohasekai.sagernet.fmt

import io.nekohasekai.sagernet.database.ProxyEntity
import io.nekohasekai.sagernet.fmt.internal.BalancerAutoSelectForm
import io.nekohasekai.sagernet.fmt.internal.BalancerBean
import io.nekohasekai.sagernet.fmt.socks.SOCKSBean
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * preview.9 复审 P1-4：策略组编辑页的自动择优（autoselect）编辑项。
 * 表单写回 BalancerBean 后，ConfigBuilder 的 autoselect 出站路径必须真实可达。
 */
class BalancerAutoSelectFormTest {

    private fun entity(id: Long, name: String) = ProxyEntity(
        id = id, groupId = 10L, type = ProxyEntity.TYPE_SOCKS, status = 1, ping = 40,
        socksBean = SOCKSBean().apply {
            this.name = name
            serverAddress = "198.51.100.$id"
            serverPort = 1080
            initializeDefaultValues()
        },
    )

    @Test fun formRoundTripsEveryEditableField() {
        val source = BalancerBean().apply {
            initializeDefaultValues()
            selectionMode = BalancerBean.SELECTION_FALLBACK
            balanceEnabled = true
            balanceMode = BalancerBean.BALANCE_PER_CONNECTION
            balanceIntervalSec = 90
            interruptOnSwitch = true
            learnFromConnections = false
            fallbackAutoRevert = false
            fallbackMaxFails = 5
        }
        val target = BalancerBean().apply { initializeDefaultValues() }
        BalancerAutoSelectForm.of(source).applyTo(target)
        assertEquals(BalancerBean.SELECTION_FALLBACK, target.selectionMode)
        assertTrue(target.balanceEnabled)
        assertEquals(BalancerBean.BALANCE_PER_CONNECTION, target.balanceMode)
        assertEquals(90, target.balanceIntervalSec)
        assertTrue(target.interruptOnSwitch)
        assertFalse(target.learnFromConnections)
        assertFalse(target.fallbackAutoRevert)
        assertEquals(5, target.fallbackMaxFails)
    }

    @Test fun invalidInputIsNormalisedBeforeItReachesTheBean() {
        val form = BalancerAutoSelectForm(
            selectionMode = "bogus",
            balanceEnabled = true,
            balanceMode = "nope",
            balanceIntervalSec = 0,
            interruptOnSwitch = false,
            learnFromConnections = true,
            fallbackAutoRevert = true,
            fallbackMaxFails = 99,
        ).normalized()
        assertEquals("", form.selectionMode)
        assertEquals(BalancerBean.BALANCE_TIMED_ROTATION, form.balanceMode)
        assertEquals(1, form.balanceIntervalSec)
        assertEquals(20, form.fallbackMaxFails)
        assertEquals(3600, form.copy(balanceIntervalSec = 1_000_000).normalized().balanceIntervalSec)
        assertEquals(1, form.copy(fallbackMaxFails = 0).normalized().fallbackMaxFails)
    }

    @Test fun visibilityFollowsSelectionMode() {
        val legacy = BalancerAutoSelectForm.visibleKeys("")
        assertEquals(setOf(BalancerAutoSelectForm.KEY_SELECTION_MODE), legacy)
        val latency = BalancerAutoSelectForm.visibleKeys(BalancerBean.SELECTION_LATENCY)
        assertTrue(BalancerAutoSelectForm.KEY_BALANCE_ENABLED in latency)
        assertFalse(BalancerAutoSelectForm.KEY_FALLBACK_MAX_FAILS in latency)
        val fallback = BalancerAutoSelectForm.visibleKeys(BalancerBean.SELECTION_FALLBACK)
        assertFalse(BalancerAutoSelectForm.KEY_BALANCE_ENABLED in fallback)
        assertTrue(BalancerAutoSelectForm.KEY_FALLBACK_MAX_FAILS in fallback)
        assertTrue(BalancerAutoSelectForm.KEY_LEARN in fallback)
        // 空 selectionMode 沿用旧 strategy 路径；显式模式下旧 strategy 菜单不再生效，必须隐藏。
        assertTrue(BalancerAutoSelectForm.legacyStrategyVisible(""))
        assertFalse(BalancerAutoSelectForm.legacyStrategyVisible(BalancerBean.SELECTION_PRIORITY))
    }

    @Test fun autoselectOutboundMembersAreDistinct() {
        val bean = BalancerBean().apply { initializeDefaultValues() }
        BalancerAutoSelectForm.of(bean).copy(selectionMode = BalancerBean.SELECTION_LATENCY).applyTo(bean)
        val out = buildAutoSelectOutbound(
            balancer = bean,
            memberEntities = listOf(entity(1L, "SG-01"), entity(2L, "SG-01")),
            memberTags = listOf("sg", "sg"),
            customTag = "proxy",
            defaultTestUrl = "https://example.com/generate_204",
            cacheKey = "group_1",
        )
        assertEquals(listOf("sg"), out.outbounds)
    }

    @Test fun editedBeanReachesTheAutoselectOutbound() {
        val bean = BalancerBean().apply { initializeDefaultValues() }
        BalancerAutoSelectForm.of(bean).copy(
            selectionMode = BalancerBean.SELECTION_LATENCY,
            balanceEnabled = true,
            balanceIntervalSec = 45,
            interruptOnSwitch = true,
        ).applyTo(bean)
        assertTrue(bean.isAutoSelectMode())
        val out = buildAutoSelectOutbound(
            balancer = bean,
            memberEntities = listOf(entity(1L, "SG-01"), entity(2L, "HK-01")),
            memberTags = listOf("sg", "hk"),
            customTag = "proxy",
            defaultTestUrl = "https://example.com/generate_204",
            cacheKey = "group_1",
        )
        assertEquals("autoselect", out.type)
        assertEquals(BalancerBean.SELECTION_LATENCY, out.selection_mode)
        assertEquals(true, out.balance_enabled)
        assertEquals("45s", out.balance_interval)
        assertEquals(true, out.interrupt_exist_connections)
    }

    @Test fun preferencesScreenExposesTheAutoselectItems() {
        val xml = File("src/main/res/xml/balancer_preferences.xml").readText()
        for (key in BalancerAutoSelectForm.ALL_KEYS) {
            assertTrue("missing preference $key", xml.contains("app:key=\"$key\""))
        }
        val activity = File("src/main/java/io/nekohasekai/sagernet/ui/profile/BalancerSettingsActivity.kt").readText()
        assertTrue(activity.contains("BalancerAutoSelectForm.of(this)"))
        assertTrue(activity.contains("BalancerAutoSelectForm.fromDataStore()"))
    }
}
