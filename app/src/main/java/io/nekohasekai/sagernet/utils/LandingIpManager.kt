// @author 雾晚
package io.nekohasekai.sagernet.utils

import io.nekohasekai.sagernet.SagerNet
import io.nekohasekai.sagernet.bg.ExitQueryGate
import io.nekohasekai.sagernet.bg.ExitLookupProvider
import io.nekohasekai.sagernet.bg.RootModuleClient
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.ktx.Logs
import io.nekohasekai.sagernet.ktx.isIpAddress
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import android.os.SystemClock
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
    // Unknown signals stay unknown; never infer hosting/VPN/Tor without evidence.
    val source: String = "",
    val isHosting: Boolean? = null,
    val isVpn: Boolean? = null,
    val isTor: Boolean? = null,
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
    private data class CachedRisk(val profileId: Long, val elapsedMs: Long, val report: IpRiskReport)
    private var cachedRisk: CachedRisk? = null
    private val gate = ExitQueryGate({ SagerNet.isProfileSwitching }) {
        cache.clear()
        cachedRisk = null
    }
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

    private fun cleanGeoIp(rawIp: String): String = rawIp.trim().removePrefix("[")
        .removeSuffix("]").substringBefore("%").trim()

    internal fun localIpGeo(rawIp: String): ConnectionIpGeo? {
        val ip = cleanGeoIp(rawIp)
        return if (isPrivateOrLocalIp(ip)) {
            ConnectionIpGeo(ip, "", "局域网 / 内网地址", "", isPrivate = true)
        } else null
    }

    // The Root channel validates a public literal and verifies that GeoJS echoed that address.
    // No direct fallback, persistent cache, or guessed country or ISP.
    suspend fun lookupIpGeo(rawIp: String): ConnectionIpGeo? {
        val ip = cleanGeoIp(rawIp)
        if (!ip.isIpAddress()) return null
        localIpGeo(ip)?.let { return it }
        if ('%' in rawIp) return null
        val generation = exitGeneration
        val body = RootModuleClient.exitLookup(ExitLookupProvider.GEO_JS, ip) ?: return null
        return gate.ifCurrent(generation) { parsePublicIpGeo(ip, body) }
    }

    private fun sameCanonicalIp(first: String, second: String): Boolean =
        runCatching { InetAddress.getByName(first).address.contentEquals(InetAddress.getByName(second).address) }.getOrDefault(false)

    internal fun parsePublicIpGeo(ip: String, body: String): ConnectionIpGeo? {
        val json = runCatching { JSONObject(body) }.getOrNull() ?: return null
        val returnedIp = json.optString("ip", "").let(::cleanGeoIp)
        if (!returnedIp.isIpAddress() || !sameCanonicalIp(ip, returnedIp)) return null
        fun field(key: String): String = (json.opt(key) as? String).orEmpty().trim()
            .take(160).takeUnless { it.any(Char::isISOControl) }.orEmpty()
        val location = listOf(field("city"), field("region"), field("country").ifBlank { field("country_code") })
            .filter(String::isNotBlank).distinct().joinToString(", ")
        val org = field("organization_name").ifBlank { field("organization") }
        val asn = json.optLong("asn", 0).takeIf { it in 1..4_294_967_295L }?.let { "AS$it" }.orEmpty()
        if (location.isBlank() && org.isBlank() && asn.isBlank()) return null
        return ConnectionIpGeo(ip, asn, location, org, isPrivate = false, source = "geojs.io",
            queryTimestamp = System.currentTimeMillis())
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

    private suspend fun fetchIpWhoIs(startTime: Long): LandingIpInfo? {
        try {
            val body = RootModuleClient.exitLookup(ExitLookupProvider.IPWHOIS) ?: return null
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

    private suspend fun fetchIpSb(startTime: Long): LandingIpInfo? {
        try {
            val body = RootModuleClient.exitLookup(ExitLookupProvider.IP_SB) ?: return null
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

    private suspend fun fetchCloudflare(startTime: Long): LandingIpInfo? {
        try {
            val body = RootModuleClient.exitLookup(ExitLookupProvider.CLOUDFLARE) ?: return null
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

    private suspend fun fetchIpify(startTime: Long): LandingIpInfo? {
        try {
            val body = RootModuleClient.exitLookup(ExitLookupProvider.IPIFY) ?: return null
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

    suspend fun queryCurrentRisk(info: LandingIpInfo, generation: Long, profileId: Long): IpRiskReport? =
        withContext(Dispatchers.IO) {
            fun eligible(): Boolean = DataStore.serviceState.connected && DataStore.currentProfile == profileId && !SagerNet.isProfileSwitching &&
                !DataStore.mixedInboundDisabled && DataStore.mixedPort > 0
            if (!info.ip.isIpAddress() || isPrivateOrLocalIp(info.ip)) return@withContext null
            queries.withLock {
                if (gate.ifCurrent(generation) { eligible() } != true) return@withLock null
                gate.ifCurrent(generation) {
                    cachedRisk?.takeIf { it.profileId == profileId && it.report.ip == info.ip &&
                        SystemClock.elapsedRealtime() - it.elapsedMs < 60_000 }?.report
                }?.let { return@withLock it }
                val port = DataStore.mixedPort
                val job = currentCoroutineContext()[Job]!!
                if (!gate.admit(generation, job)) return@withLock null
                try {
                    val result = fetchRisk(info) ?: return@withLock null
                    gate.ifCurrent(generation) {
                        if (!eligible() || DataStore.mixedPort != port) null
                        else result.also { cachedRisk = CachedRisk(profileId, SystemClock.elapsedRealtime(), it) }
                    }
                } finally {
                    gate.release(job)
                }
            }
        }

    private suspend fun fetchRisk(info: LandingIpInfo): IpRiskReport? = coroutineScope {
        suspend fun <T> signal(read: suspend () -> T): T? = try {
            read()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null // Never log provider request URLs or response bodies.
        }
        val scam = async { signal {
            val html = RootModuleClient.exitLookup(ExitLookupProvider.SCAMALYTICS, info.ip) ?: return@signal null
            IpRiskParser.parseScamalyticsHtml(info.ip, html)
        } }
        val pure = async { signal {
            val data = JSONObject(RootModuleClient.exitLookup(ExitLookupProvider.IPPURE) ?: return@signal null)
            val reported = data.optString("ip").trim()
            // This endpoint looks up the caller, not the supplied IP. Discard any mismatch.
            if (!reported.isIpAddress() || InetAddress.getByName(reported) != InetAddress.getByName(info.ip)) null
            else IpPureRiskSignal(info.ip, riskScore(data, "fraudScore"),
                data.opt("isResidential") as? Boolean, data.opt("isBroadcast") as? Boolean,
                countryCode = data.optString("countryCode"), country = data.optString("country"),
                region = data.optString("region"), city = data.optString("city"), asn = data.optString("asn"),
                org = data.optString("asOrganization"))
        } }
        val proxy = async { signal {
            val result = JSONObject(RootModuleClient.exitLookup(ExitLookupProvider.PROXYCHECK, info.ip) ?: return@signal null)
            val data = result.optJSONObject(info.ip)
            if (data == null || result.optString("status") !in setOf("ok", "warning")) null else ProxyCheckSignal(
                info.ip, riskScore(data, "risk"), when (data.optString("proxy").lowercase(Locale.ROOT)) {
                    "yes" -> true
                    "no" -> false
                    else -> null
                }, data.optString("type"), data.optString("provider"), data.optString("organisation"),
            )
        } }
        val s = scam.await()
        val p = pure.await()
        val c = proxy.await()
        if (s == null && p?.fraudScore == null && c?.risk == null) null
        else IpRiskParser.fuseRiskReport(info.ip, s, p, c, info)
    }

    private fun riskScore(json: JSONObject, key: String) =
        json.opt(key)?.toString()?.toIntOrNull()?.takeIf { it in 0..100 }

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

            try {
                coroutineScope {
                    val resultChannel = Channel<LandingIpInfo>(Channel.UNLIMITED)

                    // @author 雾晚: async calls share a bounded owner and are cancelled after the winner.
                    val jobs = mutableListOf<kotlinx.coroutines.Job>()
                    jobs += launch {
                        val info = withTimeoutOrNull(1800L) { fetchCloudflare(startTime) }
                        if (info != null) resultChannel.send(info)
                    }

                    jobs += launch {
                        val info = withTimeoutOrNull(2000L) { fetchIpify(startTime) }
                        if (info != null) resultChannel.send(info)
                    }

                    jobs += launch {
                        val info = withTimeoutOrNull(2500L) { fetchIpWhoIs(startTime) }
                        if (info != null) resultChannel.send(info)
                    }

                    jobs += launch {
                        val info = withTimeoutOrNull(2500L) { fetchIpSb(startTime) }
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
