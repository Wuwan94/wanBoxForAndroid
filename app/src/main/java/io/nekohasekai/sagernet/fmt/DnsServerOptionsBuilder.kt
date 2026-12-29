// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet.fmt

import io.nekohasekai.sagernet.ktx.isIpAddress
import moe.matsuri.nb4a.SingBoxOptions.DNSServerOptions

/**
 * 一条 DNS 地址 → sing-box 1.15 新式 DNS server。从 buildConfig 的局部函数原样移出，
 * 使 dns-direct / dns-remote / 订阅 resolver 的最终 server 选项可以在 JVM 单测中直接断言。
 */
/**
 * dns-direct 的地址归一化（原 buildConfig 局部 normalizeDnsAddress）：
 * 含 userinfo 的地址先被 [requireNoDnsCredentials] 拒绝（复审 P2，失败关闭）；
 * 旧式带端口明文 HTTP DNS（官方内核无明文 HTTP DNS 传输）回退本槽位默认 DoH；
 * 每次构建都向 [notice] 报告本槽位的观察结果（不是旧地址时报告空集合，结束上一轮提醒状态）；
 * 旧 fork 的 "hosts" = 系统解析器，官方内核对应 "local"。
 */
internal fun prepareDirectDnsAddress(address: String, notice: LegacyDnsFallbackNotice): String {
    requireNoDnsCredentials(address, DnsEntryPoint.DIRECT)
    val fallback = legacyPlainHttpDnsFallback(address, DnsEntryPoint.DIRECT)
    notice.observe(DnsEntryPoint.DIRECT, listOfNotNull(address.takeIf { fallback != null }))
    fallback?.let { return it }
    return if (address == "hosts") "local" else address
}

/**
 * 一次构建中实际生效的全部订阅 resolver 地址归一化，返回值与入参一一对应（规则同 dns-direct）。
 * 先对全部条目做凭据检查（任一带 userinfo 即失败关闭，且不留下提醒状态），
 * 再把本次构建的旧式地址集合整体报告给 [notice]：无论多少条，最多一条汇总提醒。
 * 只在非测试构建中调用（forTest 构建不生成订阅 resolver）；集合为空也必须调用。
 */
internal fun prepareSubscriptionResolverAddresses(
    resolvers: List<String>,
    notice: LegacyDnsFallbackNotice,
): List<String> {
    val entry = DnsEntryPoint.SUBSCRIPTION_RESOLVER
    resolvers.forEach { requireNoDnsCredentials(it, entry) }
    val fallbacks = resolvers.map { legacyPlainHttpDnsFallback(it, entry) }
    notice.observe(entry, resolvers.filterIndexed { index, _ -> fallbacks[index] != null })
    return resolvers.mapIndexed { index, address ->
        fallbacks[index] ?: if (address == "hosts") "local" else address
    }
}

/**
 * 远程 DNS 的地址归一化（原 buildConfig 局部 normalizeRemoteDnsAddress）：含 userinfo 先拒绝（复审 P2，
 * 不回退 8.8.8.8 也不回退本机解析）；远程 DNS 必须由节点代访问，
 * 绝不能归一化为本机直解的 local——官方内核下 local/hosts/fakeip 都是本机解析占位符，用作远程即 DNS 泄露。
 * 统一回退为公共 DoH 并经 [warn] 提示用户修改设置（明文 HTTP 回退的提醒同 dns-direct，每次构建报告给 [notice]）。
 */
internal fun prepareRemoteDnsAddress(
    address: String,
    notice: LegacyDnsFallbackNotice,
    warn: (String) -> Unit,
): String {
    requireNoDnsCredentials(address, DnsEntryPoint.REMOTE)
    val fallback = legacyPlainHttpDnsFallback(address, DnsEntryPoint.REMOTE)
    notice.observe(DnsEntryPoint.REMOTE, listOfNotNull(address.takeIf { fallback != null }))
    fallback?.let { return it }
    return when (address) {
        "hosts", "local", "localhost", "fakeip" -> {
            warn("Warning: \"$address\" is not supported as remote DNS and has been replaced with https://8.8.8.8/dns-query. Please update your remote DNS setting.")
            "https://8.8.8.8/dns-query"
        }

        else -> address
    }
}

internal fun buildDnsServerOptions(
    address: String,
    tag: String,
    detour: String? = null,
    domainResolver: String? = null,
    domainStrategy: String? = null
): DNSServerOptions {
    // 复审 P2 兜底：任何调用方都不得生成丢失认证信息的 server。
    requireNoDnsCredentials(address, tag)
    val legacyUpgraded = upgradeLegacyPlainHttpDns(address.trim())
    // 防守：sing-box 1.15 没有明文 HTTP DNS 传输；遗留 http:// 只能进入 https 解析分支，绝不能落入 type = udp。
    // 复审 P3-4 口径（静默升 https，不在此回退/提示）：生成配置的三处调用方（dns-direct、
    // dns-remote、订阅 resolver）都先经 normalizeDnsAddress / normalizeRemoteDnsAddress，
    // 带端口明文 HTTP 已在那里回退本槽位默认 DoH 并去重提示；upgradeLegacyPlainHttpDns 又把
    // 无端口 http:// 升为 https://。能走到这里的 http:// 只剩绕过 normalize 的新调用方，
    // 本函数不知道槽位默认值，故只保证 fail-closed：升 https 后 TLS 握手失败即解析失败，
    // 绝不降级为明文、udp 或本机直解，remote 的 detour 也原样保留。
    val trimmed = if (legacyUpgraded.startsWith("http://", ignoreCase = true)) {
        "https://" + legacyUpgraded.substring(7)
    } else legacyUpgraded
    if (trimmed == "local" || trimmed == "hosts") {
        return DNSServerOptions().apply {
            this.type = "local"
            this.tag = tag
            this.detour = detour
        }
    }
    if (trimmed.startsWith("https://", ignoreCase = true)) {
        val uri = runCatching { java.net.URI(trimmed) }.getOrNull()
        val host = uri?.host ?: trimmed.removePrefix("https://").substringBefore("/").substringBefore(":")
        val port = if (uri != null && uri.port != -1) uri.port else 443
        val path = if (uri != null && !uri.rawPath.isNullOrEmpty()) uri.rawPath else "/dns-query"
        return DNSServerOptions().apply {
            this.type = "https"
            this.tag = tag
            this.server = host
            this.server_port = port
            this.path = path
            this.detour = detour
            if (!host.isIpAddress()) {
                this.domain_resolver = domainResolver
                this.domain_strategy = domainStrategy
            }
        }
    }
    if (trimmed.startsWith("h3://", ignoreCase = true)) {
        val uri = runCatching { java.net.URI(trimmed) }.getOrNull()
        val host = uri?.host ?: trimmed.removePrefix("h3://").substringBefore("/").substringBefore(":")
        val port = if (uri != null && uri.port != -1) uri.port else 443
        val path = if (uri != null && !uri.rawPath.isNullOrEmpty()) uri.rawPath else "/dns-query"
        return DNSServerOptions().apply {
            this.type = "h3"
            this.tag = tag
            this.server = host
            this.server_port = port
            this.path = path
            this.detour = detour
            if (!host.isIpAddress()) {
                this.domain_resolver = domainResolver
                this.domain_strategy = domainStrategy
            }
        }
    }
    if (trimmed.startsWith("tls://", ignoreCase = true)) {
        val uri = runCatching { java.net.URI(trimmed) }.getOrNull()
        val host = uri?.host ?: trimmed.removePrefix("tls://").substringBefore("/").substringBefore(":")
        val port = if (uri != null && uri.port != -1) uri.port else 853
        return DNSServerOptions().apply {
            this.type = "tls"
            this.tag = tag
            this.server = host
            this.server_port = port
            this.detour = detour
            if (!host.isIpAddress()) {
                this.domain_resolver = domainResolver
                this.domain_strategy = domainStrategy
            }
        }
    }
    if (trimmed.startsWith("quic://", ignoreCase = true)) {
        val uri = runCatching { java.net.URI(trimmed) }.getOrNull()
        val host = uri?.host ?: trimmed.removePrefix("quic://").substringBefore("/").substringBefore(":")
        val port = if (uri != null && uri.port != -1) uri.port else 853
        return DNSServerOptions().apply {
            this.type = "quic"
            this.tag = tag
            this.server = host
            this.server_port = port
            this.detour = detour
            if (!host.isIpAddress()) {
                this.domain_resolver = domainResolver
                this.domain_strategy = domainStrategy
            }
        }
    }
    if (trimmed.startsWith("tcp://", ignoreCase = true)) {
        val uri = runCatching { java.net.URI(trimmed) }.getOrNull()
        val host = uri?.host ?: trimmed.removePrefix("tcp://").substringBefore("/").substringBefore(":")
        val port = if (uri != null && uri.port != -1) uri.port else 53
        return DNSServerOptions().apply {
            this.type = "tcp"
            this.tag = tag
            this.server = host
            this.server_port = port
            this.detour = detour
            if (!host.isIpAddress()) {
                this.domain_resolver = domainResolver
                this.domain_strategy = domainStrategy
            }
        }
    }
    val raw = if (trimmed.startsWith("udp://", ignoreCase = true)) trimmed.removePrefix("udp://") else trimmed
    val host: String
    val port: Int
    if (raw.startsWith("[") && raw.contains("]")) {
        host = raw.substringAfter("[").substringBefore("]")
        val after = raw.substringAfter("]")
        port = if (after.startsWith(":") && after.length > 1) after.substring(1).toIntOrNull() ?: 53 else 53
    } else if (raw.contains(":") && raw.indexOf(":") == raw.lastIndexOf(":")) {
        host = raw.substringBefore(":")
        port = raw.substringAfter(":").toIntOrNull() ?: 53
    } else {
        host = raw
        port = 53
    }
    return DNSServerOptions().apply {
        this.type = "udp"
        this.tag = tag
        this.server = host
        this.server_port = port
        this.detour = detour
        if (!host.isIpAddress()) {
            this.domain_resolver = domainResolver
            this.domain_strategy = domainStrategy
        }
    }
}
