// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet.fmt

/**
 * 生成 DNS server 的三个入口。settingName / fixHint 只用于提示用户去哪里改设置；
 * fallbackDoh 是存量带端口明文 HTTP DNS 的本槽位回退（必须保持 DoH，remote 的节点 detour 由调用方保证）。
 */
internal enum class DnsEntryPoint(val settingName: String, val fallbackDoh: String, val fixHint: String) {
    DIRECT("direct DNS", "https://223.5.5.5/dns-query", "Settings → direct DNS"),
    REMOTE("remote DNS", "https://8.8.8.8/dns-query", "Settings → remote DNS"),
    SUBSCRIPTION_RESOLVER(
        "subscription DNS resolver",
        "https://223.5.5.5/dns-query",
        "the subscription group's DNS resolver (update or re-import the subscription)",
    ),
}

/**
 * 复审 P2：DNS 地址含 userinfo（user[:pass]@）时拒绝生成配置。
 *
 * 依据（已核对 sing-box v1.15.0-beta.6 源码 dns/transport/https.go 与旧 sing-dns transport_https.go）：
 * DoH 请求走 http.RoundTripper.RoundTrip，URL 中的 userinfo 从不转成 Authorization 头——
 * 旧内核同样从未发送；h3/tls/quic/tcp/udp 也没有任何承载凭据的字段。内核虽支持 https server 的
 * `headers`，但 RFC 8484 未定义 userinfo 认证，凭猜测改写成 Basic 头等于向服务器发送一种它从未
 * 收到过的凭据形式，故不采用。消息只含脱敏地址（见 [redactDnsAddress]），不含用户名、密码、路径或查询。
 */
internal class UnsupportedDnsCredentialsException(message: String) : IllegalArgumentException(message)

/**
 * UI 展示用（preview.3 复审 PR-2）：错误链上若有 DNS 凭据失败关闭，返回它自带的脱敏原因（含槽位名与
 * `***@host`，不含 userinfo/路径/查询）；否则 null，交回稳定错误码路径。Root 主路径的
 * RootModuleErrors.message 以此识别，不靠消息前缀猜。
 */
internal fun dnsCredentialsFailureDetail(error: Throwable): String? =
    generateSequence(error) { it.cause }.filterIsInstance<UnsupportedDnsCredentialsException>().firstOrNull()
        ?.message?.takeIf { it.isNotBlank() }

/** `scheme://authority...` 的 scheme 与 authority（到第一个 / ? # 为止）；非 URL 形式返回 null。 */
private fun dnsUrlParts(address: String): Pair<String, String>? {
    val trimmed = address.trim()
    val sep = trimmed.indexOf("://")
    if (sep <= 0) return null
    val scheme = trimmed.substring(0, sep)
    if (!scheme.first().isLetter() || !scheme.all { it.isLetterOrDigit() || it == '+' || it == '-' || it == '.' }) return null
    val authority = trimmed.substring(sep + 3).takeWhile { it != '/' && it != '?' && it != '#' }
    return scheme.lowercase() to authority
}

/** 地址的 authority 段是否带 userinfo；`@` 只出现在路径、查询或片段里不算。 */
internal fun dnsAddressHasUserInfo(address: String): Boolean = dnsUrlParts(address)?.second?.contains('@') == true

/**
 * 可展示的脱敏地址：只保留 scheme、host[:port]；userinfo 换成 `***@`，路径/查询/片段统一折叠为 `/…`。
 * 例：`https://u:p@dns.example:8443/q?token=x` 显示为 scheme `https`、`***@dns.example:8443` 与 `/…`。
 */
internal fun redactDnsAddress(address: String): String {
    val trimmed = address.trim()
    val parts = dnsUrlParts(trimmed)
    if (parts == null) {
        val head = trimmed.takeWhile { it != '/' && it != '?' && it != '#' }
        val host = head.substringAfterLast('@')
        val marker = if (head.contains('@')) "***@" else ""
        return marker + host + if (head.length < trimmed.length) "/…" else ""
    }
    val (scheme, authority) = parts
    val marker = if (authority.contains('@')) "***@" else ""
    val rest = trimmed.substring(trimmed.indexOf("://") + 3 + authority.length)
    val suffix = if (rest.isEmpty() || rest == "/") "" else "/…"
    return "$scheme://$marker${authority.substringAfterLast('@')}$suffix"
}

/** 入口级检查：带凭据即抛出，不回退、不剥离、不降级。 */
internal fun requireNoDnsCredentials(address: String, entry: DnsEntryPoint) {
    if (!dnsAddressHasUserInfo(address)) return
    throw UnsupportedDnsCredentialsException(
        "${entry.settingName}: the address ${redactDnsAddress(address)} contains a username or password, " +
            "which the DNS core cannot send. The connection was not started (no fallback to another server, " +
            "plain HTTP or local resolution). Remove the user:password@ part in ${entry.fixHint}, " +
            "or use a DNS server that needs no login."
    )
}

/** 兜底检查：绕过入口归一化的新调用方也失败关闭（只知道 tag）。 */
internal fun requireNoDnsCredentials(address: String, tag: String) {
    if (!dnsAddressHasUserInfo(address)) return
    throw UnsupportedDnsCredentialsException(
        "DNS server \"$tag\": the address ${redactDnsAddress(address)} contains a username or password, " +
            "which the DNS core cannot send. Remove the user:password@ part from the DNS setting."
    )
}
