// @author 雾晚
package io.nekohasekai.sagernet.utils

import io.nekohasekai.sagernet.SagerNet
import io.nekohasekai.sagernet.bg.ExitQueryGate
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.ktx.Logs
import io.nekohasekai.sagernet.ktx.USER_AGENT
import io.nekohasekai.sagernet.ktx.isIpAddress
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.net.InetAddress
import java.util.Locale

data class LandingIpInfo(
    val ip: String,
    val country: String,
    val countryCode: String,
    val countryFlag: String,
    val city: String,
    val region: String,
    val isp: String,
    val org: String,
    val asn: String,
    val durationMs: Long,
    val queryTimestamp: Long = System.currentTimeMillis(),
) {
    val briefText: String
        get() = if (durationMs > 0) {
            "$countryFlag $countryCode $ip · HTTP 握手 ${durationMs} 毫秒".trim()
        } else {
            "$countryFlag $countryCode $ip".trim()
        }

    val locationText: String
        get() {
            val parts = mutableListOf<String>()
            if (country.isNotBlank()) parts.add(country)
            if (city.isNotBlank() && city != country) parts.add(city)
            val base = parts.joinToString(" · ")
            return if (countryCode.isNotBlank()) "$countryFlag $base ($countryCode)" else "$countryFlag $base"
        }
}

// PR-3: 任意 IP 的归属地/ASN 描述（上游同名数据类，供 NodeTopologyPopup 展示）。
data class ConnectionIpGeo(
    val ip: String,
    val asn: String,
    val location: String,
    val org: String,
    val isPrivate: Boolean,
    val source: String = "",
    val queryTimestamp: Long = 0L,
)

object LandingIpManager {

    // @author 雾晚: one query owner, monotonic TTL, and invalidation across background/reload.
    private val cache = LandingIpCache()
    private val queries = Mutex()
    @Volatile private var isQuerying = false
    private val gate = ExitQueryGate({ SagerNet.isProfileSwitching }, cache::clear)
    val exitGeneration get() = gate.generation
    fun clearCache() = gate.invalidate()
    // B1/O9a: 缓存按“实际在跑的节点”（currentProfile）键入，而不是按选中项
    //（selectedProxy）。组内成员切换时 selectedProxy（组 id）不变、currentProfile
    //（成员 id）变了，按 selectedProxy 读会在 60 秒 TTL 内返回旧成员的出口 IP。
    fun getCachedInfo(): LandingIpInfo? = gate.ifCurrent(exitGeneration) { cache.get(DataStore.currentProfile) }
    /** 只读：该节点自己的未过期落地 IP 结果；不触发查询。 */
    fun getCachedInfoFor(profileId: Long): LandingIpInfo? = gate.ifCurrent(exitGeneration) { cache.get(profileId) }
    fun isCurrentlyQuerying(): Boolean = isQuerying
    fun updateCachedDuration(duration: Long) = cache.duration(duration)

    private fun isPrivateOrLocalIp(ip: String): Boolean {
        if (!ip.isIpAddress()) return false
        return try {
            val addr = InetAddress.getByName(ip)
            if (addr.isAnyLocalAddress || addr.isLoopbackAddress || addr.isLinkLocalAddress ||
                addr.isSiteLocalAddress || addr.isMulticastAddress
            ) {
                return true
            }
            val bytes = addr.address
            if (bytes.size == 4) {
                val b0 = bytes[0].toInt() and 0xFF
                val b1 = bytes[1].toInt() and 0xFF
                // 100.64.0.0/10 (CGNAT), 198.18.0.0/15 (FakeIP / Benchmarking), 169.254.0.0/16
                (b0 == 100 && b1 in 64..127) ||
                    (b0 == 198 && (b1 == 18 || b1 == 19)) ||
                    (b0 == 169 && b1 == 254)
            } else if (bytes.size == 16) {
                val b0 = bytes[0].toInt() and 0xFF
                // fc00::/7 (Unique Local Address)
                (b0 and 0xFE) == 0xFC
            } else {
                false
            }
        } catch (_: Throwable) {
            false
        }
    }

    // PR-3 (wanBox 适配): 上游 lookupIpGeo 通过 ip-locate/geojs/ipapi 竞速查询任意 IP
    // 的归属地/ASN。本仓现有 fetch* 只查本机出口 IP，任意 IP 归属查询整体属 PR-4 落地
    // 升级范围；此处仅处理内网/本地地址（与上游同语义），公网 IP 返回 null——拓扑弹窗
    // 据此不展示归属行，绝不伪造地点/运营商。allowDirectLookup 参数仅为上游签名兼容。
    suspend fun lookupIpGeo(rawIp: String, allowDirectLookup: Boolean = false): ConnectionIpGeo? {
        val cleanIp = rawIp.trim().removePrefix("[").removeSuffix("]").substringBefore("%").trim()
        if (cleanIp.isEmpty() || !cleanIp.isIpAddress()) return null
        if (isPrivateOrLocalIp(cleanIp)) {
            return ConnectionIpGeo(cleanIp, "", "局域网 / 内网地址", "", isPrivate = true)
        }
        return null
    }

    fun countryCodeToFlagEmoji(countryCode: String?): String {
        if (countryCode == null || countryCode.length != 2) return "🌐"
        val code = countryCode.uppercase()
        if (!code[0].isLetter() || !code[1].isLetter()) return "🌐"
        val firstChar = Character.codePointAt(code, 0) - 0x41 + 0x1F1E6
        val secondChar = Character.codePointAt(code, 1) - 0x41 + 0x1F1E6
        return String(Character.toChars(firstChar)) + String(Character.toChars(secondChar))
    }

    private fun localizeCountry(countryCode: String, fallbackName: String): String {
        if (countryCode.length != 2) return fallbackName
        return runCatching {
            Locale("", countryCode.uppercase()).getDisplayCountry(Locale.getDefault()).takeIf { it.isNotBlank() }
        }.getOrNull() ?: fallbackName
    }

    fun parseProfileRegion(name: String): Pair<String, String> {
        if (name.isBlank()) return Pair("🌐", "节点出口")
        // Check if name contains Regional Indicator Symbol flag emoji (e.g. 🇺🇸, 🇭🇰)
        for (i in 0 until name.length - 1) {
            val cp1 = name.codePointAt(i)
            if (cp1 in 0x1F1E6..0x1F1FF) {
                val charCount1 = Character.charCount(cp1)
                if (i + charCount1 < name.length) {
                    val cp2 = name.codePointAt(i + charCount1)
                    if (cp2 in 0x1F1E6..0x1F1FF) {
                        val flag = String(Character.toChars(cp1)) + String(Character.toChars(cp2))
                        val c1 = (cp1 - 0x1F1E6 + 'A'.code).toChar()
                        val c2 = (cp2 - 0x1F1E6 + 'A'.code).toChar()
                        val code = "$c1$c2"
                        return Pair(flag, code)
                    }
                }
            }
        }
        val lower = name.lowercase()
        return when {
            lower.contains("香港") || lower.contains("hk") || lower.contains("hong kong") -> Pair("🇭🇰", "HK")
            lower.contains("日本") || lower.contains("jp") || lower.contains("japan") || lower.contains("东京") || lower.contains("大阪") -> Pair("🇯🇵", "JP")
            lower.contains("美国") || lower.contains("us") || lower.contains("united states") || lower.contains("洛杉矶") || lower.contains("硅谷") -> Pair("🇺🇸", "US")
            lower.contains("台湾") || lower.contains("tw") || lower.contains("taiwan") || lower.contains("台北") -> Pair("🇹🇼", "TW")
            lower.contains("新加坡") || lower.contains("sg") || lower.contains("singapore") || lower.contains("狮城") -> Pair("🇸🇬", "SG")
            lower.contains("韩国") || lower.contains("kr") || lower.contains("korea") || lower.contains("首尔") -> Pair("🇰🇷", "KR")
            lower.contains("英国") || lower.contains("uk") || lower.contains("gb") || lower.contains("united kingdom") || lower.contains("伦敦") -> Pair("🇬🇧", "GB")
            lower.contains("德国") || lower.contains("de") || lower.contains("germany") || lower.contains("法兰克福") -> Pair("🇩🇪", "DE")
            lower.contains("法国") || lower.contains("fr") || lower.contains("france") || lower.contains("巴黎") -> Pair("🇫🇷", "FR")
            lower.contains("加拿大") || lower.contains("ca") || lower.contains("canada") -> Pair("🇨🇦", "CA")
            lower.contains("澳大利亚") || lower.contains("au") || lower.contains("australia") || lower.contains("悉尼") -> Pair("🇦🇺", "AU")
            lower.contains("俄罗斯") || lower.contains("ru") || lower.contains("russia") || lower.contains("莫斯科") -> Pair("🇷🇺", "RU")
            lower.contains("土耳其") || lower.contains("tr") || lower.contains("turkey") -> Pair("🇹🇷", "TR")
            lower.contains("阿根廷") || lower.contains("ar") || lower.contains("argentina") -> Pair("🇦🇷", "AR")
            lower.contains("印度") || lower.contains("in") || lower.contains("india") -> Pair("🇮🇳", "IN")
            lower.contains("中国") || lower.contains("cn") || lower.contains("china") -> Pair("🇨🇳", "CN")
            else -> Pair("🌐", "节点出口")
        }
    }

    fun getProfileFallbackDisplay(profileId: Long): String {
        val profile = runCatching {
            io.nekohasekai.sagernet.database.ProfileManager.getProfile(profileId)
        }.getOrNull()
        val name = profile?.displayName().orEmpty()
        val (flag, region) = parseProfileRegion(name)
        return "$flag $region (点击重试)"
    }

    private suspend fun fetchIpWhoIs(client: LandingIpHttp, ua: String, startTime: Long): LandingIpInfo? {
        try {
            val body = client.text("https://ipwho.is/", ua)
            val json = JSONObject(body)
            if (json.optBoolean("success", false)) {
                val ip = json.optString("ip").trim()
                if (ip.isNotBlank()) {
                    val countryCode = json.optString("country_code").uppercase()
                    val rawCountry = json.optString("country")
                    val country = localizeCountry(countryCode, rawCountry)
                    val flag = countryCodeToFlagEmoji(countryCode)
                    val city = json.optString("city")
                    val region = json.optString("region")
                    val conn = json.optJSONObject("connection")
                    val isp = conn?.optString("isp").orEmpty()
                    val org = conn?.optString("org").orEmpty()
                    val asnNum = conn?.optInt("asn", 0) ?: 0
                    val asn = if (asnNum > 0) "AS$asnNum $org".trim() else org
                    val cost = ((System.nanoTime() - startTime) / 1_000_000L).coerceAtLeast(0L)

                    return LandingIpInfo(
                        ip = ip,
                        country = country,
                        countryCode = countryCode,
                        countryFlag = flag,
                        city = city,
                        region = region,
                        isp = isp,
                        org = org,
                        asn = asn,
                        durationMs = cost,
                    )
                }
            }
        } catch (e: CancellationException) { throw e }
          catch (e: Exception) { Logs.w("Landing IP fetchIpWhoIs failed (${e.javaClass.simpleName})") }
        return null
    }

    private suspend fun fetchIpSb(client: LandingIpHttp, ua: String, startTime: Long): LandingIpInfo? {
        try {
            val body = client.text("https://api.ip.sb/geoip", ua)
            val json = JSONObject(body)
            val ip = json.optString("ip").trim()
            if (ip.isNotBlank()) {
                val countryCode = json.optString("country_code").uppercase()
                val rawCountry = json.optString("country")
                val country = localizeCountry(countryCode, rawCountry)
                val flag = countryCodeToFlagEmoji(countryCode)
                val city = json.optString("city")
                val region = json.optString("region")
                val isp = json.optString("isp")
                val asnOrg = json.optString("asn_organization")
                val asnNum = json.optInt("asn", 0)
                val asn = if (asnNum > 0) "AS$asnNum $asnOrg".trim() else asnOrg
                val cost = ((System.nanoTime() - startTime) / 1_000_000L).coerceAtLeast(0L)

                return LandingIpInfo(
                    ip = ip,
                    country = country,
                    countryCode = countryCode,
                    countryFlag = flag,
                    city = city,
                    region = region,
                    isp = isp,
                    org = json.optString("organization"),
                    asn = asn,
                    durationMs = cost,
                )
            }
        } catch (e: CancellationException) { throw e }
          catch (e: Exception) { Logs.w("Landing IP fetchIpSb failed (${e.javaClass.simpleName})") }
        return null
    }

    private suspend fun fetchCloudflare(client: LandingIpHttp, ua: String, startTime: Long): LandingIpInfo? {
        try {
            val body = client.text("https://cloudflare.com/cdn-cgi/trace", ua)
            var cfIp = ""
            var cfLoc = ""
            var cfColo = ""
            for (line in body.lines()) {
                val trimmed = line.trim()
                if (trimmed.startsWith("ip=")) cfIp = trimmed.substring(3).trim()
                else if (trimmed.startsWith("loc=")) cfLoc = trimmed.substring(4).trim().uppercase()
                else if (trimmed.startsWith("colo=")) cfColo = trimmed.substring(5).trim().uppercase()
            }
            if (cfIp.isNotBlank() && cfLoc.isNotBlank()) {
                val countryCode = cfLoc
                val flag = countryCodeToFlagEmoji(countryCode)
                val country = localizeCountry(countryCode, countryCode)
                val cost = ((System.nanoTime() - startTime) / 1_000_000L).coerceAtLeast(0L)

                return LandingIpInfo(
                    ip = cfIp,
                    country = country,
                    countryCode = countryCode,
                    countryFlag = flag,
                    city = if (cfColo.isNotBlank()) "Cloudflare ($cfColo)" else "",
                    region = "",
                    isp = "Cloudflare Edge",
                    org = "Cloudflare Anycast",
                    asn = if (cfColo.isNotBlank()) "Cloudflare $cfColo" else "Cloudflare",
                    durationMs = cost,
                )
            }
        } catch (e: CancellationException) { throw e }
          catch (e: Exception) { Logs.w("Landing IP fetchCloudflare failed (${e.javaClass.simpleName})") }
        return null
    }

    private suspend fun fetchIpify(client: LandingIpHttp, ua: String, startTime: Long): LandingIpInfo? {
        try {
            val body = client.text("https://api.ipify.org?format=json", ua)
            val json = JSONObject(body)
            val ip = json.optString("ip").trim()
            if (ip.isNotBlank()) {
                val cost = ((System.nanoTime() - startTime) / 1_000_000L).coerceAtLeast(0L)
                return LandingIpInfo(
                    ip = ip,
                    country = "",
                    countryCode = "",
                    countryFlag = "🌐",
                    city = "",
                    region = "",
                    isp = "",
                    org = "",
                    asn = "",
                    durationMs = cost,
                )
            }
        } catch (e: CancellationException) { throw e }
          catch (e: Exception) { Logs.w("Landing IP fetchIpify failed (${e.javaClass.simpleName})") }
        return null
    }

    suspend fun queryLandingIp(
        profileId: Long,
        forceRefresh: Boolean = false,
        onUpdate: ((LandingIpInfo) -> Unit)? = null,
    ): Result<LandingIpInfo> = withContext(Dispatchers.IO) {
        fun matchesExit() = DataStore.serviceState.connected && DataStore.currentProfile == profileId && !SagerNet.isProfileSwitching
        if (!matchesExit()) {
            return@withContext Result.failure(IllegalStateException("service_not_connected"))
        }

        if (forceRefresh) clearCache()
        val generation = exitGeneration
        queries.withLock {
            val retired = IllegalStateException("landing_ip_query_retired")
            if (!matchesExit() || generation != exitGeneration) return@withContext Result.failure(retired)
            gate.ifCurrent(generation) { cache.get(profileId) }?.let { return@withContext Result.success(it) }
            if (DataStore.mixedInboundDisabled || DataStore.mixedPort <= 0) {
                return@withContext Result.failure(IllegalStateException("mixed_inbound_required_for_ip_query"))
            }
            val job = currentCoroutineContext()[Job]!!
            if (!gate.admit(generation, job)) return@withContext Result.failure(retired)
            val ticket = gate.ifCurrent(generation) { cache.ticket(profileId) }
            fun publish(info: LandingIpInfo): Boolean {
                val published = ticket != null && gate.ifCurrent(generation) { matchesExit() && cache.put(ticket, info) } == true
                if (published) onUpdate?.invoke(info)
                return published
            }
            isQuerying = true
            val startTime = System.nanoTime()
            val ua = USER_AGENT.takeIf { it.isNotBlank() }
                ?: "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Safari/537.36"

            try {
                LandingIpHttp(DataStore.mixedPort,
                    DataStore.mixedUsername.takeIf { DataStore.mixedInboundNeedsAuth }, DataStore.mixedPassword).use { client ->
                coroutineScope {
                    val resultChannel = Channel<LandingIpInfo>(Channel.UNLIMITED)

                    // @author 雾晚: async calls share a bounded owner and are cancelled after the winner.
                    val jobs = mutableListOf<kotlinx.coroutines.Job>()
                    jobs += launch {
                        val info = withTimeoutOrNull(1800L) { fetchCloudflare(client, ua, startTime) }
                        if (info != null) resultChannel.send(info)
                    }

                    jobs += launch {
                        val info = withTimeoutOrNull(2000L) { fetchIpify(client, ua, startTime) }
                        if (info != null) resultChannel.send(info)
                    }

                    jobs += launch {
                        val info = withTimeoutOrNull(2500L) { fetchIpWhoIs(client, ua, startTime) }
                        if (info != null) resultChannel.send(info)
                    }

                    jobs += launch {
                        val info = withTimeoutOrNull(2500L) { fetchIpSb(client, ua, startTime) }
                        if (info != null) resultChannel.send(info)
                    }

                    try {
                    var winningInfo: LandingIpInfo? = null
                    val deadline = System.nanoTime() + 2_800_000_000L
                    while (System.nanoTime() < deadline) {
                        val remaining = ((deadline - System.nanoTime()) / 1_000_000L).coerceAtLeast(1L)
                        val received = withTimeoutOrNull(remaining) { resultChannel.receiveCatching().getOrNull() }
                        if (received != null) {
                            val isDetailed = received.isp.isNotBlank() && received.isp != "Cloudflare Edge"
                            if (isDetailed) {
                                winningInfo = received
                                publish(received)
                                break
                            } else {
                                if (winningInfo == null) {
                                    winningInfo = received
                                    publish(received)
                                }
                                // 毫秒级等待是否有更高精度全量详细信息返回（如运营商/城市）
                                val detailedRemaining = ((deadline - System.nanoTime()) / 1_000_000L).coerceIn(1L, 600L)
                                val second = withTimeoutOrNull(detailedRemaining) { resultChannel.receiveCatching().getOrNull() }
                                if (second != null && second.isp.isNotBlank() && second.isp != "Cloudflare Edge") {
                                    winningInfo = second
                                    publish(second)
                                }
                                break
                            }
                        } else {
                            break
                        }
                    }

                    if (winningInfo != null) {
                        if (publish(winningInfo)) Result.success(winningInfo)
                        else Result.failure(retired)
                    } else {
                        Result.failure(Exception("无法获取落地 IP 信息"))
                    }
                    } finally { jobs.forEach { it.cancel() }; resultChannel.close() }
                }
                }
            } catch (e: CancellationException) { throw e }
              catch (e: Exception) {
                Result.failure(e)
            } finally {
                gate.release(job)
                isQuerying = false
            }
        }
    }
}
