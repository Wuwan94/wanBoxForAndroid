// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet.bg

import io.nekohasekai.sagernet.SagerNet
import io.nekohasekai.sagernet.bg.proto.ProxyInstance
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.ktx.Logs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import java.io.File

/**
 * preview.9 复审 P1-2（方案 A）：Root 模式（含 thin 构建）下 App 进程没有 box，策略组统计
 * 经模块 `/v1/route-trace` 的 group-snapshot / group-check / group-pin 模式由 rootbox 守护
 * 进程内的同一套 StrategyGroupController 提供。
 *
 * 失败一律返回空串（UI 显示不可用），绝不回落到隔离探测冒充已连接快照。
 */
internal object RootStrategyBridge {

    private const val META_FILE = "root_strategy_meta.json"

    private fun metaFile() = File(SagerNet.application.filesDir, META_FILE)

    /** 模块接受配置后记录本代映射；失败只记日志，绝不影响下发结果。 */
    fun record(instance: ProxyInstance, revision: String) {
        runCatching {
            val config = instance.config
            val meta = RootStrategyMeta(
                revision = revision,
                profileId = instance.profile.id,
                profileType = instance.profile.type,
                profileName = instance.profile.displayName(),
                activeStrategyKind = config.activeStrategyKind,
                activeStrategyId = config.activeStrategyId,
                activeStrategyTag = config.activeStrategyTag,
                balancerTagMap = config.balancerTagMap,
                tags = StrategyTagMaps(config.outboundTagProfileMap, config.profileTagMap),
            )
            val target = metaFile()
            val part = File(target.parentFile, "$META_FILE.part")
            part.writeText(meta.toJson())
            if (!part.renameTo(target)) {
                part.delete()
                error("rename failed")
            }
        }.onFailure { Logs.w("RootStrategyBridge: strategy metadata not recorded (${it.javaClass.simpleName})") }
    }

    private fun load(): RootStrategyMeta? = runCatching { RootStrategyMeta.parse(metaFile().readText()) }.getOrNull()

    private fun runningRevision(): String =
        runCatching { runBlocking(Dispatchers.IO) { RootModuleClient.call("status").runningRevision } }.getOrDefault("")

    private fun fetch(mode: String, tag: String, member: String?): String? =
        runBlocking(Dispatchers.IO) { RootModuleClient.routeTrace(tag, "tcp", 1, mode, member) }

    fun snapshot(forceCheck: Boolean): String =
        StrategySnapshotHelper.rootSnapshotJson(load(), runningRevision(), forceCheck, ::fetch)

    fun pin(memberProfileId: Long): String =
        StrategySnapshotHelper.rootPinJson(load(), runningRevision(), memberProfileId, ::fetch) { key, id ->
            DataStore.setStrategyPinnedProfileId(key, id)
        }
}
