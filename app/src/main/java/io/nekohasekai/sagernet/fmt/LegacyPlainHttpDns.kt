// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet.fmt

import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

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
 * ([legacyPlainHttpDnsFallback], warning once per slot for the current setting, redacted), and buildDnsServer additionally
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

/**
 * 明文回退提示的去重（复审 P3-3，v3.0.23-preview.2 复审 P3 收紧）：
 *
 * - 去重只在「当前设置」的生命周期内有效：direct / remote 各只记住当前那一条设置，
 *   改成别的地址再改回来，属于新的设置，会再次提示；订阅 resolver 一次配置可能有多条，
 *   最多记住 [SUBSCRIPTION_CAPACITY] 条，按最近使用淘汰。总保留量上限 [MAX_RETAINED]。
 * - 去重键不保存原始地址：键 = 槽位名 + 本进程随机密钥的 HMAC-SHA256 截断值，
 *   既不含 userinfo / 路径 / 查询，也无法离线由键反推地址；进程重启后会再提示一次。
 * - 回退本身不受影响，每次 buildConfig 都照常替换。并发 buildConfig 下「判定 + 记录」
 *   在同一把锁内完成，同一设置只有一个调用方提示；提示回调在锁外执行。
 */
internal class LegacyDnsFallbackNotice(private val show: (String) -> Unit) {
    private val macKey = ByteArray(32).also { SecureRandom().nextBytes(it) }
    private val retained = HashMap<DnsEntryPoint, LinkedHashMap<String, Unit>>()

    private fun fingerprint(address: String): String {
        val mac = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(macKey, "HmacSHA256")) }
        return mac.doFinal(address.toByteArray(Charsets.UTF_8)).take(12)
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }
    }

    fun once(slot: DnsEntryPoint, address: String, message: String) {
        val key = fingerprint(address)
        val first = synchronized(retained) {
            val perSlot = retained.getOrPut(slot) { LinkedHashMap(4, 0.75f, true) }
            if (perSlot.containsKey(key)) {
                perSlot[key] // 刷新 LRU 次序
                false
            } else {
                perSlot[key] = Unit
                val capacity = capacityOf(slot)
                while (perSlot.size > capacity) perSlot.remove(perSlot.keys.first())
                true
            }
        }
        if (first) show(message)
    }

    /** 测试与诊断用：当前保留的去重键（槽位:指纹），不含任何原始地址内容。 */
    internal fun retainedKeysSnapshot(): List<String> = synchronized(retained) {
        retained.flatMap { (slot, keys) -> keys.keys.map { "${slot.name}:$it" } }
    }

    companion object {
        const val SUBSCRIPTION_CAPACITY = 8
        const val MAX_RETAINED = 1 + 1 + SUBSCRIPTION_CAPACITY

        private fun capacityOf(slot: DnsEntryPoint): Int = when (slot) {
            DnsEntryPoint.DIRECT, DnsEntryPoint.REMOTE -> 1
            DnsEntryPoint.SUBSCRIPTION_RESOLVER -> SUBSCRIPTION_CAPACITY
        }
    }
}

/**
 * 存量带端口明文 HTTP DNS（官方内核无明文 HTTP DNS 传输）：返回本槽位默认 DoH 并经 [notice]
 * 去重提示；其他地址返回 null，由调用方按原逻辑处理。
 */
internal fun legacyPlainHttpDnsFallback(address: String, slot: DnsEntryPoint, notice: LegacyDnsFallbackNotice): String? {
    if (!isLegacyPlainHttpDnsWithExplicitPort(address)) return null
    // 复审 P3：提示只给脱敏地址（scheme + host:port，路径/查询折叠为 /…，userinfo 换成 ***@）。
    notice.once(
        slot, address,
        "Warning: ${slot.settingName} \"${redactDnsAddress(address)}\" is a plain-HTTP DNS address, which this core does not support; it has been replaced with ${slot.fallbackDoh}. Please change ${slot.settingName} to an https://, tls://, quic:// or udp:// address."
    )
    return slot.fallbackDoh
}
