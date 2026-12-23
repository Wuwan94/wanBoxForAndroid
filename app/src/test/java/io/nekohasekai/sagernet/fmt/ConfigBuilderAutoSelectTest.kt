package io.nekohasekai.sagernet.fmt

import io.nekohasekai.sagernet.bg.proto.UrlTestCache
import io.nekohasekai.sagernet.database.ProxyEntity
import io.nekohasekai.sagernet.fmt.internal.BalancerBean
import io.nekohasekai.sagernet.fmt.socks.SOCKSBean
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ConfigBuilderAutoSelectTest {

    @Before
    fun clearUrlTestCache() {
        (1L..4L).forEach(UrlTestCache::invalidate)
    }

    private fun seedFresh(entity: ProxyEntity) {
        UrlTestCache.put(entity.id, "https://test.invalid/seed", UrlTestCache.fingerprint(entity), entity.ping.coerceAtLeast(1))
    }

    private fun entity(id: Long, name: String, status: Int = 1, ping: Int = 0): ProxyEntity {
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
            status = status,
            ping = ping,
            socksBean = bean,
        )
    }

    private fun balancer(mode: String): BalancerBean = BalancerBean().apply {
        selectionMode = mode
        initializeDefaultValues()
        // initializeDefaultValues must not clear explicit v8 mode; re-assert for safety.
        selectionMode = mode
    }

    @Test
    fun priorityModeEmitsFieldsWithoutTiersWhenNoTierRules() {
        val bean = balancer(BalancerBean.SELECTION_PRIORITY).apply {
            tolerance = 2
            toleranceUnit = "s"
            interval = 300
        }
        val members = listOf(entity(1L, "SG-01", ping = 50), entity(2L, "HK-01", ping = 80))
        members.forEach(::seedFresh)
        val tags = listOf("sg", "hk")

        val out = buildAutoSelectOutbound(
            balancer = bean,
            memberEntities = members,
            memberTags = tags,
            customTag = "proxy",
            defaultTestUrl = "https://example.com/generate_204",
            cacheKey = "group_1",
        )

        assertEquals("autoselect", out.type)
        assertEquals("proxy", out.tag)
        assertEquals("group_1", out.cache_key)
        assertEquals(BalancerBean.SELECTION_PRIORITY, out.selection_mode)
        assertEquals(listOf("sg", "hk"), out.outbounds)
        assertEquals("https://example.com/generate_204", out.url)
        // wan calculateToleranceMs: 2s -> 2000ms
        assertEquals(2000, out.tolerance)
        assertEquals("300s", out.check_interval)
        assertNull(out.tiers)
        assertEquals(mapOf("sg" to 50, "hk" to 80), out.initial_delays)
    }

    @Test
    fun latencyModeSortsHealthyByPingAndFailedLast() {
        val bean = balancer(BalancerBean.SELECTION_LATENCY)
        val slowHealthy = entity(1L, "slow", status = 1, ping = 200)
        val fastHealthy = entity(2L, "fast", status = 1, ping = 50)
        val failed = entity(3L, "failed", status = 3, ping = 10)
        val untested = entity(4L, "untested", status = 0, ping = 0)
        val members = listOf(slowHealthy, fastHealthy, failed, untested)
        listOf(slowHealthy, fastHealthy, failed).forEach(::seedFresh)
        val tags = listOf("slow", "fast", "failed", "untested")

        val out = buildAutoSelectOutbound(bean, members, tags, defaultTestUrl = "https://example.com/generate_204")

        assertEquals(BalancerBean.SELECTION_LATENCY, out.selection_mode)
        assertEquals(listOf("fast", "slow", "untested", "failed"), out.outbounds)
        // failed (status 3) contributes no initial delay even though ping > 0
        assertEquals(mapOf("slow" to 200, "fast" to 50), out.initial_delays)
    }

    @Test
    fun staleOrUncachedStatusDoesNotSeedDelaysOrOrdering() {
        val first = entity(1L, "slow", status = 1, ping = 200)
        val second = entity(2L, "fast", status = 1, ping = 50)
        val out = buildAutoSelectOutbound(
            balancer(BalancerBean.SELECTION_LATENCY), listOf(first, second), listOf("slow", "fast")
        )
        assertNull(out.initial_delays)
        assertEquals(listOf("slow", "fast"), out.outbounds)
    }

    @Test
    fun priorityModeBuildsTiersAndExcludesFallbackMembers() {
        val bean = balancer(BalancerBean.SELECTION_PRIORITY).apply {
            tierRules = encodeBalancerTierRules(
                listOf(BalancerTierRule("SG", ""), BalancerTierRule("HK", ""))
            )
        }
        val sg = entity(1L, "SG-01", ping = 50)
        val hk = entity(2L, "HK-01", ping = 60)
        val us = entity(3L, "US-01", ping = 70)
        val members = listOf(sg, hk, us)
        val tags = listOf("sg", "hk", "us")

        val out = buildAutoSelectOutbound(bean, members, tags, defaultTestUrl = "https://example.com/generate_204")

        assertEquals(listOf(listOf("sg"), listOf("hk")), out.tiers)
    }

    @Test
    fun fallbackModeClampsMaxFailsAndDisablesBalance() {
        val bean = balancer(BalancerBean.SELECTION_FALLBACK).apply {
            balanceEnabled = true
            fallbackMaxFails = 99
            fallbackAutoRevert = false
        }
        val members = listOf(entity(1L, "a", ping = 10))
        val out = buildAutoSelectOutbound(
            bean, members, listOf("a"), defaultTestUrl = "https://example.com/generate_204"
        )

        assertEquals(BalancerBean.SELECTION_FALLBACK, out.selection_mode)
        assertEquals(false, out.balance_enabled)
        assertEquals(false, out.fallback_auto_revert)
        assertEquals(20, out.fallback_max_fails)
        assertEquals(3000, out.probe_timeout_ms)
        assertTrue(out.learn_from_connections == true)
    }
}
