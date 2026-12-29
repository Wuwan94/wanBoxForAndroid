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
 * ([legacyPlainHttpDnsFallback]; the redacted warning is raised per build-observed set, see [LegacyDnsFallbackNotice]), and buildDnsServer additionally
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
 * 明文回退提醒的状态（PR #254 复审：「旧 → 正常 → 旧」漏提醒、≥9 个旧订阅 resolver 反复提醒）。
 *
 * 语义：每个槽位（direct / remote / 订阅 resolver）只记住「上一次构建观察到的旧式地址集合」的指纹，
 * 共 [MAX_RETAINED] = 3 条，与订阅数量无关。
 *
 * - 每次构建都必须对本槽位调用 [observe]，**包括集合为空的情况**：空集合清除该槽位状态，
 *   因此无论旧地址是经设置页、配置导入、备份恢复还是订阅更新被改掉再写回，下一次构建都会重新提醒；
 *   状态只由构建时读到的值驱动，与写入路径无关。
 * - 集合按去重后排序的原始地址计算指纹：重复条目、重排不算变化；增删或改动任一条即为新集合，提醒一次。
 *   订阅 resolver 不论多少条，一次构建最多一条汇总提醒（前 3 条脱敏地址 + 其余数量），不存在逐条
 *   淘汰导致的提醒风暴，也不会因容量而漏掉某条（汇总里给出总数）。
 * - 指纹 = 本进程随机密钥的 HMAC-SHA256 截断值，不含也无法离线反推任何地址、userinfo、路径或查询；
 *   进程重启后会再提醒一次。提醒文本只含 [redactDnsAddress] 的脱敏地址。
 * - buildConfig 在 IO 协程上运行，批量 URL 测试会并发构建：「比较 + 记录」在同一把锁内完成，
 *   同一配置只有一个调用方提醒；提醒回调在锁外执行。forTest 构建不处理订阅 resolver，
 *   也就不观察该槽位，不会把订阅状态误判为「已恢复正常」。
 */
internal class LegacyDnsFallbackNotice(private val show: (String) -> Unit) {
    private val macKey = ByteArray(32).also { SecureRandom().nextBytes(it) }
    private val current = java.util.EnumMap<DnsEntryPoint, String>(DnsEntryPoint::class.java)

    private fun fingerprint(addresses: List<String>): String {
        val mac = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(macKey, "HmacSHA256")) }
        addresses.forEach { address ->
            val bytes = address.toByteArray(Charsets.UTF_8)
            mac.update(bytes.size.toString().toByteArray(Charsets.US_ASCII))
            mac.update(':'.code.toByte())
            mac.update(bytes)
        }
        return mac.doFinal().take(12).joinToString("") { "%02x".format(it.toInt() and 0xff) }
    }

    /** 记录 [slot] 本次构建中被回退的旧式地址（可为空）；与上次观察到的集合不同且非空时提醒一次。 */
    fun observe(slot: DnsEntryPoint, legacyAddresses: Collection<String>) {
        val distinct = legacyAddresses.map { it.trim() }.toSortedSet().toList()
        val key = if (distinct.isEmpty()) null else fingerprint(distinct)
        val changed = synchronized(current) {
            val previous = if (key == null) current.remove(slot) else current.put(slot, key)
            key != null && key != previous
        }
        if (changed) show(legacyPlainHttpDnsWarning(slot, distinct))
    }

    /** 测试与诊断用：当前保留的状态（槽位:指纹），不含任何原始地址内容。 */
    internal fun retainedKeysSnapshot(): List<String> = synchronized(current) {
        current.map { (slot, key) -> "${slot.name}:$key" }
    }

    companion object {
        /** 每个槽位一条：direct、remote、订阅 resolver（汇总）。 */
        val MAX_RETAINED = DnsEntryPoint.entries.size
    }
}

private const val LEGACY_DNS_WARNING_EXAMPLES = 3

/** 提醒文本：一条时给出该脱敏地址；多条时汇总为总数 + 前 [LEGACY_DNS_WARNING_EXAMPLES] 个脱敏地址 + 其余数量。 */
internal fun legacyPlainHttpDnsWarning(slot: DnsEntryPoint, distinct: List<String>): String {
    val fix = "to an https://, tls://, quic:// or udp:// address."
    if (distinct.size == 1) {
        return "Warning: ${slot.settingName} \"${redactDnsAddress(distinct.single())}\" is a plain-HTTP DNS address, " +
            "which this core does not support; it has been replaced with ${slot.fallbackDoh}. " +
            "Please change ${slot.settingName} $fix"
    }
    val groups = distinct.groupBy { redactDnsAddress(it) }.toSortedMap()
    val examples = groups.entries.take(LEGACY_DNS_WARNING_EXAMPLES)
    val more = distinct.size - examples.sumOf { it.value.size }
    val listed = examples.joinToString(", ") { it.key } + if (more > 0) " and $more more" else ""
    return "Warning: ${distinct.size} ${slot.settingName}s use plain-HTTP DNS addresses ($listed), " +
        "which this core does not support; they have been replaced with ${slot.fallbackDoh}. " +
        "Please change them in ${slot.fixHint} $fix"
}

/**
 * 存量带端口明文 HTTP DNS（官方内核无明文 HTTP DNS 传输）：返回本槽位默认 DoH；其他地址返回 null，
 * 由调用方按原逻辑处理。只做判定，提醒由入口按每次构建的集合经 [LegacyDnsFallbackNotice.observe] 发出。
 */
internal fun legacyPlainHttpDnsFallback(address: String, slot: DnsEntryPoint): String? =
    if (isLegacyPlainHttpDnsWithExplicitPort(address)) slot.fallbackDoh else null
