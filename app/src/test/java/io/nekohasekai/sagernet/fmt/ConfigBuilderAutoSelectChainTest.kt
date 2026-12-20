// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet.fmt

import io.nekohasekai.sagernet.database.ProxyEntity
import io.nekohasekai.sagernet.fmt.internal.BalancerBean
import io.nekohasekai.sagernet.fmt.socks.SOCKSBean
import moe.matsuri.nb4a.SingBoxOptions.RouteOptions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * preview.1 复审 P2-6：锁住 balancer → 顶层 selector → route.final 的静态链路。
 * 真机验证（开一组、连一次、看统计页成员与锁定）仍为待办，本测试只锁配置接线。
 */
class ConfigBuilderAutoSelectChainTest {

    private fun entity(id: Long, name: String, ping: Int): ProxyEntity {
        val bean = SOCKSBean().apply {
            this.name = name
            serverAddress = "198.51.100.$id"
            serverPort = 1080
            initializeDefaultValues()
        }
        return ProxyEntity(
            id = id,
            groupId = 10L,
            type = ProxyEntity.TYPE_SOCKS,
            status = 1,
            ping = ping,
            socksBean = bean,
        )
    }

    @Test
    fun balancerAutoselectWiresThroughTopSelectorToRouteFinal() {
        val balancerTag = "自动择优"
        val balancer = BalancerBean().apply {
            selectionMode = BalancerBean.SELECTION_LATENCY
            initializeDefaultValues()
            selectionMode = BalancerBean.SELECTION_LATENCY
        }
        val members = listOf(entity(1L, "SG-01", ping = 50), entity(2L, "HK-01", ping = 80))
        val autoselect = buildAutoSelectOutbound(
            balancer = balancer,
            memberEntities = members,
            memberTags = listOf("sg", "hk"),
            customTag = balancerTag,
            defaultTestUrl = "https://example.com/generate_204",
        )

        val wiring = planMainProxyWiring(
            mainChainTag = balancerTag,
            selectorMembers = listOf(balancerTag, "other-node"),
            activeStrategyTag = balancerTag,
            buildSelector = true,
            useAutoSelect = false,
            useLoadBalance = false,
        )
        val selector = buildSelectorOutbound(
            defaultTag = balancerTag,
            memberTags = wiring.selectorMembers,
            customTag = TAG_PROXY,
        )
        val outbounds = listOf(selector, autoselect)

        assertTrue(outbounds.any { it.type == "autoselect" && it.tag == balancerTag })
        assertEquals(TAG_PROXY, selector.tag)
        assertTrue(selector.outbounds.contains(balancerTag))

        val route = RouteOptions()
        route.ensureMainRouteFinal(wiring.finalTag)
        assertEquals(TAG_PROXY, route.final_)
        assertEquals(balancerTag, wiring.activeStrategyTag)
        assertEquals(listOf(balancerTag, "other-node"), wiring.selectorMembers)
    }

    @Test
    fun wiringFinalTagFollowsTopLevelSelectorSwitches() {
        val plain = planMainProxyWiring(
            mainChainTag = "node-a",
            selectorMembers = listOf("node-a"),
            activeStrategyTag = "direct-strategy",
            buildSelector = false,
            useAutoSelect = false,
            useLoadBalance = false,
        )
        assertEquals("node-a", plain.finalTag)
        assertTrue(plain.selectorMembers.isEmpty())
        assertEquals("direct-strategy", plain.activeStrategyTag)

        for (wiring in listOf(
            planMainProxyWiring("node-a", listOf("node-a"), "strategy", true, false, false),
            planMainProxyWiring("node-a", listOf("node-a"), "strategy", false, true, false),
            planMainProxyWiring("node-a", listOf("node-a"), "strategy", false, false, true),
        )) {
            assertEquals(TAG_PROXY, wiring.finalTag)
            assertEquals(listOf("node-a"), wiring.selectorMembers)
            assertEquals("strategy", wiring.activeStrategyTag)
        }

        val missingChain = planMainProxyWiring(
            mainChainTag = null,
            selectorMembers = emptyList(),
            activeStrategyTag = "",
            buildSelector = false,
            useAutoSelect = false,
            useLoadBalance = false,
        )
        assertEquals(TAG_PROXY, missingChain.finalTag)
    }

    @Test
    fun configBuilderConsumesEveryMainProxyWiringOutputFromTheTopLevelSnapshot() {
        val builder = File("src/main/java/io/nekohasekai/sagernet/fmt/ConfigBuilder.kt").readText()
        assertTrue(builder.contains("mainProxyWiring.selectorMembers"))
        assertTrue(builder.contains("activeStrategyTag = mainProxyWiring.activeStrategyTag"))
        assertEquals(1, builder.split("balancerTagMap[proxy.id] ?: \"\"").size - 1)
        assertTrue(
            builder.contains(
                "buildSelectorOutbound(tagMap[proxy.id], mainProxyWiring.selectorMembers",
            ),
        )
        assertTrue(!builder.contains("buildSelectorOutbound(tagMap[proxy.id], tagMap.values.toList()"))
    }
}
