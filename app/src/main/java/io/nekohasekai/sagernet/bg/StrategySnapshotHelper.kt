package io.nekohasekai.sagernet.bg

import io.nekohasekai.sagernet.bg.proto.BoxInstance
import io.nekohasekai.sagernet.bg.proto.ProxyInstance
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.database.ProxyEntity
import io.nekohasekai.sagernet.database.SagerDatabase
import io.nekohasekai.sagernet.fmt.TAG_PROXY
import io.nekohasekai.sagernet.ktx.Logs
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

/**
 * Coordinates live strategy-group snapshots, manual checks, strict pinning,
 * and learned-site resets between Go BoxInstance and Android :bg service.
 */
object StrategySnapshotHelper {

    const val ACTION_CLEAR_LEARNED = -2L

    data class ActiveStrategyContext(
        val strategyTag: String,
        val strategyKey: String,
        val kind: String,
        val strategyId: Long,
        val editProfileId: Long,
        val editGroupId: Long,
        val displayGroupName: String,
    )

    internal fun resolveBalancerStrategyTag(
        currentProfileId: Long,
        currentProfileType: Int,
        configActiveStrategyKind: String,
        configActiveStrategyId: Long,
        configActiveStrategyTag: String,
        balancerTagMap: Map<Long, String>,
    ): Pair<Long, String>? {
        return when (currentProfileType) {
            ProxyEntity.TYPE_BALANCER -> {
                if (currentProfileId <= 0L) return null
                val tag = balancerTagMap[currentProfileId]?.takeIf { it.isNotBlank() }
                    ?: if (currentProfileId == configActiveStrategyId) {
                        configActiveStrategyTag.takeIf { it.isNotBlank() }
                    } else {
                        null
                    }
                if (tag.isNullOrBlank()) null else currentProfileId to tag
            }
            ProxyEntity.TYPE_CHAIN -> {
                if (configActiveStrategyKind == "balancer" && configActiveStrategyId > 0L) {
                    val tag = balancerTagMap[configActiveStrategyId]?.takeIf { it.isNotBlank() }
                        ?: configActiveStrategyTag.takeIf { it.isNotBlank() }
                    if (tag.isNullOrBlank()) null else configActiveStrategyId to tag
                } else {
                    null
                }
            }
            else -> null
        }
    }

    fun resolveActiveStrategy(proxy: ProxyInstance): ActiveStrategyContext? {
        if (!proxy.isInitialized()) return null
        val config = proxy.config
        val curProfile = proxy.profile
        return resolveActiveStrategy(
            profileId = curProfile.id,
            profileType = curProfile.type,
            profileDisplayName = { curProfile.displayName() },
            activeStrategyKind = config.activeStrategyKind,
            activeStrategyId = config.activeStrategyId,
            activeStrategyTag = config.activeStrategyTag,
            balancerTagMap = config.balancerTagMap,
        )
    }

    /** preview.9 P1-2：Root 构建按下发配置时记录的映射还原当前策略组。 */
    fun resolveActiveStrategy(meta: RootStrategyMeta): ActiveStrategyContext? = resolveActiveStrategy(
        profileId = meta.profileId,
        profileType = meta.profileType,
        profileDisplayName = { meta.profileName },
        activeStrategyKind = meta.activeStrategyKind,
        activeStrategyId = meta.activeStrategyId,
        activeStrategyTag = meta.activeStrategyTag,
        balancerTagMap = meta.balancerTagMap,
    )

    private fun resolveActiveStrategy(
        profileId: Long,
        profileType: Int,
        profileDisplayName: () -> String,
        activeStrategyKind: String,
        activeStrategyId: Long,
        activeStrategyTag: String,
        balancerTagMap: Map<Long, String>,
    ): ActiveStrategyContext? {
        if (activeStrategyKind == "group" && activeStrategyTag.isNotBlank()) {
            val gid = activeStrategyId
            val grp = if (gid > 0L) runCatching { SagerDatabase.groupDao.getById(gid) }.getOrNull() else null
            return ActiveStrategyContext(
                strategyTag = activeStrategyTag.ifBlank { TAG_PROXY },
                strategyKey = "group_$gid",
                kind = "group",
                strategyId = gid,
                editProfileId = 0L,
                editGroupId = gid,
                displayGroupName = grp?.displayName() ?: activeStrategyTag,
            )
        }
        val resolved = resolveBalancerStrategyTag(
            currentProfileId = profileId,
            currentProfileType = profileType,
            configActiveStrategyKind = activeStrategyKind,
            configActiveStrategyId = activeStrategyId,
            configActiveStrategyTag = activeStrategyTag,
            balancerTagMap = balancerTagMap,
        ) ?: return null
        val (balancerId, tag) = resolved
        val displayName = if (profileType == ProxyEntity.TYPE_BALANCER) {
            profileDisplayName()
        } else {
            val balancerName = runCatching { SagerDatabase.proxyDao.getById(balancerId)?.displayName() }.getOrNull()
            balancerName?.takeIf { it.isNotBlank() } ?: profileDisplayName()
        }
        return ActiveStrategyContext(
            strategyTag = tag,
            strategyKey = "balancer_$balancerId",
            kind = "balancer",
            strategyId = balancerId,
            editProfileId = balancerId,
            editGroupId = 0L,
            displayGroupName = displayName,
        )
    }

    /** 策略组控制面：App 进程 box（全功能构建）或 Root 模块 route-trace 通道（thin）。 */
    internal interface StrategyGroupOps {
        fun snapshot(tag: String): String
        fun check(tag: String): String
        fun pin(tag: String, member: String): Boolean
    }

    private class BoxOps(private val proxy: BoxInstance) : StrategyGroupOps {
        override fun snapshot(tag: String) = runCatching { proxy.box.getGroupSnapshotJSON(tag) }.getOrNull().orEmpty()
        override fun check(tag: String) = runCatching { proxy.box.checkGroupOutboundsJSON(tag) }.getOrNull().orEmpty()
        override fun pin(tag: String, member: String) = runCatching { proxy.box.pinGroupOutbound(tag, member) }.getOrDefault(false)
    }

    /**
     * Root 模块通道：fetch(mode, groupTag, member) 返回 route-trace JSON 或 null（模块不支持/失败）。
     * 只接受 outcome 与请求模式一致、且带 snapshot 对象的应答。
     */
    private class RootOps(private val fetch: (String, String, String?) -> String?) : StrategyGroupOps {
        private fun call(mode: String, tag: String, member: String?): String {
            val raw = runCatching { fetch(mode, tag, member) }.getOrNull() ?: return ""
            val root = runCatching { JSONObject(raw) }.getOrNull() ?: return ""
            if (root.optString("outcome") != mode) return ""
            return root.optJSONObject("snapshot")?.toString().orEmpty()
        }
        override fun snapshot(tag: String) = call("group-snapshot", tag, null)
        override fun check(tag: String) = call("group-check", tag, null)
        override fun pin(tag: String, member: String) = call("group-pin", tag, member).isNotBlank()
    }

    private fun usableMeta(meta: RootStrategyMeta?, runningRevision: String): RootStrategyMeta? =
        meta?.takeIf { runningRevision.isNotBlank() && it.revision == runningRevision }

    /** preview.9 P1-2：thin Root 下的快照/手动检测。meta 缺失或与运行中 revision 不符时返回空。 */
    fun rootSnapshotJson(
        meta: RootStrategyMeta?,
        runningRevision: String,
        forceCheck: Boolean,
        fetch: (String, String, String?) -> String?,
    ): String {
        val usable = usableMeta(meta, runningRevision) ?: return ""
        val ctx = resolveActiveStrategy(usable) ?: return ""
        return snapshotWith(ctx, usable.tags, RootOps(fetch), forceCheck)
    }

    /** preview.9 P1-2：thin Root 下的严格锁定/恢复自动/清空学习。persistPin 仅在模块确认后调用。 */
    fun rootPinJson(
        meta: RootStrategyMeta?,
        runningRevision: String,
        memberProfileId: Long,
        fetch: (String, String, String?) -> String?,
        persistPin: (String, Long) -> Unit,
    ): String {
        val usable = usableMeta(meta, runningRevision) ?: return ""
        val ctx = resolveActiveStrategy(usable) ?: return ""
        return pinWith(ctx, usable.tags, RootOps(fetch), memberProfileId, persistPin)
    }

    private fun BoxInstance.tagMaps() = StrategyTagMaps(config.outboundTagProfileMap, config.profileTagMap)

    fun applyPersistedPin(proxy: BoxInstance) {
        val ctx = (proxy as? ProxyInstance)?.let { resolveActiveStrategy(it) } ?: run {
            if (!proxy.isInitialized()) return
            val cfg = proxy.config
            if (cfg.activeStrategyTag.isBlank()) return
            ActiveStrategyContext(
                strategyTag = cfg.activeStrategyTag,
                strategyKey = "${cfg.activeStrategyKind}_${cfg.activeStrategyId}",
                kind = cfg.activeStrategyKind,
                strategyId = cfg.activeStrategyId,
                editProfileId = if (cfg.activeStrategyKind == "balancer") cfg.activeStrategyId else 0L,
                editGroupId = if (cfg.activeStrategyKind == "group") cfg.activeStrategyId else 0L,
                displayGroupName = cfg.activeStrategyTag,
            )
        }
        val pinnedProfileId = DataStore.getStrategyPinnedProfileId(ctx.strategyKey)
        if (pinnedProfileId <= 0L) return

        val rawJson = runCatching { proxy.box.getGroupSnapshotJSON(ctx.strategyTag) }.getOrNull().orEmpty()
        val targetTag = findMemberTagInRawSnapshot(rawJson, proxy, pinnedProfileId)
        if (targetTag != null && runCatching { proxy.box.pinGroupOutbound(ctx.strategyTag, targetTag) }.getOrDefault(false)) {
            Logs.i("StrategySnapshotHelper: restored strict pin $pinnedProfileId -> $targetTag for ${ctx.strategyKey}")
        } else {
            // Clear stale pin if the member was deleted or filtered out of this strategy group.
            DataStore.setStrategyPinnedProfileId(ctx.strategyKey, 0L)
            Logs.i("StrategySnapshotHelper: cleared stale pin $pinnedProfileId for ${ctx.strategyKey}")
        }
    }

    fun getOrCheckSnapshotJson(proxy: ProxyInstance, forceCheck: Boolean): String {
        val ctx = resolveActiveStrategy(proxy) ?: return ""
        return snapshotWith(ctx, proxy.tagMaps(), BoxOps(proxy), forceCheck)
    }

    fun pinMemberAndSnapshotJson(data: BaseService.Data, memberProfileId: Long): String {
        val proxy = data.proxy ?: return ""
        val ctx = resolveActiveStrategy(proxy) ?: return ""
        return pinWith(ctx, proxy.tagMaps(), BoxOps(proxy), memberProfileId) { key, id ->
            DataStore.setStrategyPinnedProfileId(key, id)
        }
    }

    private fun snapshotWith(
        ctx: ActiveStrategyContext,
        maps: StrategyTagMaps,
        ops: StrategyGroupOps,
        forceCheck: Boolean,
    ): String {
        val raw = if (forceCheck) ops.check(ctx.strategyTag) else ops.snapshot(ctx.strategyTag)
        if (raw.isBlank()) return ""
        return enrichSnapshotJson(raw, maps, ctx)
    }

    private fun pinWith(
        ctx: ActiveStrategyContext,
        maps: StrategyTagMaps,
        ops: StrategyGroupOps,
        memberProfileId: Long,
        persistPin: (String, Long) -> Unit,
    ): String {
        when {
            memberProfileId == ACTION_CLEAR_LEARNED -> {
                if (!ops.pin(ctx.strategyTag, StrategySnapshot.CLEAR_LEARNED_TAG)) return ""
                return snapshotWith(ctx, maps, ops, forceCheck = false)
            }

            memberProfileId <= 0L -> {
                if (!ops.pin(ctx.strategyTag, "")) return ""
                persistPin(ctx.strategyKey, 0L)
            }

            else -> {
                val rawBefore = ops.snapshot(ctx.strategyTag)
                val targetTag = findMemberTagInRawSnapshot(rawBefore, maps, memberProfileId)
                    ?: return enrichSnapshotJson(rawBefore, maps, ctx)
                if (!ops.pin(ctx.strategyTag, targetTag)) {
                    return if (rawBefore.isBlank()) "" else enrichSnapshotJson(rawBefore, maps, ctx)
                }
                persistPin(ctx.strategyKey, memberProfileId)
            }
        }

        // PR-3 Root 适配（偏差，如实标注）：上游此处经 ActiveOutboundTracker（370 行叶子跟踪版）
        // 与 LiveStatsRecorder 更新通知/统计；wan 的 ActiveOutboundTracker 是 55 行会话级名称
        // 映射类、LiveStatsRecorder 不存在。preview.9 P1-2 起 thin Root 经模块 route-trace
        // 通道（group-snapshot/check/pin）走同一套逻辑；核心重启后的锁定恢复仍只在 App 进程 box 路径生效。
        return snapshotWith(ctx, maps, ops, forceCheck = false)
    }

    internal fun findMemberTagInRawSnapshot(
        rawJson: String,
        proxy: BoxInstance,
        memberProfileId: Long,
    ): String? = findMemberTagInRawSnapshot(rawJson, proxy.tagMaps(), memberProfileId)

    internal fun findMemberTagInRawSnapshot(
        rawJson: String,
        maps: StrategyTagMaps,
        memberProfileId: Long,
    ): String? {
        if (memberProfileId <= 0L || rawJson.isBlank()) return null
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return null
        val members = root.optJSONArray("members") ?: return null
        val tagProfileMap = maps.outboundTagProfileMap
        for (i in 0 until members.length()) {
            val item = members.optJSONObject(i) ?: continue
            val tag = item.optString("tag")
            if (tag.isNotBlank() && tagProfileMap[tag] == memberProfileId) {
                return tag
            }
        }
        val fallbackTag = maps.profileTagMap[memberProfileId]
        if (!fallbackTag.isNullOrBlank()) {
            for (i in 0 until members.length()) {
                val item = members.optJSONObject(i) ?: continue
                if (item.optString("tag") == fallbackTag) {
                    return fallbackTag
                }
            }
        }
        return null
    }

    internal fun enrichSnapshotJson(
        rawJson: String,
        proxy: BoxInstance,
        ctx: ActiveStrategyContext,
    ): String = enrichSnapshotJson(rawJson, proxy.tagMaps(), ctx)

    internal fun enrichSnapshotJson(
        rawJson: String,
        maps: StrategyTagMaps,
        ctx: ActiveStrategyContext,
    ): String {
        val raw = runCatching { JSONObject(rawJson) }.getOrNull() ?: return ""
        val rawMembers = raw.optJSONArray("members") ?: JSONArray()
        val tagProfileMap = maps.outboundTagProfileMap
        val reverseProfileTagMap = maps.profileTagMap.entries
            .filter { it.key > 0L }
            .associate { it.value to it.key }

        val memberIds = LinkedHashSet<Long>()
        for (i in 0 until rawMembers.length()) {
            val m = rawMembers.optJSONObject(i) ?: continue
            val tag = m.optString("tag")
            val pid = tagProfileMap[tag] ?: reverseProfileTagMap[tag] ?: 0L
            if (pid > 0L) memberIds.add(pid)
        }
        val entities = if (memberIds.isNotEmpty()) {
            runCatching { SagerDatabase.proxyDao.getEntities(memberIds.toList()).associateBy { it.id } }
                .getOrDefault(emptyMap())
        } else {
            emptyMap()
        }

        val activeTag = raw.optString("activeTag")
        val pinnedTag = raw.optString("pinnedTag")
        var activeProfileId = 0L
        var activeName = ""
        var activeDelay = 0
        var pinnedProfileId = 0L
        var pinnedName = ""
        var computedAvailable = 0

        val enrichedMembers = JSONArray()
        for (i in 0 until rawMembers.length()) {
            val m = rawMembers.optJSONObject(i) ?: continue
            val tag = m.optString("tag")
            val pid = tagProfileMap[tag] ?: reverseProfileTagMap[tag] ?: 0L
            val displayName = entities[pid]?.displayName() ?: tag
            val delay = m.optInt("delay", 0)
            val error = m.optString("error", "")
            val lastCheckMs = m.optLong("lastCheckMs", 0L)
            val role = m.optString("role", "")
            val isActive = (activeTag.isNotBlank() && tag == activeTag) || role == "active"
            val isPinned = pinnedTag.isNotBlank() && tag == pinnedTag
            val checkCount = m.optInt("checkCount", 0)
            val failCount = m.optInt("failCount", 0)
            val suspectUntilMs = m.optLong("suspectUntilMs", 0L)
            val suspectRemainingSec = m.optInt("suspectRemainingSec", 0)
            val tier = m.optInt("tier", 0)

            val memberAvailable = role != "failed" && role != "suspect" && error.isBlank() && delay > 0
            if (memberAvailable) {
                computedAvailable++
            }

            if (isActive) {
                activeProfileId = pid
                activeName = displayName
                activeDelay = if (error.isBlank() && delay > 0) delay else 0
            }
            if (isPinned) {
                pinnedProfileId = pid
                pinnedName = displayName
            }

            enrichedMembers.put(JSONObject().apply {
                put("tag", tag)
                put("profileId", pid)
                put("name", displayName)
                put("delay", delay)
                put("error", error)
                put("lastCheckMs", lastCheckMs)
                put("active", isActive)
                put("pinned", isPinned)
                put("role", role)
                put("checkCount", checkCount)
                put("failCount", failCount)
                put("suspectUntilMs", suspectUntilMs)
                put("suspectRemainingSec", suspectRemainingSec)
                put("tier", tier)
            })
        }

        if (activeName.isBlank() && activeTag.isNotBlank()) {
            activeProfileId = tagProfileMap[activeTag] ?: reverseProfileTagMap[activeTag] ?: 0L
            activeName = entities[activeProfileId]?.displayName() ?: activeTag
        }
        if (pinnedName.isBlank() && pinnedTag.isNotBlank()) {
            pinnedProfileId = tagProfileMap[pinnedTag] ?: reverseProfileTagMap[pinnedTag] ?: 0L
            pinnedName = entities[pinnedProfileId]?.displayName() ?: pinnedTag
        }

        val availCount = raw.optInt("availableCount", -1).takeIf { it >= 0 } ?: computedAvailable
        val totalCount = raw.optInt("totalCount", -1).takeIf { it >= 0 } ?: enrichedMembers.length()

        return JSONObject().apply {
            put("active", true)
            put("strategyKey", ctx.strategyKey)
            put("strategyKind", ctx.kind)
            put("strategyId", ctx.strategyId)
            put("editProfileId", ctx.editProfileId)
            put("editGroupId", ctx.editGroupId)
            put("groupName", ctx.displayGroupName)
            put("groupTag", raw.optString("groupTag", ctx.strategyTag))
            put("strategyType", raw.optString("strategyType", ""))
            put("selectionMode", raw.optString("selectionMode", ""))
            put("balanceEnabled", raw.optBoolean("balanceEnabled", false))
            put("availableCount", availCount)
            put("totalCount", totalCount)
            put("lastSwitchMs", raw.optLong("lastSwitchMs", 0L))
            put("switchReason", raw.optString("switchReason", ""))
            put("nextCheckSec", raw.optInt("nextCheckSec", 0))
            put("learnedSiteCount", raw.optInt("learnedSiteCount", 0))
            put("learnEnabled", raw.optBoolean("learnEnabled", false))
            put("localOffline", raw.optBoolean("localOffline", false))
            put("activeTag", activeTag)
            put("activeProfileId", activeProfileId)
            put("activeName", activeName)
            put("activeDelay", activeDelay)
            put("pinnedTag", pinnedTag)
            put("pinnedProfileId", pinnedProfileId)
            put("pinnedName", pinnedName)
            put("checking", raw.optBoolean("checking", false))
            put("lastCheckMs", raw.optLong("lastCheckMs", 0L))
            put("members", enrichedMembers)
        }.toString()
    }
}
