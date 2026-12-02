package io.nekohasekai.sagernet.ktx

import com.google.gson.JsonParser
import io.nekohasekai.sagernet.fmt.AbstractBean
import io.nekohasekai.sagernet.fmt.Serializable
import io.nekohasekai.sagernet.fmt.http.parseHttp
import io.nekohasekai.sagernet.fmt.hysteria.parseHysteria1
import io.nekohasekai.sagernet.fmt.hysteria.parseHysteria2
import io.nekohasekai.sagernet.fmt.naive.parseNaive
import io.nekohasekai.sagernet.fmt.parseUniversal
import io.nekohasekai.sagernet.fmt.shadowsocks.parseShadowsocks
import io.nekohasekai.sagernet.fmt.shadowsocksr.parseShadowsocksR
import io.nekohasekai.sagernet.fmt.snell.parseSnell
import io.nekohasekai.sagernet.fmt.socks.parseSOCKS
import io.nekohasekai.sagernet.fmt.trojan.parseTrojan
import io.nekohasekai.sagernet.fmt.tuic.parseTuic
import io.nekohasekai.sagernet.fmt.juicity.parseJuicity
import io.nekohasekai.sagernet.fmt.trojan_go.parseTrojanGo
import io.nekohasekai.sagernet.fmt.v2ray.parseV2Ray
import moe.matsuri.nb4a.proxy.anytls.parseAnytls
import moe.matsuri.nb4a.utils.JavaUtil.gson
import moe.matsuri.nb4a.utils.Util
import okhttp3.HttpUrl
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

// JSON & Base64

fun JSONObject.toStringPretty(): String {
    return gson.toJson(JsonParser.parseString(this.toString()))
}

inline fun <reified T : Any> JSONArray.filterIsInstance(): List<T> {
    val list = mutableListOf<T>()
    for (i in 0 until this.length()) {
        if (this[i] is T) list.add(this[i] as T)
    }
    return list
}

inline fun JSONArray.forEach(action: (Int, Any) -> Unit) {
    for (i in 0 until this.length()) {
        action(i, this[i])
    }
}

inline fun JSONObject.forEach(action: (String, Any) -> Unit) {
    for (k in this.keys()) {
        action(k, this.get(k))
    }
}

fun isJsonObjectValid(j: Any): Boolean {
    if (j is JSONObject) return true
    if (j is JSONArray) return true
    try {
        JSONObject(j as String)
    } catch (ex: JSONException) {
        try {
            JSONArray(j)
        } catch (ex1: JSONException) {
            return false
        }
    }
    return true
}

// wtf hutool
fun JSONObject.getStr(name: String): String? {
    val obj = this.opt(name) ?: return null
    if (obj is String) {
        if (obj.isBlank()) {
            return null
        }
        return obj
    } else {
        return null
    }
}

fun JSONObject.getBool(name: String): Boolean? {
    return try {
        getBoolean(name)
    } catch (ignored: Exception) {
        null
    }
}


// 重名了喵
fun JSONObject.getIntNya(name: String): Int? {
    return try {
        getInt(name)
    } catch (ignored: Exception) {
        null
    }
}


fun String.decodeBase64UrlSafe(): String {
    return String(Util.b64Decode(this))
}

// Sub

class SubscriptionFoundException(val link: String) : RuntimeException()

suspend fun parseProxies(text: String): List<AbstractBean> =
    parseShareLinks(text, reportUnsupportedSchemes = false).proxies

/**
 * Share-link batch parse that keeps the per-link outcome: links that parse are
 * returned exactly as [parseProxies] always returned them, and manual imports can
 * report every link that could not be parsed (or whose scheme is unknown). The
 * legacy subscription path keeps its pre-report splitting and selection rules.
 */
suspend fun parseShareLinks(
    text: String,
    reportUnsupportedSchemes: Boolean = false,
): io.nekohasekai.sagernet.group.ImportParseReport {
    val rawLines = text.split('\n').map { it.trim() }.filter { it.isNotBlank() }
    val schemePattern = Regex("[A-Za-z][A-Za-z0-9+.-]*://", RegexOption.IGNORE_CASE)
    val legacySchemes = listOf(
        "ss://", "ssr://", "vmess://", "vless://", "trojan://", "trojan-go://", "socks://",
        "socks5://", "hysteria://", "hysteria2://", "hy2://", "tuic://", "juicity://", "snell://",
        "anytls://", "awg://", "wireguard://", "sn://",
    )
    fun splitLinks(line: String): List<String> {
        val indices = mutableListOf<Int>()
        if (reportUnsupportedSchemes) {
            indices.addAll(
                schemePattern.findAll(line)
                    .filter { match ->
                        val start = match.range.first
                        start == 0 || line[start - 1].isWhitespace()
                    }
                    .map { it.range.first }
                    .toList()
            )
        } else {
            for (scheme in legacySchemes) {
                var index = line.indexOf(scheme)
                while (index >= 0) {
                    indices.add(index)
                    index = line.indexOf(scheme, index + scheme.length)
                }
            }
        }
        if (indices.size <= 1) {
            val onlySchemeIndex = indices.singleOrNull()
            if (reportUnsupportedSchemes && onlySchemeIndex != null && onlySchemeIndex > 0) {
                return listOf(line.substring(onlySchemeIndex).trim())
            }
            return listOf(line)
        }
        indices.sort()
        val result = mutableListOf<String>()
        for (i in indices.indices) {
            val start = indices[i]
            val end = if (i + 1 < indices.size) indices[i + 1] else line.length
            val sub = line.substring(start, end).trim()
            if (sub.isNotBlank()) result.add(sub)
        }
        return result
    }

    // Manual imports also keep truncated copies (known scheme, missing "//") so they are reported.
    fun isReportableItem(item: String) =
        io.nekohasekai.sagernet.group.ImportFailure.looksLikeLink(item) ||
            io.nekohasekai.sagernet.group.ImportFailure.looksLikeTruncatedLink(item)
    val links = rawLines.flatMap { splitLinks(it) }
        .let { parsedLinks ->
            if (reportUnsupportedSchemes) {
                parsedLinks.filter(::isReportableItem)
            } else {
                parsedLinks
            }
        }
    val linksByLine = if (reportUnsupportedSchemes) {
        rawLines.flatMap { line ->
            splitLinks(line).takeIf { it.size == 1 } ?: emptyList()
        }.filter(::isReportableItem)
    } else {
        rawLines
    }
    // Manual batches should use the subscription shortcut only for one candidate;
    // keep the legacy line-based condition unchanged for subscription callers.
    val isSingleLink = if (reportUnsupportedSchemes) links.size == 1 else rawLines.size == 1

    val entities = ArrayList<AbstractBean>()
    val entitiesByLine = ArrayList<AbstractBean>()
    val failures = ArrayList<io.nekohasekai.sagernet.group.ImportFailure>()
    val failuresByLine = ArrayList<io.nekohasekai.sagernet.group.ImportFailure>()
    var position = 0

    fun String.parseLink(entities: ArrayList<AbstractBean>) {
        val failed = if (entities === entitiesByLine) failuresByLine else failures
        fun fail(error: Throwable) {
            if (error is kotlinx.coroutines.CancellationException) throw error
            Logs.w("Share link parse failed (${error.javaClass.simpleName})")
            // Parser messages may quote the raw link (credentials); report the error type only.
            failed.add(
                io.nekohasekai.sagernet.group.ImportFailure.ofLink(
                    position,
                    this,
                    io.nekohasekai.sagernet.group.ImportFailure.reasonOf(error),
                )
            )
        }
        if (startsWith("clash://install-config?") || startsWith("sn://subscription?")) {
            if (isSingleLink) {
                throw SubscriptionFoundException(this)
            } else {
                return
            }
        }

        if (startsWith("sn://")) {
            Logs.d("Try parse universal link")
            runCatching {
                entities.add(parseUniversal(this))
            }.onFailure(::fail)
        } else if (startsWith("socks://") || startsWith("socks4://") || startsWith("socks4a://") || startsWith(
                "socks5://"
            )
        ) {
            Logs.d("Try parse socks link")
            runCatching {
                entities.add(parseSOCKS(this))
            }.onFailure(::fail)
        } else if (matches("(http|https)://.*".toRegex())) {
            Logs.d("Try parse http link")
            runCatching {
                entities.add(parseHttp(this))
            }.onFailure {
                fail(it)
                if (isSingleLink) {
                    val clashUrl = HttpUrl.Builder()
                        .scheme("https")
                        .host("install-config")
                        .addQueryParameter("url", this)
                        .build()
                        .toString()
                        .replaceFirst("https://", "clash://")
                    throw (SubscriptionFoundException(clashUrl))
                }
            }
        } else if (startsWith("vmess://")) {
            Logs.d("Try parse v2ray link")
            runCatching {
                entities.add(parseV2Ray(this))
            }.onFailure(::fail)
        } else if (startsWith("vless://")) {
            Logs.d("Try parse vless link")
            runCatching {
                entities.add(parseV2Ray(this))
            }.onFailure(::fail)
        } else if (startsWith("trojan://")) {
            Logs.d("Try parse trojan link")
            runCatching {
                entities.add(parseTrojan(this))
            }.onFailure(::fail)
        } else if (startsWith("trojan-go://")) {
            Logs.d("Try parse trojan-go link")
            runCatching {
                entities.add(parseTrojanGo(this))
            }.onFailure(::fail)
        } else if (startsWith("ss://")) {
            Logs.d("Try parse shadowsocks link")
            runCatching {
                entities.add(parseShadowsocks(this))
            }.onFailure(::fail)
        } else if (startsWith("ssr://")) {
            Logs.d("Try parse shadowsocksr link")
            runCatching {
                entities.add(parseShadowsocksR(this))
            }.onFailure(::fail)
        } else if (startsWith("naive+")) {
            Logs.d("Try parse naive link")
            runCatching {
                entities.add(parseNaive(this))
            }.onFailure(::fail)
        } else if (startsWith("hysteria://")) {
            Logs.d("Try parse hysteria1 link")
            runCatching {
                entities.add(parseHysteria1(this))
            }.onFailure(::fail)
        } else if (startsWith("hysteria2://") || startsWith("hy2://")) {
            Logs.d("Try parse hysteria2 link")
            runCatching {
                entities.add(parseHysteria2(this))
            }.onFailure(::fail)
        } else if (startsWith("tuic://")) {
            Logs.d("Try parse TUIC link")
            runCatching {
                entities.add(parseTuic(this))
            }.onFailure(::fail)
        } else if (startsWith("juicity://")) {
            Logs.d("Try parse Juicity link")
            runCatching {
                entities.add(parseJuicity(this))
            }.onFailure(::fail)
        } else if (startsWith("snell://")) {
            Logs.d("Try parse Snell link")
            runCatching {
                entities.add(parseSnell(this))
            }.onFailure(::fail)
        } else if (startsWith("anytls://")) {
            Logs.d("Try parse anytls link")
            runCatching {
                entities.add(parseAnytls(this))
            }.onFailure(::fail)
        } else if (startsWith("awg://") || startsWith("wireguard://")) {
            Logs.d("Try parse WireGuard/AWG link")
            runCatching {
                io.nekohasekai.sagernet.fmt.wireguard.parseWireGuardLink(this)?.let { entities.add(it) }
            }.onFailure(::fail)
        } else if (reportUnsupportedSchemes && isReportableItem(this)) {
            failed.add(io.nekohasekai.sagernet.group.ImportFailure.unsupported(position, this))
        }
    }

    for ((index, link) in links.withIndex()) {
        position = index + 1
        link.parseLink(entities)
    }
    for ((index, link) in linksByLine.withIndex()) {
        position = index + 1
        link.parseLink(entitiesByLine)
    }
//    var isBadLink = false
    if (entities.onEach { it.initializeDefaultValues() }.size == entitiesByLine.onEach { it.initializeDefaultValues() }.size) run test@{
        entities.forEachIndexed { index, bean ->
            val lineBean = entitiesByLine[index]
            if (bean == lineBean && bean.displayName() != lineBean.displayName()) {
//                isBadLink = true
                return@test
            }
        }
    }
    val containsMultipleLinksOnLine = reportUnsupportedSchemes &&
        rawLines.any { splitLinks(it).size > 1 }
    val byLine = if (!reportUnsupportedSchemes) {
        // Keep parseProxies / subscription node results identical to the pre-report parser.
        entitiesByLine.size >= entities.size
    } else if (containsMultipleLinksOnLine) {
        // A combined line must be evaluated item-by-item so unknown schemes are not hidden.
        false
    } else {
        when {
            entitiesByLine.size > entities.size -> true
            entitiesByLine.size < entities.size -> false
            failuresByLine.size > failures.size -> false
            else -> true
        }
    }
    val chosen = if (byLine) entitiesByLine else entities
    val chosenFailures = if (byLine) failuresByLine else failures
    val chosenItemCount = if (byLine) linksByLine.size else links.size
    if (chosen.isNotEmpty()) {
        // Preserve the subscription update summary without exposing raw links in logs.
        val parseFailureCount = chosenFailures.count {
            it.reason != io.nekohasekai.sagernet.group.ImportFailure.UNSUPPORTED
        }
        kotlinx.coroutines.currentCoroutineContext()[io.nekohasekai.sagernet.group.SubscriptionParseFailures]
            ?.commit(parseFailureCount)
    }
    return io.nekohasekai.sagernet.group.ImportParseReport(chosen, chosenFailures, chosenItemCount)
}

fun <T : Serializable> T.applyDefaultValues(): T {
    initializeDefaultValues()
    return this
}


fun AbstractBean.dedupKey(): String {
    return runCatching {
        moe.matsuri.nb4a.Protocols.Deduplication(this, javaClass.simpleName).hash()
    }.getOrNull() ?: "${javaClass.simpleName}:${serverAddress}:${serverPort}:${displayName()}"
}

fun <T : AbstractBean> List<T>.deduplicateProxies(): List<T> {
    return distinctBy { it.dedupKey() }
}
