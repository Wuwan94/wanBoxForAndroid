package io.nekohasekai.sagernet.bg

import io.nekohasekai.sagernet.database.ProxyEntity
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * preview.9 复审 P1-2（方案 A）：thin Root 构建下，策略组统计经 Root 模块
 * route-trace 通道获取，App 侧用下发配置时记录的映射还原成员身份。
 */
class RootStrategySnapshotTest {

    private val meta = RootStrategyMeta(
        revision = "a".repeat(64),
        profileId = 7L,
        profileType = ProxyEntity.TYPE_BALANCER,
        profileName = "自动择优",
        activeStrategyKind = "balancer",
        activeStrategyId = 7L,
        activeStrategyTag = "自动择优",
        balancerTagMap = mapOf(7L to "自动择优"),
        tags = StrategyTagMaps(
            outboundTagProfileMap = mapOf("hk-1" to 11L, "jp-1" to 12L),
            profileTagMap = mapOf(11L to "hk-1", 12L to "jp-1"),
        ),
    )

    /** 模拟模块 route-trace 通道：只认 meta 里的组，pin 只接受真实成员。 */
    private class FakeChannel(var pinned: String = "") {
        val calls = mutableListOf<Triple<String, String, String?>>()
        fun snapshot(tag: String) = JSONObject()
            .put("groupTag", tag)
            .put("activeTag", "hk-1")
            .put("pinnedTag", pinned)
            .put("members", org.json.JSONArray()
                .put(JSONObject().put("tag", "hk-1").put("delay", 80))
                .put(JSONObject().put("tag", "jp-1").put("delay", 120)))

        fun fetch(mode: String, tag: String, member: String?): String? {
            calls += Triple(mode, tag, member)
            if (tag != "自动择优") return null
            if (mode == "group-pin") {
                if (member != "" && member != "hk-1" && member != "jp-1" && member != StrategySnapshot.CLEAR_LEARNED_TAG) return null
                if (member != StrategySnapshot.CLEAR_LEARNED_TAG) pinned = member.orEmpty()
            }
            return JSONObject().put("outcome", mode).put("target", tag).put("snapshot", snapshot(tag)).toString()
        }
    }

    @Test
    fun metaSurvivesSerialization() {
        assertEquals(meta, RootStrategyMeta.parse(meta.toJson()))
        assertNull(RootStrategyMeta.parse("not json"))
        assertNull(RootStrategyMeta.parse(meta.toJson().replace(meta.revision, "short")))
    }

    @Test
    fun rootSnapshotIsEnrichedFromRecordedTagMaps() {
        val channel = FakeChannel()
        val json = StrategySnapshotHelper.rootSnapshotJson(meta, meta.revision, forceCheck = false, fetch = channel::fetch)
        val snap = JSONObject(json)
        assertTrue(snap.getBoolean("active"))
        assertEquals("balancer_7", snap.getString("strategyKey"))
        assertEquals(11L, snap.getLong("activeProfileId"))
        val members = snap.getJSONArray("members")
        assertEquals(2, members.length())
        assertEquals(12L, members.getJSONObject(1).getLong("profileId"))
        assertEquals(listOf(Triple("group-snapshot", "自动择优", null)), channel.calls)
    }

    @Test
    fun manualCheckUsesTheCheckEndpoint() {
        val channel = FakeChannel()
        StrategySnapshotHelper.rootSnapshotJson(meta, meta.revision, forceCheck = true, fetch = channel::fetch)
        assertEquals("group-check", channel.calls.single().first)
    }

    @Test
    fun staleOrMissingMetaNeverQueriesTheModule() {
        val channel = FakeChannel()
        assertEquals("", StrategySnapshotHelper.rootSnapshotJson(meta, "b".repeat(64), false, channel::fetch))
        assertEquals("", StrategySnapshotHelper.rootSnapshotJson(null, meta.revision, false, channel::fetch))
        assertTrue(channel.calls.isEmpty())
    }

    @Test
    fun moduleWithoutTheEndpointYieldsEmptySnapshot() {
        assertEquals("", StrategySnapshotHelper.rootSnapshotJson(meta, meta.revision, false) { _, _, _ -> null })
    }

    @Test
    fun pinMapsProfileToMemberTagAndPersistsOnlyOnSuccess() {
        val channel = FakeChannel()
        val persisted = mutableListOf<Pair<String, Long>>()
        val json = StrategySnapshotHelper.rootPinJson(meta, meta.revision, 12L, channel::fetch) { key, id -> persisted += key to id }
        assertEquals("jp-1", channel.pinned)
        assertEquals(listOf("balancer_7" to 12L), persisted)
        assertEquals(12L, JSONObject(json).getLong("pinnedProfileId"))
        assertTrue(channel.calls.any { it == Triple("group-pin", "自动择优", "jp-1") })
    }

    @Test
    fun pinOfUnknownProfileDoesNotReachTheModule() {
        val channel = FakeChannel()
        val persisted = mutableListOf<Pair<String, Long>>()
        StrategySnapshotHelper.rootPinJson(meta, meta.revision, 99L, channel::fetch) { key, id -> persisted += key to id }
        assertFalse(channel.calls.any { it.first == "group-pin" })
        assertTrue(persisted.isEmpty())
        assertEquals("", channel.pinned)
    }

    @Test
    fun restoreAutoUnpinsAndClearsPersistedPin() {
        val channel = FakeChannel(pinned = "jp-1")
        val persisted = mutableListOf<Pair<String, Long>>()
        StrategySnapshotHelper.rootPinJson(meta, meta.revision, 0L, channel::fetch) { key, id -> persisted += key to id }
        assertEquals("", channel.pinned)
        assertEquals(listOf("balancer_7" to 0L), persisted)
    }

    @Test
    fun clearLearnedUsesTheReservedTagWithoutTouchingPins() {
        val channel = FakeChannel(pinned = "jp-1")
        val persisted = mutableListOf<Pair<String, Long>>()
        val json = StrategySnapshotHelper.rootPinJson(meta, meta.revision, StrategySnapshotHelper.ACTION_CLEAR_LEARNED, channel::fetch) { key, id -> persisted += key to id }
        assertNotNull(JSONObject(json))
        assertTrue(channel.calls.any { it == Triple("group-pin", "自动择优", StrategySnapshot.CLEAR_LEARNED_TAG) })
        assertEquals("jp-1", channel.pinned)
        assertTrue(persisted.isEmpty())
    }

    @Test
    fun rejectedPinLeavesPersistedStateUntouched() {
        val persisted = mutableListOf<Pair<String, Long>>()
        var pinCalls = 0
        val fetch = { mode: String, tag: String, member: String? ->
            if (mode == "group-pin") { pinCalls++; null } else FakeChannel().fetch(mode, tag, member)
        }
        StrategySnapshotHelper.rootPinJson(meta, meta.revision, 11L, fetch) { key, id -> persisted += key to id }
        assertEquals(1, pinCalls)
        assertTrue(persisted.isEmpty())
    }
}
