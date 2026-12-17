// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet.bg

import org.json.JSONObject

/** 策略组快照里成员 tag ↔ 节点 id 的配置侧映射（取自生成该份配置的 ConfigBuildResult）。 */
data class StrategyTagMaps(
    val outboundTagProfileMap: Map<String, Long>,
    val profileTagMap: Map<Long, String>,
)

/**
 * preview.9 复审 P1-2（方案 A）：thin Root 构建下 App 进程没有 box，下发配置时把
 * 解析策略组所需的映射按模块 revision 记录下来；只有当模块正在运行的 revision 与之
 * 一致时才使用，避免用旧映射去解释新配置（不一致 → 如实显示不可用）。
 * 只含节点 id、出站 tag 与显示名，不含任何凭据。
 */
data class RootStrategyMeta(
    val revision: String,
    val profileId: Long,
    val profileType: Int,
    val profileName: String,
    val activeStrategyKind: String,
    val activeStrategyId: Long,
    val activeStrategyTag: String,
    val balancerTagMap: Map<Long, String>,
    val tags: StrategyTagMaps,
) {
    fun toJson(): String = JSONObject().apply {
        put("schema", SCHEMA)
        put("revision", revision)
        put("profileId", profileId)
        put("profileType", profileType)
        put("profileName", profileName)
        put("activeStrategyKind", activeStrategyKind)
        put("activeStrategyId", activeStrategyId)
        put("activeStrategyTag", activeStrategyTag)
        put("balancerTagMap", longKeyed(balancerTagMap))
        put("profileTagMap", longKeyed(tags.profileTagMap))
        put("outboundTagProfileMap", JSONObject().apply { tags.outboundTagProfileMap.forEach { (k, v) -> put(k, v) } })
    }.toString()

    companion object {
        private const val SCHEMA = 1
        private val REVISION = Regex("[a-f0-9]{64}")

        private fun longKeyed(map: Map<Long, String>) = JSONObject().apply { map.forEach { (k, v) -> put(k.toString(), v) } }

        private fun JSONObject.longKeyedMap(name: String): Map<Long, String> {
            val obj = optJSONObject(name) ?: return emptyMap()
            val out = LinkedHashMap<Long, String>()
            for (key in obj.keys()) {
                val id = key.toLongOrNull() ?: continue
                out[id] = obj.optString(key)
            }
            return out
        }

        fun parse(text: String): RootStrategyMeta? = runCatching {
            val root = JSONObject(text)
            require(root.optInt("schema") == SCHEMA)
            val revision = root.getString("revision")
            require(revision.matches(REVISION))
            val outbound = root.optJSONObject("outboundTagProfileMap")
            val outboundMap = LinkedHashMap<String, Long>()
            if (outbound != null) for (key in outbound.keys()) outboundMap[key] = outbound.getLong(key)
            RootStrategyMeta(
                revision = revision,
                profileId = root.getLong("profileId"),
                profileType = root.getInt("profileType"),
                profileName = root.optString("profileName"),
                activeStrategyKind = root.optString("activeStrategyKind"),
                activeStrategyId = root.optLong("activeStrategyId"),
                activeStrategyTag = root.optString("activeStrategyTag"),
                balancerTagMap = root.longKeyedMap("balancerTagMap"),
                tags = StrategyTagMaps(outboundMap, root.longKeyedMap("profileTagMap")),
            )
        }.getOrNull()
    }
}
