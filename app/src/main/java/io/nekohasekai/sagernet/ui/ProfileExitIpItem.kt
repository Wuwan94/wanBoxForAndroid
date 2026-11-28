// @author 雾晚
package io.nekohasekai.sagernet.ui

import io.nekohasekai.sagernet.utils.LandingIpInfo

/**
 * 节点卡片测试结果中的「出口 IP」项（F2，参考 Throne 1.4.5 把延迟 / 出口 IP / 速度分列）。
 *
 * 数据只来自仪表盘已有的落地 IP 结果（`LandingIpManager` 的 60 秒缓存，按实际运行节点键入），
 * 不发起任何新请求；只有已连接的当前节点才可能有值，其余节点一律为空缺。
 */
internal data class ProfileExitIpItem(val ip: String, val countryCode: String) {
    fun label(): String = "$countryCode $ip".trim()
}

/** [landing] 必须是按该节点 id 读取的缓存结果；非当前节点或未连接时不展示任何出口 IP。 */
internal fun profileExitIpItem(
    isCurrentProfile: Boolean,
    connected: Boolean,
    landing: LandingIpInfo?,
): ProfileExitIpItem? {
    if (!isCurrentProfile || !connected || landing == null) return null
    val ip = landing.ip.trim()
    if (ip.isEmpty()) return null
    return ProfileExitIpItem(ip = ip, countryCode = landing.countryCode.trim())
}
