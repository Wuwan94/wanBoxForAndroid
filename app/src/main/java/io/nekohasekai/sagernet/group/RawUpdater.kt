package io.nekohasekai.sagernet.group

import android.annotation.SuppressLint
import io.nekohasekai.sagernet.utils.BoundedInput
import io.nekohasekai.sagernet.utils.SecureNetwork
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.SubscriptionFilterMode
import io.nekohasekai.sagernet.database.*
import io.nekohasekai.sagernet.fmt.AbstractBean
import io.nekohasekai.sagernet.fmt.parseSingBoxOutbound
import io.nekohasekai.sagernet.fmt.http.HttpBean
import io.nekohasekai.sagernet.fmt.hysteria.HysteriaBean
import io.nekohasekai.sagernet.fmt.hysteria.parseHysteria1Json
import io.nekohasekai.sagernet.fmt.shadowsocks.ShadowsocksBean
import io.nekohasekai.sagernet.fmt.shadowsocks.parseShadowsocks
import io.nekohasekai.sagernet.fmt.shadowsocksr.ShadowsocksRBean
import io.nekohasekai.sagernet.fmt.shadowsocksr.parseShadowsocksR
import io.nekohasekai.sagernet.fmt.snell.parseClashSnell
import io.nekohasekai.sagernet.fmt.socks.SOCKSBean
import io.nekohasekai.sagernet.fmt.trojan.TrojanBean
import io.nekohasekai.sagernet.fmt.trojan_go.parseTrojanGo
import io.nekohasekai.sagernet.fmt.tuic.TuicBean
import io.nekohasekai.sagernet.fmt.v2ray.StandardV2RayBean
import io.nekohasekai.sagernet.fmt.v2ray.VMessBean
import io.nekohasekai.sagernet.fmt.v2ray.XhttpExtraConverter
import io.nekohasekai.sagernet.fmt.v2ray.isTLS
import io.nekohasekai.sagernet.fmt.v2ray.normalizeXhttpMode
import io.nekohasekai.sagernet.fmt.v2ray.setTLS
import io.nekohasekai.sagernet.fmt.wireguard.WireGuardBean
import io.nekohasekai.sagernet.fmt.wireguard.parseWireGuardConfig
import io.nekohasekai.sagernet.fmt.wireguard.parseWireGuardEndpoints
import io.nekohasekai.sagernet.fmt.wireguard.awgKey
import io.nekohasekai.sagernet.fmt.wireguard.replaceAwgParameters
import io.nekohasekai.sagernet.ktx.*
import libcore.Libcore
import moe.matsuri.nb4a.Protocols
import moe.matsuri.nb4a.proxy.anytls.AnyTLSBean
import moe.matsuri.nb4a.proxy.config.ConfigBean
import moe.matsuri.nb4a.utils.JavaUtil
import moe.matsuri.nb4a.utils.Util
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import org.yaml.snakeyaml.LoaderOptions
import org.yaml.snakeyaml.Yaml
import org.yaml.snakeyaml.constructor.SafeConstructor
import org.yaml.snakeyaml.nodes.Tag
import androidx.core.net.toUri
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import io.nekohasekai.sagernet.core.CoreRuntime
import io.nekohasekai.sagernet.core.WanHttpResponse

@Suppress("EXPERIMENTAL_API_USAGE")
object RawUpdater : GroupUpdater() {

    /**
     * A3: one budget per attempt. The proxy attempt and the direct attempt are
     * timed independently, so a proxy timeout can still fall back.
     */
    private const val ATTEMPT_TIMEOUT_SECONDS = 60L

    @SuppressLint("Recycle")
    override suspend fun doUpdate(
        proxyGroup: ProxyGroup,
        subscription: SubscriptionBean,
        userInterface: GroupManager.Interface?,
        byUser: Boolean
    ): SubscriptionUpdateCounts {

        val link = subscription.link
        var proxies: List<AbstractBean>
        // @author 雾晚: E per-node parse failures of the strategy that produced the nodes.
        val parseFailures = SubscriptionParseFailures()
        if (link.startsWith("content://")) {
            val contentText = app.contentResolver.openInputStream(link.toUri())
                ?.use { BoundedInput.text(it) }

            proxies = contentText?.let { kotlinx.coroutines.withContext(parseFailures) { parseRaw(contentText) } }
                ?: throw SubscriptionUpdateException(SubscriptionFailureReason.NO_NODES)
        } else {
            val httpUrl = link.toHttpUrlOrNull()
                ?: throw SubscriptionUpdateException(SubscriptionFailureReason.INVALID_LINK)
            try {
                SecureNetwork.requireSecure(httpUrl)
            } catch (insecure: java.io.IOException) {
                throw SubscriptionUpdateException(SubscriptionFailureReason.INSECURE_LINK)
            }

            val preferredUa = subscription.customUserAgent?.takeIf { it.isNotBlank() }
                ?: DataStore.defaultSubscriptionUserAgent

            // Fallback UA candidates in order: user preferred UA -> sing-box/1.15.0 -> Singbox/1.14 -> clash-meta -> v2rayN/7.8.2 -> Throne/1.0.0 -> sing-box/1.14.0
            val candidateUas = linkedSetOf(
                preferredUa,
                "sing-box/1.15.0",
                "Singbox/1.14",
                "clash-meta",
                "v2rayN/7.8.2",
                "Throne/1.0.0",
                "sing-box/1.14.0"
            )

            var fetchedProxies: List<AbstractBean>? = null
            var lastRespHeaderUserinfo: String? = null
            var lastRespHeaderFilename: String? = null
            var lastRespHeaderProfileTitle: String? = null
            var lastException: Throwable? = null

            // A1/A2: the fetch port is only trusted after the peer proves it holds this
            // generation's credentials. The preflight never mentions the subscription URL,
            // so a listener that grabbed the port learns nothing from it.
            val policy = SubscriptionPolicy.fromPreference(DataStore.subscriptionConnectionPolicy)
            val endpoint = if (policy == SubscriptionPolicy.DirectOnly) null else run {
                val stored = SubscriptionFetchEndpointStore.load()
                    ?: throw SubscriptionFetchPreflight.UntrustedPeerException(
                        "no subscription fetch endpoint is known for the running core"
                    )
                if (!DataStore.serviceState.connected) {
                    throw java.io.IOException("Subscription proxy service is not connected")
                }
                SubscriptionFetchPreflight.verify(stored)
                stored
            }

            suspend fun executeRequest(ua: String, route: SubscriptionRoute): WanHttpResponse {
                val client = CoreRuntime.httpClient().apply {
                    when (route) {
                        SubscriptionRoute.Proxy -> {
                            val proxy = endpoint ?: throw SubscriptionFetchPreflight.UntrustedPeerException(
                                "no subscription fetch endpoint is known for the running core"
                            )
                            useLoopbackProxy(proxy)
                        }
                        SubscriptionRoute.Direct -> useDirect()
                    }
                    when (DataStore.appTLSVersion) {
                        "1.3" -> restrictedTLS()
                    }
                }
                val request = client.newRequest().apply {
                    if (DataStore.allowInsecureOnRequest) {
                        allowInsecure()
                    }
                    setURL(subscription.link)
                    setUserAgent(ua)
                    // A3: every attempt (proxy or direct) owns its own budget; an outer
                    // timeout used to cover both and could not trigger a fallback.
                    setCallTimeout(ATTEMPT_TIMEOUT_SECONDS, java.util.concurrent.TimeUnit.SECONDS)
                }
                return request.executeCancellable()
            }

            for (ua in candidateUas) {
                try {
                    val response = policy.fetch(
                        onProxyFallback = { failure ->
                            // A3: no URL, host or token in the log line.
                            Logs.w(
                                "Subscription fetch fell back to a direct request after a proxy transport failure" +
                                    " (${failure.javaClass.simpleName})"
                            )
                        },
                    ) { route ->
                        executeRequest(ua, route)
                    }

                    val attemptUserinfo = Util.getStringBox(
                        response.getHeader("Subscription-Userinfo")
                            ?: response.getHeader("subscription-userinfo")
                            ?: response.getHeader("Subscription-UserInfo")
                    )
                    val attemptFilename = Util.getStringBox(response.getHeader("content-disposition"))
                    val attemptProfileTitle = Util.getStringBox(
                        response.getHeader("Profile-Title")
                            ?: response.getHeader("profile-title")
                            ?: response.getHeader("X-Profile-Title")
                            ?: response.getHeader("x-profile-title")
                    )

                    val contentStr = Util.getStringBox(response.contentString)
                    val attemptFailures = SubscriptionParseFailures()
                    val parsed = kotlinx.coroutines.withContext(attemptFailures) { parseRaw(contentStr) }
                    val usable = parsed?.filterNot { SubscriptionCleanup.isNotice(it.displayName()) }.orEmpty()
                    if (usable.isNotEmpty()) {
                        parseFailures.commit(attemptFailures.count)
                        if (attemptUserinfo.isNotBlank()) lastRespHeaderUserinfo = attemptUserinfo
                        if (attemptFilename.isNotBlank()) lastRespHeaderFilename = attemptFilename
                        if (attemptProfileTitle.isNotBlank()) lastRespHeaderProfileTitle = attemptProfileTitle
                        fetchedProxies = usable
                        Logs.d("Subscription successfully parsed ${usable.size} proxies with UA: $ua")
                        break
                    } else {
                        Logs.w("Subscription returned 0 usable proxies with UA: $ua, trying next candidate...")
                    }
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (untrusted: SubscriptionFetchPreflight.UntrustedPeerException) {
                    // A2: an untrusted peer must stop the update immediately; retrying with
                    // another user agent or a direct route would hand out the subscription URL.
                    throw untrusted
                } catch (e: Throwable) {
                    Logs.w("Subscription download failed with UA: $ua (${SubscriptionFailureReason.classify(e)})")
                    lastException = e
                }
            }

            if (fetchedProxies.isNullOrEmpty()) {
                throw lastException ?: SubscriptionUpdateException(SubscriptionFailureReason.NO_NODES)
            }

            proxies = fetchedProxies

            if (!lastRespHeaderUserinfo.isNullOrBlank()) {
                subscription.subscriptionUserinfo = lastRespHeaderUserinfo
            }

            // 自动提取机场名称（依次从 HTTP 响应头、URL query、二级域名、节点公共前缀提取）
            val extractedName = extractAirportName(
                subscription.link,
                lastRespHeaderFilename,
                lastRespHeaderProfileTitle,
                proxies
            )
            if (!extractedName.isNullOrBlank()) {
                val currentName = proxyGroup.name.orEmpty().trim()
                if (isDefaultGroupName(currentName)) {
                    proxyGroup.name = extractedName
                    Logs.i("RawUpdater: Auto-extracted airport name for group: $extractedName")
                }
            }
        }

        // @author 雾晚: subscription metadata is not a connectable node.
        proxies = proxies.filterNot { SubscriptionCleanup.isNotice(it.displayName()) }
        val beforeDistinct = proxies.size
        proxies = proxies.distinctBy { Protocols.Deduplication(it, it.javaClass.name).hash() }
        var duplicatesRemoved = beforeDistinct - proxies.size
        if (proxies.isEmpty()) throw SubscriptionUpdateException(SubscriptionFailureReason.NO_NODES)
        proxies.forEach { proxy ->
            SubscriptionCleanup.cleanName(proxy.displayName()).takeIf { it.isNotBlank() }
                ?.let { proxy.name = it }
        }
        val proxiesMap = LinkedHashMap<String, AbstractBean>()
        for (proxy in proxies) {
            var index = 0
            var name = proxy.displayName()
            while (proxiesMap.containsKey(name)) {
                println("Exists name: $name")
                index++
                name = name.replace(" (${index - 1})", "")
                name = "$name ($index)"
                proxy.name = name
            }
            proxiesMap[proxy.displayName()] = proxy
        }
        proxies = proxiesMap.values.toList()

        if (subscription.forceResolve) forceResolve(proxies, proxyGroup.id)

        val filterMode = subscription.filterMode ?: SubscriptionFilterMode.DISABLED
        val filterRegex = subscription.filterRegex ?: ""
        val isFilterActive = filterMode != SubscriptionFilterMode.DISABLED && filterRegex.isNotBlank()
        val beforeFilter = proxies.size
        var filterApplied = false
        if (isFilterActive) {
            val regex = try {
                filterRegex.trim().toRegex(RegexOption.IGNORE_CASE)
            } catch (e: Exception) {
                Logs.w("Invalid subscription filter regex (${e.javaClass.simpleName})")
                throw SubscriptionUpdateException(SubscriptionFailureReason.INVALID_FILTER)
            }
            filterApplied = true
            proxies = when (filterMode) {
                SubscriptionFilterMode.INCLUDE -> proxies.filter { regex.containsMatchIn(it.displayName()) }
                SubscriptionFilterMode.EXCLUDE -> proxies.filterNot { regex.containsMatchIn(it.displayName()) }
                else -> proxies
            }
            Logs.d("After filter (mode=$filterMode): ${proxies.size}")
            if (proxies.isEmpty()) {
                throw SubscriptionUpdateException(SubscriptionFailureReason.NO_NODES)
            }
        }
        val filteredOut = beforeFilter - proxies.size

        val exists = SagerDatabase.proxyDao.getByGroup(proxyGroup.id)
        val duplicate = ArrayList<String>()
        if (subscription.deduplication) {
            Logs.d("Before deduplication: ${proxies.size}")
            val beforeDeduplication = proxies.size
            val uniqueProxies = LinkedHashSet<Protocols.Deduplication>()
            val uniqueNames = HashMap<Protocols.Deduplication, String>()
            for (_proxy in proxies) {
                val proxy = Protocols.Deduplication(_proxy, _proxy.javaClass.toString())
                if (!uniqueProxies.add(proxy)) {
                    val index = uniqueProxies.indexOf(proxy)
                    if (uniqueNames.containsKey(proxy)) {
                        val name = uniqueNames[proxy]!!.replace(" ($index)", "")
                        if (name.isNotBlank()) {
                            duplicate.add("$name ($index)")
                            uniqueNames[proxy] = ""
                        }
                    }
                    duplicate.add(_proxy.displayName() + " ($index)")
                } else {
                    uniqueNames[proxy] = _proxy.displayName()
                }
            }
            uniqueProxies.retainAll(uniqueNames.keys)
            proxies = uniqueProxies.toList().map { it.bean }
            duplicatesRemoved += beforeDeduplication - proxies.size
        }

        Logs.d("New profiles: ${proxies.size}")

        val remainingExists = exists.toMutableList()
        val toInsert = mutableListOf<ProxyEntity>()
        val toUpdate = mutableListOf<ProxyEntity>()
        val added = mutableListOf<String>()
        val updated = mutableMapOf<String, String>()
        var userOrder = 1L
        var changed = 0
        var unchanged = 0

        for (bean in proxies) {
            val name = bean.displayName()
            val existingIndex = remainingExists.indexOfFirst {
                SubscriptionCleanup.cleanName(it.displayName()) == name &&
                    Protocols.Deduplication(it.requireBean(), it.requireBean().javaClass.name).hash() ==
                    Protocols.Deduplication(bean, bean.javaClass.name).hash()
            }.takeIf { it >= 0 } ?: remainingExists.indexOfFirst {
                SubscriptionCleanup.cleanName(it.displayName()) == name
            }
            if (existingIndex >= 0) {
                val entity = remainingExists.removeAt(existingIndex)
                val existsBean = entity.requireBean()
                // 更新订阅，保留自定义覆写设置
                bean.customOutboundJson = existsBean.customOutboundJson
                bean.customConfigJson = existsBean.customConfigJson
                when {
                    existsBean != bean -> {
                        changed++
                        entity.putBean(bean)
                        entity.userOrder = userOrder
                        toUpdate.add(entity)
                        updated[entity.displayName()] = name
                        Logs.d("Updated profile: $name")
                    }
                    entity.userOrder != userOrder -> {
                        changed++
                        entity.putBean(bean)
                        entity.userOrder = userOrder
                        toUpdate.add(entity)
                        Logs.d("Reordered profile: $name")
                    }
                    else -> {
                        unchanged++
                        Logs.d("Ignored profile: $name")
                    }
                }
            } else {
                changed++
                toInsert.add(
                    ProxyEntity(
                        groupId = proxyGroup.id,
                        userOrder = userOrder
                    ).apply {
                        putBean(bean)
                    }
                )
                added.add(name)
                Logs.d("Inserted profile: $name")
            }
            userOrder++
        }

        val toDelete = remainingExists
        val isShrunkTooMuch = !filterApplied && exists.size >= 10 && proxies.size < exists.size * 0.70
        if (isShrunkTooMuch) {
            Logs.w("RawUpdater circuit breaker triggered: exists=${exists.size}, fetched=${proxies.size}, skipping deletion")
        } else if (toDelete.isNotEmpty()) {
            changed += toDelete.size
        }
        val deleted = if (isShrunkTooMuch) emptyList() else toDelete.map { it.displayName() }

        Logs.d("toDelete profiles (orphans/removed/duplicates): ${toDelete.size}, isShrunkTooMuch=$isShrunkTooMuch")
        Logs.d("toInsert profiles: ${toInsert.size}")
        Logs.d("toUpdate profiles: ${toUpdate.size}")

        // 补充节点文本回退提取机制（正则匹配 剩余流量 / 已用流量 / 套餐到期 并持久化到 subscription 实体）
        if (subscription.bytesRemaining == null || subscription.bytesRemaining <= 0L ||
            subscription.expiryDate == null || subscription.expiryDate <= 0
        ) {
            var extractedExpireStr: String? = null
            var extractedTrafficStr: String? = null
            var extractedUsedStr: String? = null
            val expireRegex = Regex(".*(?:套餐到期|到期时间|过期时间|到期)[：:]\\s*([0-9]{4}[-/][0-9]{2}[-/][0-9]{2})", RegexOption.IGNORE_CASE)
            val trafficRegex = Regex(".*(?:剩余流量|可用流量|剩余)[：:]\\s*([0-9.]+\\s*[KMGT]?B|无限|不限|不限量)", RegexOption.IGNORE_CASE)
            val usedRegex = Regex(".*(?:已用流量|已用|已使用)[：:]\\s*([0-9.]+\\s*[KMGT]?B)", RegexOption.IGNORE_CASE)
            for (p in proxies) {
                val n = p.displayName()
                if (extractedExpireStr == null) {
                    val m = expireRegex.find(n)
                    if (m != null) extractedExpireStr = m.groupValues[1]
                }
                if (extractedTrafficStr == null) {
                    val m = trafficRegex.find(n)
                    if (m != null) extractedTrafficStr = m.groupValues[1].trim()
                }
                if (extractedUsedStr == null) {
                    val m = usedRegex.find(n)
                    if (m != null) extractedUsedStr = m.groupValues[1].trim()
                }
            }
            fun parseBytes(s: String): Long {
                val u = s.uppercase()
                val num = u.filter { it.isDigit() || it == '.' }.toDoubleOrNull() ?: return 0L
                return when {
                    u.contains("TB") -> (num * 1024L * 1024L * 1024L * 1024L).toLong()
                    u.contains("GB") -> (num * 1024L * 1024L * 1024L).toLong()
                    u.contains("MB") -> (num * 1024L * 1024L).toLong()
                    u.contains("KB") -> (num * 1024L).toLong()
                    u.contains("B") -> num.toLong()
                    else -> 0L
                }
            }
            if (extractedTrafficStr != null && (subscription.bytesRemaining == null || subscription.bytesRemaining <= 0L)) {
                val b = parseBytes(extractedTrafficStr)
                if (b > 0L) subscription.bytesRemaining = b
            }
            if (extractedUsedStr != null && (subscription.bytesUsed == null || subscription.bytesUsed <= 0L)) {
                val b = parseBytes(extractedUsedStr)
                if (b > 0L) subscription.bytesUsed = b
            }
            if (extractedExpireStr != null && (subscription.expiryDate == null || subscription.expiryDate <= 0)) {
                try {
                    val sdf = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.getDefault())
                    val t = sdf.parse(extractedExpireStr.replace('/', '-'))?.time ?: 0L
                    if (t > 0L) subscription.expiryDate = (t / 1000L).toInt()
                } catch (_: Throwable) {}
            }
        }

        subscription.lastUpdated = (System.currentTimeMillis() / 1000).toInt()
        // @author 雾晚: the pending journal is shared with the remote worker process.
        // Re-read the group inside the transaction and merge only updater-owned fields,
        // so a settings change made while fetch was in flight is never rolled back.
        SagerDatabase.instance.runInTransaction {
            check(!io.nekohasekai.sagernet.bg.RootModuleDataUpdate.pending()) { "data_update_pending" }
            val live = SagerDatabase.groupDao.getById(proxyGroup.id) ?: error("subscription_changed")
            val liveSubscription = live.subscription ?: error("subscription_changed")
            check(liveSubscription.link == subscription.link) { "subscription_changed" }
            toInsert.forEach {
                SagerDatabase.proxyDao.addProxy(it)
            }
            if (toUpdate.isNotEmpty()) {
                SagerDatabase.proxyDao.updateProxy(toUpdate).also {
                    Logs.d("Updated profiles: $it")
                }
            }
            if (!isShrunkTooMuch && toDelete.isNotEmpty()) {
                SagerDatabase.proxyDao.deleteProxy(toDelete).also {
                    io.nekohasekai.sagernet.group.editor.GroupEditorStore.removeDeletedMembers(toDelete.map { it.id }.toSet())
                    Logs.d("Deleted profiles: $it")
                }
            }
            // @author 雾晚: if the active profile was removed by the update,
            // fall back to the first remaining node in the group.
            val currentId = DataStore.currentProfile
            if (currentId > 0 && toDelete.any { it.id == currentId }) {
                val fallback = SagerDatabase.proxyDao.getByGroup(proxyGroup.id).firstOrNull()
                if (fallback != null) {
                    DataStore.currentProfile = fallback.id
                    Logs.i("RawUpdater: active profile deleted, fallback to ${fallback.displayName()}")
                }
            }
            liveSubscription.lastUpdated = subscription.lastUpdated
            liveSubscription.subscriptionUserinfo = subscription.subscriptionUserinfo
            liveSubscription.bytesRemaining = subscription.bytesRemaining
            liveSubscription.bytesUsed = subscription.bytesUsed
            liveSubscription.expiryDate = subscription.expiryDate
            if (!proxyGroup.name.isNullOrBlank() && isDefaultGroupName(live.name.orEmpty().trim())) {
                live.name = proxyGroup.name
            }
            SagerDatabase.groupDao.updateGroup(live)
        }

        val existCount = SagerDatabase.proxyDao.countByGroup(proxyGroup.id).toInt()

        if (existCount != proxies.size) {
            Logs.e("Exist profiles: $existCount, new profiles: ${proxies.size}")
        }

        GroupManager.postUpdate(proxyGroup)
        finishUpdate(proxyGroup)

        userInterface?.onUpdateSuccess(
            proxyGroup, changed, added, updated, deleted, duplicate, byUser
        )
        // Counted only now: everything above was committed in one transaction.
        return SubscriptionUpdateCounts.of(
            inserted = toInsert.size,
            changed = toUpdate.size,
            deleted = deleted.size,
            unchanged = unchanged,
            duplicates = duplicatesRemoved,
            filteredOut = filteredOut,
            deletionSkipped = if (isShrunkTooMuch) toDelete.size else 0,
            parseFailures = parseFailures.count,
        )
    }

    @Suppress("UNCHECKED_CAST")

    suspend fun parseRaw(text: String, fileName: String = ""): List<AbstractBean>? =
        parseRawReport(text, fileName, preserveSubscriptionBehavior = true)
            .proxies.takeIf { it.isNotEmpty() }

    /**
     * @author 雾晚: same parse as [parseRaw], but also returns each item of a batch
     * (share links, Clash `proxies`) that could not become a node, so manual imports
     * can show a per-item result. Subscription updates keep using [parseRaw].
     */
    suspend fun parseRawReport(
        text: String,
        fileName: String = "",
        preserveSubscriptionBehavior: Boolean = false,
    ): ImportParseReport {

        val proxies = mutableListOf<AbstractBean>()
        val clashFailures = mutableListOf<ImportFailure>()
        // Share-link parse whose failures are reported when nothing parsed; its itemCount
        // also counts links skipped without a failure (subscription lines in a batch).
        var linkReport: ImportParseReport? = null
        var clashEntryFailures = 0
        fun done(found: List<AbstractBean>, failures: List<ImportFailure> = emptyList()) =
            ImportParseReport(found, failures)

        // Untrusted YAML: SafeConstructor builds only maps/lists/scalars (no Java class tags).
        // The local `!<str>` tag keeps the string meaning the old TypeDescription gave it.
        fun loadClashYaml(): Map<*, *> {
            val options = LoaderOptions().apply {
                codePointLimit = BoundedInput.JSON_BYTES
                maxAliasesForCollections = 50
                nestingDepthLimit = 50
                setAllowRecursiveKeys(false)
            }
            val constructor = object : SafeConstructor(options) {
                init { yamlConstructors[Tag("str")] = yamlConstructors[Tag.STR] }
            }
            return Yaml(constructor).load<Any?>(text) as Map<*, *>
        }

        val parsedClashYaml = if (text.contains("proxies:")) {
            runCatching { loadClashYaml() }.getOrElse { error ->
                if (error is kotlinx.coroutines.CancellationException) throw error
                null
            }
        } else {
            null
        }
        val hasClashProxyEntries =
            (parsedClashYaml?.get("proxies") as? List<*>)?.isNotEmpty() == true
        val textLines = text.lines()
        val clashProxiesKey = Regex("^\\s*proxies\\s*:\\s*(.*)$")
        val hasMalformedClashProxyList = parsedClashYaml == null && textLines.withIndex().any { (index, line) ->
            val match = clashProxiesKey.matchEntire(line) ?: return@any false
            val inlineValue = match.groupValues[1].substringBefore('#').trim()
            when {
                inlineValue.startsWith("[") -> true
                inlineValue.isNotEmpty() -> false
                else -> textLines.drop(index + 1)
                    .firstOrNull { it.isNotBlank() && !it.trimStart().startsWith("#") }
                    ?.let { it.trimStart().startsWith("-") } == true
            }
        }

        if (hasClashProxyEntries || hasMalformedClashProxyList) {

            // clash & meta
            var entryFailures = 0
            // E1：整体解析失败时，已处理过的条目数决定它该占哪个编号。
            // 修复前固定用 1，会与 clashFailures 里已按 clashIndex+1 登记的
            // 失败撞号（两个 #1），用户按编号对不上来源位置。
            var clashEntriesSeen = 0

            try {

                val yaml = parsedClashYaml ?: loadClashYaml()

                val globalClientFingerprint = yaml["global-client-fingerprint"]?.toString() ?: ""
                val clashEntries = yaml["proxies"] as? List<*> ?: error(
                    app.getString(R.string.no_proxies_found_in_file)
                )

                for ((clashIndex, rawProxy) in clashEntries.withIndex()) {
                    clashEntriesSeen = clashIndex + 1
                    @Suppress("UNCHECKED_CAST")
                    val proxy = if (preserveSubscriptionBehavior) {
                        rawProxy as Map<String, Any?>
                    } else {
                        val proxyMap = rawProxy as? Map<*, *>
                        if (proxyMap == null || proxyMap.keys.any { it !is String }) {
                            clashFailures.add(
                                ImportFailure(
                                    clashIndex + 1,
                                    "clash",
                                    null,
                                    ImportFailure.INVALID_CLASH_ENTRY
                                )
                            )
                            continue
                        }
                        proxyMap as Map<String, Any?>
                    }
                    // Keep protocol matching identical to the legacy subscription parser.
                    val proxyType = (proxy["type"] as? String)?.lowercase()
                    val proxyName = proxy["name"]?.toString()?.takeIf { it.isNotBlank() }
                    if (proxyType.isNullOrBlank()) {
                        clashFailures.add(
                            ImportFailure(clashIndex + 1, "clash", proxyName, ImportFailure.MISSING_CLASH_TYPE)
                        )
                        continue
                    }

                    fun failIfClashEndpointIncomplete(
                        alternateServerKey: String? = null,
                        supportsPortRanges: Boolean = false,
                        targetMap: Map<String, Any?> = proxy,
                    ): Boolean {
                        if (preserveSubscriptionBehavior) return false
                        val server = targetMap["server"]?.toString()?.takeIf { it.isNotBlank() }
                        val alternateServer = alternateServerKey?.let { key ->
                            targetMap[key]?.toString()?.takeIf { it.isNotBlank() }
                        }
                        if (server == null && alternateServer == null) {
                            clashFailures.add(
                                ImportFailure(
                                    clashIndex + 1,
                                    proxyType,
                                    proxyName,
                                    ImportFailure.MISSING_CLASH_SERVER,
                                )
                            )
                            return true
                        }
                        val port = targetMap["port"]?.toString()?.takeIf { it.isNotBlank() }
                        val ports = targetMap["ports"]?.toString()?.takeIf { it.isNotBlank() }
                        val hasPort = if (supportsPortRanges) {
                            port != null || ports != null
                        } else {
                            port?.toIntOrNull() != null
                        }
                        if (!hasPort) {
                            clashFailures.add(
                                ImportFailure(
                                    clashIndex + 1,
                                    proxyType,
                                    proxyName,
                                    ImportFailure.INVALID_CLASH_PORT,
                                )
                            )
                            return true
                        }
                        return false
                    }

                    try {
                        when (proxyType) {
                        "socks5" -> {
                            if (failIfClashEndpointIncomplete()) continue
                            proxies.add(SOCKSBean().apply {
                                serverAddress = proxy["server"] as String
                                serverPort = proxy["port"].toString().toInt()
                                username = proxy["username"]?.toString()
                                password = proxy["password"]?.toString()
                                name = proxy["name"]?.toString()
                            })
                        }

                        "http" -> {
                            if (failIfClashEndpointIncomplete()) continue
                            proxies.add(HttpBean().apply {
                                serverAddress = proxy["server"] as String
                                serverPort = proxy["port"].toString().toInt()
                                username = proxy["username"]?.toString()
                                password = proxy["password"]?.toString()
                                setTLS(proxy["tls"]?.toString() == "true")
                                sni = proxy["sni"]?.toString()
                                name = proxy["name"]?.toString()
                                allowInsecure = proxy["skip-cert-verify"]?.toString() == "true"
                            })
                        }

                        "ss" -> {
                            if (failIfClashEndpointIncomplete()) continue
                            val ssPlugin = mutableListOf<String>()
                            if (proxy.contains("plugin")) {
                                val opts = proxy["plugin-opts"] as Map<String, Any?>
                                when (proxy["plugin"]) {
                                    "obfs" -> {
                                        ssPlugin.apply {
                                            add("obfs-local")
                                            add("obfs=" + (opts["mode"]?.toString() ?: ""))
                                            add("obfs-host=" + (opts["host"]?.toString() ?: ""))
                                        }
                                    }

                                    "v2ray-plugin" -> {
                                        ssPlugin.apply {
                                            add("v2ray-plugin")
                                            val mode = opts["mode"]?.toString() ?: "websocket"
                                            if (mode.isNotBlank()) add("mode=$mode")
                                            if (opts["tls"]?.toString() == "true") add("tls")
                                            val host = opts["host"]?.toString()
                                            if (!host.isNullOrBlank()) add("host=$host")
                                            val path = opts["path"]?.toString()
                                            if (!path.isNullOrBlank()) add("path=$path")
                                            if (opts["mux"]?.toString() == "true") {
                                                add("mux=8")
                                            } else {
                                                add("mux=0")
                                            }
                                        }
                                    }
                                }
                            }
                            proxies.add(ShadowsocksBean().apply {
                                serverAddress = proxy["server"] as String
                                serverPort = proxy["port"].toString().toInt()
                                password = proxy["password"]?.toString()
                                method = clashCipher(proxy["cipher"] as String)
                                plugin = ssPlugin.joinToString(";")
                                name = proxy["name"]?.toString()
                            })
                        }

                        "ssr" -> {
                            if (failIfClashEndpointIncomplete()) continue
                            proxies.add(ShadowsocksRBean().apply {
                                for (opt in proxy) {
                                    if (opt.value == null) continue
                                    when (opt.key) {
                                        "name" -> name = opt.value.toString()
                                        "server" -> serverAddress = opt.value as String
                                        "port" -> serverPort = opt.value.toString().toInt()
                                        "cipher" -> method = clashCipher(opt.value as String)
                                        "password" -> password = opt.value.toString()
                                        "obfs" -> obfs = opt.value as String
                                        "protocol" -> protocol = opt.value as String
                                        "obfs-param" -> obfsParam = opt.value.toString()
                                        "protocol-param" -> protocolParam = opt.value.toString()
                                    }
                                }
                            })
                        }

                        "vmess", "vless", "trojan", "xhttp", "splithttp" -> {
                            val bean = when (proxyType) {
                                "vmess" -> VMessBean()
                                "vless" -> VMessBean().apply {
                                    alterId = -1 // make it VLESS
                                    packetEncoding = 2 // clash meta default XUDP
                                }
                                "xhttp", "splithttp" -> VMessBean().apply {
                                    alterId = -1
                                    type = "xhttp"
                                    packetEncoding = 2
                                }
                                "trojan" -> TrojanBean().apply {
                                    security = "tls"
                                }

                                else -> error("impossible")
                            }

                            val server = proxy["server"]?.toString()
                            val port = proxy["port"]?.toString()?.toIntOrNull()
                            if (server == null || port == null ||
                                (!preserveSubscriptionBehavior && server.isBlank())
                            ) {
                                if (!preserveSubscriptionBehavior) {
                                    val reason = if (server.isNullOrBlank()) {
                                        ImportFailure.MISSING_CLASH_SERVER
                                    } else {
                                        ImportFailure.INVALID_CLASH_PORT
                                    }
                                    clashFailures.add(
                                        ImportFailure(clashIndex + 1, proxyType, proxyName, reason)
                                    )
                                }
                                continue
                            }
                            bean.serverAddress = server
                            bean.serverPort = port

                            for (opt in proxy) {
                                when (opt.key) {
                                    "name" -> bean.name = opt.value?.toString()
                                    "password" -> if (bean is TrojanBean) bean.password =
                                        opt.value?.toString()

                                    "uuid" -> if (bean is VMessBean) bean.uuid =
                                        opt.value?.toString()

                                    "alterId" -> if (bean is VMessBean && !bean.isVLESS) bean.alterId =
                                        opt.value?.toString()?.toIntOrNull()

                                    "cipher" -> if (bean is VMessBean && !bean.isVLESS) bean.encryption =
                                        (opt.value as? String)

                                    "flow" -> if (bean is VMessBean && bean.isVLESS) {
                                        (opt.value as? String)?.let {
                                            if (it.contains("xtls-rprx-vision")) {
                                                bean.encryption = "xtls-rprx-vision"
                                            }
                                        }
                                    }

                                    "encryption" -> if (bean is VMessBean && bean.isVLESS) {
                                        bean.vlessEncryption = opt.value?.toString() ?: ""
                                    }

                                    "packet-encoding" -> if (bean is VMessBean) {
                                        bean.packetEncoding = when ((opt.value as? String)) {
                                            "packetaddr" -> 1
                                            "xudp" -> 2
                                            else -> 0
                                        }
                                    }

                                    "tls" -> if (bean is VMessBean) {
                                        bean.security =
                                            if (opt.value as? Boolean == true) "tls" else ""
                                    }

                                    "servername", "sni" -> bean.sni = opt.value?.toString()

                                    "alpn" -> bean.alpn =
                                        (opt.value as? List<Any>)?.joinToString("\n")

                                    "skip-cert-verify" -> bean.allowInsecure =
                                        opt.value as? Boolean == true

                                    "client-fingerprint" -> bean.utlsFingerprint =
                                        opt.value as String

                                    "reality-opts" -> (opt.value as? Map<String, Any?>)?.also {
                                        for (realityOpt in it) {
                                            bean.security = "tls"

                                            when (realityOpt.key) {
                                                "public-key" -> bean.realityPubKey =
                                                    realityOpt.value?.toString()

                                                "short-id" -> bean.realityShortId =
                                                    realityOpt.value?.toString()

                                                "support-x25519mlkem768", "support_x25519mlkem768" ->
                                                    bean.realitySupportX25519MLKEM768 =
                                                        io.nekohasekai.sagernet.fmt.v2ray.parseRealityPQFlag(realityOpt.value)
                                            }
                                        }
                                    }

                                    "network" -> {
                                        when (opt.value) {
                                            "h2", "http" -> bean.type = "http"
                                            "ws", "grpc" -> bean.type = opt.value as String
                                            "xhttp", "splithttp" -> bean.type = "xhttp"
                                        }
                                    }

                                    "ws-opts" -> (opt.value as? Map<String, Any?>)?.also {
                                        for (wsOpt in it) {
                                            when (wsOpt.key) {
                                                "headers" -> (wsOpt.value as? Map<Any, Any?>)?.forEach { (key, value) ->
                                                    when (key.toString().lowercase()) {
                                                        "host" -> {
                                                            bean.host = value?.toString()
                                                        }
                                                    }
                                                }

                                                "path" -> {
                                                    bean.path = wsOpt.value?.toString()
                                                }

                                                "max-early-data" -> {
                                                    bean.wsMaxEarlyData =
                                                        wsOpt.value?.toString()?.toIntOrNull()
                                                }

                                                "early-data-header-name" -> {
                                                    bean.earlyDataHeaderName =
                                                        wsOpt.value?.toString()
                                                }

                                                "v2ray-http-upgrade" -> {
                                                    if (wsOpt.value as? Boolean == true) {
                                                        bean.type = "httpupgrade"
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    "h2-opts" -> (opt.value as? Map<String, Any?>)?.also {
                                        for (h2Opt in it) {
                                            when (h2Opt.key) {
                                                "host" -> bean.host =
                                                    (h2Opt.value as? List<Any>)?.joinToString("\n")

                                                "path" -> bean.path = h2Opt.value?.toString()
                                            }
                                        }
                                    }

                                    "http-opts" -> (opt.value as? Map<String, Any?>)?.also {
                                        for (httpOpt in it) {
                                            when (httpOpt.key) {
                                                "path" -> bean.path =
                                                    (httpOpt.value as? List<Any>)?.joinToString("\n")

                                                "headers" -> {
                                                    (httpOpt.value as? Map<Any, List<Any>>)?.forEach { (key, value) ->
                                                        when (key.toString().lowercase()) {
                                                            "host" -> {
                                                                bean.host = value.joinToString("\n")
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    "grpc-opts" -> (opt.value as? Map<String, Any?>)?.also {
                                        for (grpcOpt in it) {
                                            when (grpcOpt.key) {
                                                "grpc-service-name" -> bean.path =
                                                    grpcOpt.value?.toString()
                                            }
                                        }
                                    }

                                    "xhttp-opts", "splithttp-opts" -> {
                                        bean.type = "xhttp"
                                        (opt.value as? Map<String, Any?>)?.also { xhttpOpts ->
                                            xhttpOpts["host"]?.toString()?.let {
                                                bean.host = it
                                            }
                                            xhttpOpts["path"]?.toString()?.let {
                                                bean.path = it
                                            }
                                            xhttpOpts["mode"]?.toString()?.let {
                                                bean.xhttpMode = normalizeXhttpMode(it)
                                            }

                                            bean.xhttpExtra = XhttpExtraConverter.clashToSingBox(xhttpOpts)
                                        }
                                    }

                                    "smux" -> (opt.value as? Map<String, Any?>)?.also {
                                        for (smuxOpt in it) {
                                            when (smuxOpt.key) {
                                                "enabled" -> bean.enableMux =
                                                    smuxOpt.value.toString() == "true"

                                                "max-streams" -> bean.muxConcurrency =
                                                    smuxOpt.value.toString().toInt()

                                                "padding" -> bean.muxPadding =
                                                    smuxOpt.value.toString() == "true"
                                            }
                                        }
                                    }

                                    "ech-opts" -> (opt.value as? Map<String, Any?>)?.also {
                                        for (echOpt in it) {
                                            when (echOpt.key) {
                                                "enable" -> bean.enableECH =
                                                    echOpt.value.toString() == "true"

                                                "config" -> bean.echConfig =
                                                    echOpt.value?.toString()
                                            }
                                        }
                                    }
                                }
                            }
                            proxies.add(bean)
                        }

                        "anytls" -> {
                            if (failIfClashEndpointIncomplete()) continue
                            val bean = AnyTLSBean()
                            for (opt in proxy) {
                                if (opt.value == null) continue
                                when (opt.key.replace("_", "-")) {
                                    "name" -> bean.name = opt.value.toString()
                                    "server" -> bean.serverAddress = opt.value as String
                                    "port" -> bean.serverPort = opt.value.toString().toInt()
                                    "password" -> bean.password = opt.value.toString()
                                    "client-fingerprint" -> bean.utlsFingerprint =
                                        opt.value as String

                                    "sni" -> bean.sni = opt.value.toString()
                                    "skip-cert-verify" -> bean.allowInsecure =
                                        opt.value.toString() == "true"

                                    "alpn" -> {
                                        val alpn = (opt.value as? (List<String>))
                                        bean.alpn = alpn?.joinToString("\n")
                                    }
                                    "reality-pub-key", "public-key" -> bean.realityPubKey =
                                        opt.value.toString()
                                    "reality-short-id", "short-id" -> bean.realityShortId =
                                        opt.value.toString()
                                }
                            }
                            proxies.add(bean)
                        }

                        "wireguard", "amneziawg", "awg" -> {
                            // Clash Meta may carry the endpoint in peers[0] while interface fields
                            // (private-key, ip, mtu) stay at the top level; peer values win on overlap.
                            val peers = proxy["peers"] as? List<Map<String, Any?>>
                            val configToUse = peers?.firstOrNull()?.let { peer -> (proxy - "peers") + peer } ?: proxy
                            if (failIfClashEndpointIncomplete(targetMap = configToUse)) continue
                            val awgOptions = (proxy["amnezia-wg-option"] ?: proxy["amnezia_wg_option"])
                                as? Map<*, *>

                            val bean = WireGuardBean().apply {
                                name = proxy["name"].toString()
                                amneziaWG = proxyType != "wireguard" || awgOptions != null
                                val parameters = mutableMapOf<String, String>()
                                for (source in listOf(configToUse, proxy, awgOptions)) {
                                    source?.forEach { (field, value) ->
                                        if (value != null) parameters[field.toString().awgKey()] = value.toString()
                                    }
                                }
                                replaceAwgParameters(parameters)
                                if (isAwg) {
                                    tunnelDns = when (val value = proxy["dns"]) {
                                        is List<*> -> value.filterNotNull().joinToString(",")
                                        else -> value?.toString().orEmpty()
                                    }
                                }

                                for ((key, value) in proxy + configToUse) {
                                    when (key.replace("_", "-")) {
                                        "server" -> serverAddress = value.toString()
                                        "port" -> serverPort = value.toString().toIntOrNull() ?: 0
                                        "mtu" -> mtu = value.toString().toIntOrNull() ?: 0
                                        "ip" -> {
                                            val ipValue = value.toString()
                                            localAddress = if (!ipValue.contains("/")) {
                                                "$ipValue/32"
                                            } else {
                                                ipValue
                                            }
                                        }
                                        "ipv6" -> {
                                            val ipv6Value = value.toString()
                                            val processedIPv6Value = if (!ipv6Value.contains("/")) {
                                                "$ipv6Value/128"
                                            } else {
                                                ipv6Value
                                            }
                                            if (localAddress.isNullOrEmpty()) {
                                                localAddress = processedIPv6Value
                                            } else {
                                                localAddress += "\n$processedIPv6Value"
                                            }
                                        }
                                        "private-key" -> privateKey = value.toString()
                                        "public-key" -> peerPublicKey = value.toString()
                                        "pre-shared-key", "preshared-key" -> peerPreSharedKey = value.toString()
                                        "reserved" -> {
                                            val reservedValue = value
                                            when (reservedValue) {
                                                is List<*> -> {
                                                    if (reservedValue.size == 1) {
                                                        reserved = reservedValue[0].toString().replace("[\\[\\] ]".toRegex(), "")
                                                    } else {
                                                        reserved = reservedValue.joinToString("\n") { it.toString() }
                                                    }
                                                }
                                                else -> {
                                                    reserved = reservedValue.toString().replace("[\\[\\] ]".toRegex(), "")
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            proxies.add(bean)
                        }

                        "hysteria" -> {
                            if (failIfClashEndpointIncomplete(supportsPortRanges = true)) continue
                            val bean = HysteriaBean()
                            bean.protocolVersion = 1
                            var hopPorts = ""
                            for (opt in proxy) {
                                if (opt.value == null) continue
                                when (opt.key.replace("_", "-")) {
                                    "name" -> bean.name = opt.value.toString()
                                    "server" -> bean.serverAddress = opt.value as String
                                    "port" -> bean.serverPorts = opt.value.toString()
                                    "ports" -> hopPorts = opt.value.toString()

                                    "obfs" -> bean.obfuscation = opt.value.toString()

                                    "auth-str" -> {
                                        bean.authPayloadType = HysteriaBean.TYPE_STRING
                                        bean.authPayload = opt.value.toString()
                                    }

                                    "sni" -> bean.sni = opt.value.toString()

                                    "skip-cert-verify" -> bean.allowInsecure =
                                        opt.value.toString() == "true"

                                    "up" -> bean.uploadMbps =
                                        opt.value.toString().substringBefore(" ").toIntOrNull()
                                            ?: 100

                                    "down" -> bean.downloadMbps =
                                        opt.value.toString().substringBefore(" ").toIntOrNull()
                                            ?: 100

                                    "recv-window-conn" -> bean.connectionReceiveWindow =
                                        opt.value.toString().toIntOrNull() ?: 0

                                    "recv-window" -> bean.streamReceiveWindow =
                                        opt.value.toString().toIntOrNull() ?: 0

                                    "disable-mtu-discovery" -> bean.disableMtuDiscovery =
                                        opt.value.toString() == "true" || opt.value.toString() == "1"

                                    "alpn" -> {
                                        val alpn = (opt.value as? (List<String>))
                                        bean.alpn = alpn?.joinToString("\n") ?: "h3"
                                    }
                                }
                            }
                            if (hopPorts.isNotBlank()) {
                                bean.serverPorts = hopPorts
                            }
                            proxies.add(bean)
                        }

                        "hysteria2" -> {
                            if (failIfClashEndpointIncomplete(supportsPortRanges = true)) continue
                            val bean = HysteriaBean()
                            bean.protocolVersion = 2
                            var hopPorts = ""
                            for (opt in proxy) {
                                if (opt.value == null) continue
                                when (opt.key.replace("_", "-")) {
                                    "name" -> bean.name = opt.value.toString()
                                    "server" -> bean.serverAddress = opt.value as String
                                    "port" -> bean.serverPorts = opt.value.toString()
                                    "ports" -> hopPorts = opt.value.toString()

                                    "obfs-password" -> bean.obfuscation = opt.value.toString()

                                    "password" -> bean.authPayload = opt.value.toString()

                                    "sni" -> bean.sni = opt.value.toString()

                                    "skip-cert-verify" -> bean.allowInsecure =
                                        opt.value.toString() == "true"

                                    "up" -> bean.uploadMbps =
                                        opt.value.toString().substringBefore(" ").toIntOrNull() ?: 0

                                    "down" -> bean.downloadMbps =
                                        opt.value.toString().substringBefore(" ").toIntOrNull() ?: 0
                                }
                            }
                            if (hopPorts.isNotBlank()) {
                                bean.serverPorts = hopPorts
                            }
                            proxies.add(bean)
                        }

                        "tuic" -> {
                            if (failIfClashEndpointIncomplete(alternateServerKey = "ip")) continue
                            val bean = TuicBean()
                            var ip = ""
                            for (opt in proxy) {
                                if (opt.value == null) continue
                                when (opt.key.replace("_", "-")) {
                                    "name" -> bean.name = opt.value.toString()
                                    "server" -> bean.serverAddress = opt.value.toString()
                                    "ip" -> ip = opt.value.toString()
                                    "port" -> bean.serverPort = opt.value.toString().toInt()

                                    "token" -> {
                                        bean.protocolVersion = 4
                                        bean.token = opt.value.toString()
                                    }

                                    "uuid" -> bean.uuid = opt.value.toString()

                                    "password" -> bean.token = opt.value.toString()

                                    "skip-cert-verify" -> bean.allowInsecure =
                                        opt.value.toString() == "true"

                                    "disable-sni" -> bean.disableSNI =
                                        opt.value.toString() == "true"

                                    "reduce-rtt" -> bean.reduceRTT =
                                        opt.value.toString() == "true"

                                    "sni" -> bean.sni = opt.value.toString()

                                    "alpn" -> {
                                        val alpn = (opt.value as? (List<String>))
                                        bean.alpn = alpn?.joinToString("\n")
                                    }

                                    "congestion-controller" -> bean.congestionController =
                                        opt.value.toString()

                                    "udp-relay-mode" -> bean.udpRelayMode = opt.value.toString()

                                }
                            }
                            if (ip.isNotBlank()) {
                                bean.serverAddress = ip
                                if (bean.sni.isNullOrBlank() && !bean.serverAddress.isNullOrBlank() && !bean.serverAddress.isIpAddress()) {
                                    bean.sni = bean.serverAddress
                                }
                            }
                            proxies.add(bean)
                        }

                        "snell" -> {
                            if (failIfClashEndpointIncomplete()) continue
                            val bean = parseClashSnell(proxy)
                            proxies.add(bean)
                        }
                        else -> {
                            clashFailures.add(
                                ImportFailure(
                                    clashIndex + 1,
                                    proxyType,
                                    proxyName,
                                    ImportFailure.UNSUPPORTED_CLASH_TYPE
                                )
                            )
                        }
                    }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    // Keep diagnostics free of proxy fields while retaining a user-facing reason.
                    entryFailures++
                    Logs.w("Clash proxy entry skipped (${e.javaClass.simpleName})")
                    clashFailures.add(
                        ImportFailure(
                            clashIndex + 1,
                            proxyType,
                            proxyName,
                            if (e is NumberFormatException) {
                                ImportFailure.INVALID_CLASH_PORT
                            } else {
                                ImportFailure.INVALID_CLASH_ENTRY
                            }
                        )
                    )
                }
            }

                // Fix ent
                proxies.forEach {
                    it.initializeDefaultValues()
                    if (it is StandardV2RayBean) {
                        // 1. SNI
                        if (it.isTLS() && it.sni.isNullOrBlank() && !it.host.isNullOrBlank() && !it.host.isIpAddress()) {
                            it.sni = it.host
                        }
                        // 2. globalClientFingerprint
                        if (!it.realityPubKey.isNullOrBlank() && it.utlsFingerprint.isNullOrBlank()) {
                            it.utlsFingerprint = globalClientFingerprint
                            if (it.utlsFingerprint.isNullOrBlank()) it.utlsFingerprint = "chrome"
                        }
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Logs.w("Clash subscription parse failed (${e.javaClass.simpleName})")
                // E1：接在已处理条目之后，不与逐条失败撞号。
                clashFailures.add(
                    ImportFailure(clashEntriesSeen + 1, "clash", null, ImportFailure.INVALID_CLASH_ENTRY)
                )
            }
            clashEntryFailures = entryFailures
            if (proxies.isNotEmpty()) {
                kotlinx.coroutines.currentCoroutineContext()[SubscriptionParseFailures]?.commit(entryFailures)
                return done(proxies, clashFailures)
            }
        } else if (text.contains("[Interface]")) {
            // wireguard / amneziawg
            try {
                proxies.addAll(parseWireGuardConfig(text).map {
                    val prefix = if (it.isAwg) "[AWG-Compat] " else ""
                    if (fileName.isNotBlank()) it.name = prefix + fileName.removeSuffix(".conf")
                    else if (it.isAwg && !it.name.startsWith("[AWG-Compat]")) it.name = prefix + (it.name.ifBlank { "WireGuard" })
                    it
                })
                if (proxies.isNotEmpty()) {
                    return done(proxies)
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Logs.w("WireGuard subscription parse failed (${e.javaClass.simpleName})")
            }
        }

        try {
            val json = JSONTokener(text).nextValue()
            val jsonProxies = parseJSON(json)
            if (!jsonProxies.isNullOrEmpty()) {
                return done(jsonProxies)
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (ignored: Exception) {
        }

        try {
            val base64Decoded = text.decodeBase64UrlSafe()
            val parsed = parseShareLinks(
                base64Decoded,
                reportUnsupportedSchemes = !preserveSubscriptionBehavior,
            )
            if (parsed.proxies.isNotEmpty()) {
                return parsed
            }
            linkReport = parsed
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: SubscriptionFoundException) {
            // E1：base64 编码的单个订阅链接必须占 1 个编号并触发跳转。
            // 修复前它被下面的 catch (ignored: Exception) 吞掉：既不占编号
            // （后续条目编号前移，失败 #N 对不上来源位置），也不跳转。
            // 与下方明文路径一致地继续上抛，由调用方按 skippedItems(1) 处理。
            throw e
        } catch (ignored: Exception) {
        }

        try {
            val parsed = parseShareLinks(
                text,
                reportUnsupportedSchemes = !preserveSubscriptionBehavior,
            )
            if (parsed.proxies.isNotEmpty()) {
                return parsed
            }
            if (parsed.failures.isNotEmpty() || linkReport?.failures.isNullOrEmpty()) linkReport = parsed
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: SubscriptionFoundException) {
            throw e
        } catch (ignored: Exception) {
        }

        // Nothing parsed: keep the most specific reasons for the caller to show.
        if (preserveSubscriptionBehavior) {
            kotlinx.coroutines.currentCoroutineContext()[SubscriptionParseFailures]?.commit(clashEntryFailures)
        }
        if (clashFailures.isNotEmpty()) return done(emptyList(), clashFailures)
        return ImportParseReport(emptyList(), linkReport?.failures.orEmpty(), linkReport?.itemCount ?: 0)
    }

    fun clashCipher(cipher: String): String {
        return when (cipher) {
            "dummy" -> "none"
            else -> cipher
        }
    }

    fun parseJSON(json: Any): List<AbstractBean> {
        val proxies = ArrayList<AbstractBean>()

        if (json is JSONObject) {
            when {
                json.has("server") && (json.has("up") || json.has("up_mbps")) -> {
                    return listOf(json.parseHysteria1Json())
                }

                json.has("method") && json.has("obfs") && json.has("protocol") -> {
                    return listOf(json.parseShadowsocksR())
                }

                json.has("method") -> {
                    return listOf(json.parseShadowsocks())
                }

                json.has("remote_addr") -> {
                    return listOf(json.parseTrojanGo())
                }

                json.has("outbounds") || json.has("endpoints") -> {
                    val outbounds = json.optJSONArray("outbounds")
                        ?: JSONArray()
                    return outbounds
                        .filterIsInstance<JSONObject>()
                        .mapNotNull {
                            val ty = it.getStr("type")
                            if (ty == null || ty == "" ||
                                ty == "dns" || ty == "block" || ty == "direct" || ty == "selector" || ty == "urltest"
                            ) {
                                null
                            } else {
                                it
                            }
                        }.map {
                            // 优先将 sing-box outbound 还原为原生协议 Bean，
                            // 不支持的类型或解析失败时回退为自定义 JSON
                            runCatching { parseSingBoxOutbound(it) }.getOrNull()
                                ?: ConfigBean().apply {
                                    applyDefaultValues()
                                    type = 1
                                    config = it.toStringPretty()
                                    name = it.getStr("tag")
                                }
                        }
                        .plus(runCatching {
                            parseWireGuardEndpoints(
                                JavaUtil.gson.fromJson(json.toString(), com.google.gson.JsonObject::class.java)
                            )
                        }.getOrDefault(emptyList()))
                }

                json.has("server") && json.has("server_port") -> {
                    return listOf(ConfigBean().applyDefaultValues().apply {
                        type = 1
                        config = json.toStringPretty()
                    })
                }
            }
        } else {
            json as JSONArray
            json.forEach { _, it ->
                if (isJsonObjectValid(it)) {
                    proxies.addAll(parseJSON(it))
                }
            }
        }

        proxies.forEach { it.initializeDefaultValues() }
        return proxies
    }

    fun isDefaultGroupName(name: String?): Boolean {
        val currentName = name.orEmpty().trim()
        if (currentName.isEmpty()) return true
        val defaultKeywords = listOf(
            "My group",
            "MY GROUP",
            "我的分组",
            "Group",
            "分组",
            "Subscription",
            "订阅",
            "Default",
            "默认",
            "Ungrouped",
            "未分组",
            "PROXY",
            "Proxy",
            "节点选择"
        )
        if (defaultKeywords.any { currentName.equals(it, ignoreCase = true) }) return true
        if (currentName.startsWith("Subscription #") ||
            currentName.startsWith("订阅 #") ||
            currentName.startsWith("Group #") ||
            currentName.startsWith("分组 #")
        ) return true
        return false
    }

    fun extractAirportName(
        subscriptionLink: String,
        filenameHeader: String? = null,
        profileTitleHeader: String? = null,
        proxies: List<AbstractBean> = emptyList()
    ): String? {
        // 1. HTTP 响应头
        // 1.1 content-disposition 中的 filename
        if (!filenameHeader.isNullOrBlank()) {
            var extracted: String? = null
            if (filenameHeader.contains("filename*=", ignoreCase = true)) {
                val starPart = filenameHeader.substringAfter("filename*=", "").substringBefore(";").trim()
                val rawEncoded = starPart.substringAfter("''", starPart)
                try {
                    extracted = java.net.URLDecoder.decode(rawEncoded.replace("\"", ""), "UTF-8").trim()
                } catch (_: Throwable) {}
            }
            if (extracted.isNullOrBlank()) {
                extracted = Util.decodeFilename(filenameHeader).trim()
            }
            val cleanName = extracted.replace(Regex("\\.(ya?ml|txt|json|conf|sub)$", RegexOption.IGNORE_CASE), "").trim()
            val genericNames = setOf("subscription", "clash", "sub", "config", "nodes", "default", "proxies", "subscribe")
            if (cleanName.isNotBlank() && !genericNames.contains(cleanName.lowercase())) {
                return cleanName
            }
        }

        // 1.2 profile-title / x-profile-title
        if (!profileTitleHeader.isNullOrBlank()) {
            var title = profileTitleHeader.trim()
            if (title.startsWith("base64:", ignoreCase = true)) {
                try {
                    val decodedBytes = android.util.Base64.decode(title.substring(7), android.util.Base64.DEFAULT)
                    title = String(decodedBytes, Charsets.UTF_8).trim()
                } catch (_: Throwable) {
                }
            } else {
                try {
                    title = java.net.URLDecoder.decode(title, "UTF-8").trim()
                } catch (_: Throwable) {
                }
            }
            if (title.isNotBlank()) {
                return title
            }
        }

        // 2. URL Query 参数: name 或 title
        try {
            val httpUrl = subscriptionLink.toHttpUrlOrNull()
            if (httpUrl != null) {
                val nameParam = httpUrl.queryParameter("name")?.trim()
                if (!nameParam.isNullOrBlank()) return nameParam
                val titleParam = httpUrl.queryParameter("title")?.trim()
                if (!titleParam.isNullOrBlank()) return titleParam
            }
        } catch (_: Throwable) {
        }

        // 3. 订阅链接二级域名（过滤常用 CDN/OSS/平台域名）
        try {
            val httpUrl = subscriptionLink.toHttpUrlOrNull()
            val host = httpUrl?.host?.trim()
            if (!host.isNullOrBlank() && !host.isIpAddress() && host != "localhost") {
                val commonDomains = setOf(
                    "github.com", "raw.githubusercontent.com", "github.io", "gitlab.com", "gitlab.io",
                    "workers.dev", "pages.dev", "cloudflare.com", "cloudfront.net", "fastly.net",
                    "vercel.app", "netlify.app", "render.com", "herokuapp.com", "jsdelivr.net",
                    "aliyuncs.com", "myqcloud.com", "amazonaws.com", "azure.com", "google.com"
                )
                val isCommon = commonDomains.any { host.equals(it, ignoreCase = true) || host.endsWith(".$it", ignoreCase = true) }
                if (!isCommon) {
                    val parts = host.split(".")
                    if (parts.size >= 2) {
                        val candidate = if (parts.size >= 3) parts[parts.size - 2] else parts[0]
                        val genericNames = setOf("sub", "subscribe", "subscription", "api", "node", "link", "app", "v2", "clash")
                        if (!genericNames.contains(candidate.lowercase()) && candidate.length >= 2) {
                            return candidate
                        }
                    }
                }
            }
        } catch (_: Throwable) {
        }

        // 4. 提取全部节点共有的前缀标识（例如 [极速云] 或 【极速云】）
        if (proxies.isNotEmpty()) {
            val names = proxies.map { it.displayName().trim() }.filter { it.isNotBlank() }
            if (names.isNotEmpty()) {
                val bracketPattern = Regex("^\\[([^\\]]+)\\]|^【([^】]+)】|^\\(([^\\)]+)\\)")
                val firstMatch = bracketPattern.find(names.first())
                if (firstMatch != null) {
                    val tag = (firstMatch.groups[1] ?: firstMatch.groups[2] ?: firstMatch.groups[3])?.value?.trim()
                    if (!tag.isNullOrBlank() && names.all { it.startsWith("[${tag}]") || it.startsWith("【${tag}】") || it.startsWith("(${tag})") }) {
                        return tag
                    }
                }

                val first = names.first()
                for (sep in listOf(" - ", " | ", "-", "|", "_")) {
                    if (first.contains(sep)) {
                        val candidatePrefix = first.substringBefore(sep).trim()
                        if (candidatePrefix.length in 2..20 && names.all { it.startsWith(candidatePrefix) }) {
                            return candidatePrefix
                        }
                    }
                }
            }
        }

        return null
    }

}
