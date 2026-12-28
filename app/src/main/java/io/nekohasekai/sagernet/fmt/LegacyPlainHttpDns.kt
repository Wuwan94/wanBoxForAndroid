// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet.fmt

import java.util.concurrent.ConcurrentHashMap

/**
 * 单行旧式明文 HTTP DNS 且带显式端口（例如 http://127.0.0.1:8053/dns-query、http://[::1]:8053/dns-query）。
 *
 * 复审 P3-4：端口只看 host[:port] 部分——先剥离 userinfo（最后一个 `@` 之前），
 * `http://user:pass@host/dns-query` 里的冒号属于 userinfo，不是显式端口。
 */
internal fun isLegacyPlainHttpDnsWithExplicitPort(line: String): Boolean {
    val rest = line.trimStart()
    if (!rest.startsWith("http://", ignoreCase = true)) return false
    val authority = rest.substring(7).takeWhile { it != '/' && it != '?' && it != '#' }
    val hostPort = authority.substringAfterLast('@')
    val afterBracketedHost = if (hostPort.startsWith("[")) {
        val end = hostPort.indexOf(']')
        if (end < 0) hostPort else hostPort.substring(end + 1)
    } else hostPort
    return afterBracketedHost.contains(':')
}

/**
 * Legacy stored `http://` DNS entries are upgraded in place when building; new input is rejected by settings.
 *
 * R3: entries with an explicit port (e.g. `http://127.0.0.1:8053/dns-query`) are NOT
 * upgraded here: they typically point to local/LAN plain-HTTP DNS resolvers that do not
 * speak TLS. They are kept only so callers can recognise them
 * ([isLegacyPlainHttpDnsWithExplicitPort]); before the config is generated,
 * normalizeDnsAddress / normalizeRemoteDnsAddress replace them with the slot's default DoH
 * ([legacyPlainHttpDnsFallback], warning once per slot+address), and buildDnsServer additionally
 * guards the scheme, so an invalid `type = "udp"` server is never produced. Port-less `http://`
 * legacy DoH entries (userinfo included) still upgrade to `https://` unchanged.
 */
internal fun upgradeLegacyPlainHttpDns(raw: String): String = raw.split("\n").joinToString("\n") { line ->
    val leading = line.takeWhile { it.isWhitespace() }
    val rest = line.substring(leading.length)
    if (rest.startsWith("http://", ignoreCase = true) && !isLegacyPlainHttpDnsWithExplicitPort(rest)) {
        leading + "https://" + rest.substring(7)
    } else line
}

/** DNS 槽位与其明文回退目标（回退必须保持 DoH；remote 的节点 detour 由调用方保证）。 */
internal enum class LegacyDnsSlot(val fallbackDoh: String, val settingName: String) {
    DIRECT("https://223.5.5.5/dns-query", "direct DNS"),
    REMOTE("https://8.8.8.8/dns-query", "remote DNS"),
}

/**
 * 复审 P3-3：明文回退提示的进程内去重。同一槽位的同一存量地址只提示一次；
 * 回退本身不受影响，每次 buildConfig 都照常替换。并发 buildConfig 下用
 * ConcurrentHashMap 键集的原子 add 判定「首次」，保证只有一个调用方提示。
 * 地址取自用户设置，条目数有界，不做淘汰；进程重启后会再提示一次。
 */
internal class LegacyDnsFallbackNotice(private val show: (String) -> Unit) {
    private val shown: MutableSet<String> = ConcurrentHashMap.newKeySet()

    fun once(slot: LegacyDnsSlot, address: String, message: String) {
        if (shown.add(slot.name + "\u0000" + address)) show(message)
    }
}

/**
 * 存量带端口明文 HTTP DNS（官方内核无明文 HTTP DNS 传输）：返回本槽位默认 DoH 并经 [notice]
 * 去重提示；其他地址返回 null，由调用方按原逻辑处理。
 */
internal fun legacyPlainHttpDnsFallback(address: String, slot: LegacyDnsSlot, notice: LegacyDnsFallbackNotice): String? {
    if (!isLegacyPlainHttpDnsWithExplicitPort(address)) return null
    notice.once(
        slot, address,
        "Warning: \"$address\" is a plain-HTTP DNS address, which this core does not support; it has been replaced with ${slot.fallbackDoh}. Please change ${slot.settingName} to an https://, tls://, quic:// or udp:// address."
    )
    return slot.fallbackDoh
}
