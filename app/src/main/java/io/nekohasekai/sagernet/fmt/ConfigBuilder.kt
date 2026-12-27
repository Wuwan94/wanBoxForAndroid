// @author 雾晚
package io.nekohasekai.sagernet.fmt

import android.widget.Toast
import io.nekohasekai.sagernet.*
import io.nekohasekai.sagernet.bg.PerUserApps
import io.nekohasekai.sagernet.bg.SharedInterception
import io.nekohasekai.sagernet.bg.TunAddresses
import io.nekohasekai.sagernet.bg.proto.ClashControllerPort
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.database.ProxyEntity
import io.nekohasekai.sagernet.database.ProxyEntity.Companion.TYPE_CONFIG
import io.nekohasekai.sagernet.database.ProxyGroup
import io.nekohasekai.sagernet.database.SagerDatabase
import io.nekohasekai.sagernet.fmt.ConfigBuildResult.IndexEntity
import io.nekohasekai.sagernet.fmt.hysteria.HysteriaBean
import io.nekohasekai.sagernet.fmt.hysteria.buildSingBoxOutboundHysteriaBean
import io.nekohasekai.sagernet.fmt.internal.ChainBean
import io.nekohasekai.sagernet.fmt.internal.BalancerBean
import io.nekohasekai.sagernet.fmt.shadowsocks.ShadowsocksBean
import io.nekohasekai.sagernet.fmt.shadowsocks.buildSingBoxOutboundShadowsocksBean
import io.nekohasekai.sagernet.fmt.socks.SOCKSBean
import io.nekohasekai.sagernet.fmt.socks.buildSingBoxOutboundSocksBean
import io.nekohasekai.sagernet.fmt.ssh.SSHBean
import io.nekohasekai.sagernet.fmt.ssh.buildSingBoxOutboundSSHBean
import io.nekohasekai.sagernet.fmt.tuic.TuicBean
import io.nekohasekai.sagernet.fmt.tuic.buildSingBoxOutboundTuicBean
import io.nekohasekai.sagernet.fmt.juicity.JuicityBean
import io.nekohasekai.sagernet.fmt.juicity.buildSingBoxOutboundJuicityBean
import io.nekohasekai.sagernet.fmt.v2ray.StandardV2RayBean
import io.nekohasekai.sagernet.fmt.v2ray.buildSingBoxOutboundStandardV2RayBean
import io.nekohasekai.sagernet.fmt.shadowsocksr.ShadowsocksRBean
import io.nekohasekai.sagernet.fmt.shadowsocksr.buildSingBoxOutboundShadowsocksRBean
import io.nekohasekai.sagernet.fmt.snell.SnellBean
import io.nekohasekai.sagernet.fmt.snell.buildSingBoxOutboundSnellBean
import io.nekohasekai.sagernet.fmt.wireguard.WireGuardBean
import io.nekohasekai.sagernet.fmt.wireguard.buildAmneziaWGConfig
import io.nekohasekai.sagernet.fmt.wireguard.buildSingBoxEndpointWireGuardBean
import io.nekohasekai.sagernet.group.SubscriptionFetchEndpointStore
import io.nekohasekai.sagernet.ktx.Logs
import io.nekohasekai.sagernet.ktx.isIpAddress
import io.nekohasekai.sagernet.ktx.isIpAddressV6
import io.nekohasekai.sagernet.ktx.unwrapIPV6Host
import io.nekohasekai.sagernet.ktx.mkPort
import io.nekohasekai.sagernet.utils.PackageCache
import io.nekohasekai.sagernet.route.AppRouteIdentity
import io.nekohasekai.sagernet.route.InputMethodRouteMigration
import moe.matsuri.nb4a.*
import moe.matsuri.nb4a.SingBoxOptions.*
import moe.matsuri.nb4a.plugin.Plugins
import moe.matsuri.nb4a.proxy.anytls.AnyTLSBean
import moe.matsuri.nb4a.proxy.anytls.buildSingBoxOutboundAnyTLSBean
import moe.matsuri.nb4a.proxy.config.ConfigBean
import moe.matsuri.nb4a.proxy.shadowtls.ShadowTLSBean
import moe.matsuri.nb4a.proxy.shadowtls.buildSingBoxOutboundShadowTLSBean
import moe.matsuri.nb4a.utils.JavaUtil.gson
import moe.matsuri.nb4a.utils.Util
import moe.matsuri.nb4a.utils.listByLineOrComma
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
// @author 雾晚
import io.nekohasekai.sagernet.route.RouteRuleEditor
import io.nekohasekai.sagernet.route.RouteRulePriority
import io.nekohasekai.sagernet.route.RuleSetEntryFailure
import io.nekohasekai.sagernet.route.digestRuleSetFailures
import io.nekohasekai.sagernet.route.redactRuleSetEntryForLog
import io.nekohasekai.sagernet.route.resolveRuleSetEntries

/**
 * @author 雾晚 (B 路线)
 *
 * sing-box 1.15 起 TUN 默认使用 sing-tun 自研 Go 栈：生成配置省略已弃用的
 * `stack` 字段（旧字段计划 1.17 移除），不再显式写 `system`。
 * 评估与 fail-closed 复核见 docs/sing-box-1.15-assessment.zh-CN.md。
 * 测试 `ConfigBuilderLoadBalanceTest` 断言配置中不出现 `stack` 键。
 */

const val TAG_MIXED = "mixed-in"
const val TAG_SUB_FETCH = "sub-fetch-in"

const val TAG_PROXY = "proxy"
const val TAG_DIRECT = "direct"
const val TAG_BYPASS = "bypass"
const val TAG_BLOCK = "block"
const val TAG_FRAGMENT = "fragment"
const val TAG_DNS_HOSTS = "dns-hosts"

const val LOCALHOST = "127.0.0.1"

/**
 * Private/LAN, CGNAT (100.64.0.0/10) and link-local (169.254.0.0/16, fe80::/10) ranges bypassed
 * before clash_mode and user rules. Loopback/multicast/unspecified are not TUN destinations and
 * are intentionally omitted. IPv4 FakeIP (198.18.0.0/15) and IPv6 FakeIP (fc00::/18) are excluded.
 */
internal val LAN_DIRECT_CIDRS = listOf(
    "10.0.0.0/8",
    "100.64.0.0/10",
    "172.16.0.0/12",
    "192.168.0.0/16",
    "169.254.0.0/16",
    // IPv6 ULA minus FakeIP inet6_range fc00::/18 (sing-box default).
    "fc00:4000::/18",
    "fc00:8000::/17",
    "fd00::/8",
    "fe80::/10",
)

/** Config building runs on IO coroutines; Toast must be posted on the main looper. */
private fun showToastOnMain(message: CharSequence, duration: Int) {
    SagerNet.application.applicationScope.launch(Dispatchers.Main.immediate) {
        Toast.makeText(SagerNet.application, message, duration).show()
    }
}

// Only types backed by the target sing-box endpoint registry belong here. Keeping this
// whitelist explicit prevents a user-supplied legacy/custom outbound from being silently
// reinterpreted as an endpoint.
private val ENDPOINT_TYPES = setOf("wireguard")

private fun SingBoxOption.isGeneratedEndpoint(): Boolean {
    return this is Endpoint && type in ENDPOINT_TYPES
}

internal fun SingBoxOption.detourTo(nextTag: String) {
    if (this is Endpoint_WireGuardOptions) {
        val effectiveOptions = asMap()
        val listenPort = when (val value = effectiveOptions["listen_port"]) {
            is Number -> value.toInt()
            else -> value?.toString()?.toIntOrNull() ?: 0
        }
        if (listenPort > 0) {
            val endpointTag = effectiveOptions["tag"]?.toString()?.takeIf { it.isNotBlank() }
                ?: "<untagged>"
            throw IllegalArgumentException(
                "WireGuard endpoint '$endpointTag' cannot detour to '$nextTag' while " +
                    "listen_port is enabled; set listen_port to 0 or use WireGuard only " +
                    "in a chain position that does not require another hop."
            )
        }

        // sing-box exposes endpoints through OutboundManager, so selectors, URL tests and
        // other dialers can reference this tag directly. WireGuard also embeds DialerOptions,
        // allowing its own outbound connection to follow the existing T4A chain direction.
        detour = nextTag
        return
    }

    _hack_config_map["detour"] = nextTag
}

internal data class ChainHopTag(
    val tag: String,
    val reused: Boolean,
)

internal fun resolveChainHopTag(
    profileId: Long,
    proposedTag: String,
    needGlobal: Boolean,
    globalOutbounds: MutableMap<Long, String>,
): ChainHopTag {
    if (!needGlobal) return ChainHopTag(proposedTag, reused = false)

    val existingTag = globalOutbounds[profileId]
    if (existingTag != null) return ChainHopTag(existingTag, reused = true)

    globalOutbounds[profileId] = proposedTag
    return ChainHopTag(proposedTag, reused = false)
}

internal fun RouteOptions.ensureMainRouteFinal(mainProxyTag: String) {
    if (final_.isNullOrBlank()) final_ = mainProxyTag
}

/** preview.1 复审 P2-6：主链 → 顶层 selector → route.final 的接线结果。 */
internal data class MainProxyWiring(
    val selectorMembers: List<String>,
    val finalTag: String,
    val activeStrategyTag: String,
)

/**
 * 主链选择结果到顶层 selector 成员与 route.final 的纯判定（行为与抽取前一致）：
 * 任一顶层开关（selector/autoselect/loadbalance）开启时 final 走 TAG_PROXY 且
 * selector 成员为全部链 tag；否则 final 直接走主链 tag，无顶层 selector。
 */
internal fun planMainProxyWiring(
    mainChainTag: String?,
    selectorMembers: List<String>,
    activeStrategyTag: String,
    buildSelector: Boolean,
    useAutoSelect: Boolean,
    useLoadBalance: Boolean,
): MainProxyWiring {
    val topLevelSelector = buildSelector || useAutoSelect || useLoadBalance
    return MainProxyWiring(
        selectorMembers = if (topLevelSelector) selectorMembers else emptyList(),
        finalTag = if (topLevelSelector) TAG_PROXY else mainChainTag ?: TAG_PROXY,
        activeStrategyTag = activeStrategyTag,
    )
}

/** 把设置项 `fragmentInterval`（形如 "10-20"）转成 sing-box 的毫秒时长字符串。 */
internal fun fragmentIntervalDelay(interval: String): String {
    val first = interval.split("-").firstOrNull()?.trim()
    val num = first?.toLongOrNull() ?: 20L
    return "${num}ms"
}

/**
 * 在已有 outbound `tls` map 上合并 TLS 分片设置，保留 `enabled` / `server_name` 等既有字段。
 * sing-box v1.15.0-beta.2 起 `fragment` 为字符串（segment/disorder/record）且与 `record_fragment`
 * 互斥：这里只在现有配置既没有 `fragment` 也没有 `record_fragment` 时写入 `"segment"`。
 */
internal fun applyTLSFragmentOptions(tlsOptions: Map<*, *>, delay: String): Map<String, Any?> {
    val tlsMap = LinkedHashMap<String, Any?>()
    for ((key, value) in tlsOptions) {
        tlsMap[key.toString()] = value
    }
    if (tlsMap["fragment"] == null && tlsMap["record_fragment"] == null) {
        tlsMap["fragment"] = "segment"
    }
    if (tlsMap["fragment_fallback_delay"] == null) {
        tlsMap["fragment_fallback_delay"] = delay
    }
    return tlsMap
}

internal fun buildSelectorOutbound(defaultTag: String?, memberTags: List<String>, customTag: String? = null) =
    Outbound_SelectorOptions().apply {
        type = "selector"
        tag = customTag?.takeIf { it.isNotBlank() } ?: TAG_PROXY
        default_ = defaultTag
        // Endpoint tags are valid outbound references in sing-box 1.13; keep them as direct
        // group members instead of wrapping WireGuard in a removed outbound.
        outbounds = memberTags
    }

internal fun buildLoadBalanceOutbound(
    memberTags: List<String>,
    strategy: String? = null,
    testUrl: String? = null,
    intervalSec: Long? = null,
    toleranceMs: Int? = null,
    idleTimeoutStr: String? = null,
    interruptExist: Boolean? = null,
    customTag: String? = null
) =
    Outbound_SelectorOptions().apply {
        type = "loadbalance"
        tag = customTag?.takeIf { it.isNotBlank() } ?: TAG_PROXY
        outbounds = memberTags
        this.strategy = strategy ?: "round_robin"
        url = testUrl?.takeIf { it.isNotBlank() }
            ?: runCatching { DataStore.connectionTestURL }.getOrNull()?.takeIf { it.isNotBlank() }
            ?: "https://www.gstatic.com/generate_204"
        val iv = (intervalSec?.takeIf { it > 0 } ?: 300L).coerceAtLeast(10L)
        interval = "${iv}s"
        tolerance = toleranceMs?.takeIf { it >= 0 } ?: 300
        idle_timeout = idleTimeoutStr?.takeIf { it.isNotBlank() } ?: "${iv}s"
        interrupt_exist_connections = interruptExist ?: false
    }

internal fun buildUrlTestOutbound(
    memberTags: List<String>,
    testUrl: String? = null,
    intervalSec: Long? = null,
    toleranceMs: Int? = null,
    idleTimeoutStr: String? = null,
    interruptExist: Boolean? = null,
    customTag: String? = null,
    udpProbeServer: String? = null
) =
    Outbound_URLTestOptions().apply {
        type = "urltest"
        tag = customTag?.takeIf { it.isNotBlank() } ?: TAG_PROXY
        outbounds = memberTags
        url = testUrl?.takeIf { it.isNotBlank() }
            ?: "http://connectivitycheck.gstatic.com/generate_204"
        val parameters = io.nekohasekai.sagernet.group.editor.clampUrlTestParams(
            io.nekohasekai.sagernet.group.editor.UrlTestParameters(url.orEmpty(), intervalSec ?: 600L,
                toleranceMs?.takeIf { it >= 0 } ?: 100, idleTimeoutStr ?: "30m", false))
        interval = "${parameters.intervalSeconds}s"
        tolerance = parameters.toleranceMs
        idle_timeout = parameters.idleTimeout
        udp_probe = udpProbeServer?.let(::normalizeUdpProbeServer)?.let { endpoint ->
            moe.matsuri.nb4a.SingBoxOptions.URLTestUDPProbeOptions().apply { server = endpoint }
        }
        interrupt_exist_connections = parameters.interruptExisting
    }


/**
 * PR-3 autoselect 出站（OwnBox v26.12.12 buildAutoSelectOutbound 的 wanBox 适配）。
 * 显式 selectionMode（latency/priority/fallback）时生成；空 selectionMode 不走这里。
 * tiers 用 wanBox 本地持久化串 tierRules（BalancerTierScheduler 编解码），
 * assignBalancerTiers 返回与 memberEntities 索引对齐的层级下标；不移植上游
 * BalancerBean.tiers 对象字段与 BalancerMemberResolver.assignTierIndices。
 */
internal fun buildAutoSelectOutbound(
    balancer: BalancerBean,
    memberEntities: List<ProxyEntity>,
    memberTags: List<String>,
    customTag: String? = null,
    defaultTestUrl: String? = null,
    cacheKey: String = "",
): Outbound_AutoSelectOptions = Outbound_AutoSelectOptions().apply {
    type = "autoselect"
    tag = customTag?.takeIf { it.isNotBlank() } ?: TAG_PROXY
    cache_key = cacheKey.takeIf { it.isNotBlank() }

    val initialDelays = HashMap<String, Int>()
    val statusByTag = HashMap<String, Int>()
    val seedNow = System.currentTimeMillis()
    memberEntities.forEachIndexed { idx, member ->
        val mTag = memberTags.getOrNull(idx) ?: return@forEachIndexed
        // Only seed autoselect from pings/status measured within the URL-test TTL.
        val fresh = io.nekohasekai.sagernet.bg.proto.UrlTestCache.hasFresh(member, seedNow)
        statusByTag.putIfAbsent(mTag, if (fresh) member.status else 0)
        val isHealthyStatus = member.status != 2 && member.status != 3 && member.status >= 0
        if (fresh && isHealthyStatus && member.ping > 0) {
            initialDelays[mTag] = member.ping.coerceAtMost(65535)
        }
    }
    if (initialDelays.isNotEmpty()) {
        initial_delays = initialDelays
    }

    val uniqueTags = if (balancer.isPriorityMode() || balancer.isFallbackMode()) {
        memberTags.distinct()
    } else {
        memberTags.distinct().sortedWith(compareBy<String> { tag ->
            val status = statusByTag[tag] ?: 0
            val isFailed = status == 2 || status == 3 || status < 0
            val p = initialDelays[tag] ?: 0
            when {
                !isFailed && status == 1 && p > 0 -> 0
                !isFailed && p > 0 -> 1
                !isFailed -> 2
                else -> 3
            }
        }.thenBy { tag ->
            initialDelays[tag] ?: Int.MAX_VALUE
        })
    }
    outbounds = uniqueTags
    val fallbackUrl = defaultTestUrl?.takeIf { it.isNotBlank() }
        ?: runCatching { DataStore.connectionTestURL }.getOrNull()?.takeIf { it.isNotBlank() }
        ?: "https://cp.cloudflare.com/generate_204"
    url = balancer.testUrl?.takeIf { it.isNotBlank() } ?: fallbackUrl
    selection_mode = when {
        balancer.isFallbackMode() -> BalancerBean.SELECTION_FALLBACK
        balancer.isPriorityMode() -> BalancerBean.SELECTION_PRIORITY
        else -> BalancerBean.SELECTION_LATENCY
    }
    balance_enabled = if (balancer.isFallbackMode()) false else balancer.balanceEnabled
    balance_mode = balancer.balanceMode?.takeIf { it == BalancerBean.BALANCE_PER_CONNECTION }
        ?: BalancerBean.BALANCE_TIMED_ROTATION
    balance_interval = "${balancer.balanceIntervalSec.coerceAtLeast(1)}s"
    check_interval = "${balancer.interval.coerceAtLeast(5)}s"
    tolerance = balancer.calculateToleranceMs().coerceIn(0L, 65535L).toInt()
    interrupt_exist_connections = balancer.interruptOnSwitch
    learn_from_connections = balancer.learnFromConnections
    if (balancer.isFallbackMode()) {
        fallback_auto_revert = balancer.fallbackAutoRevert
        fallback_max_fails = balancer.fallbackMaxFails.coerceIn(1, 20)
        probe_timeout_ms = 3000
    }

    if (balancer.isPriorityMode() && memberEntities.size == memberTags.size) {
        val tierRules = decodeBalancerTierRules(balancer.tierRules)
        if (tierRules.isNotEmpty()) {
            val tierIndices = assignBalancerTiers(
                memberEntities.map { BalancerMemberRef(it.id, it.displayName()) },
                tierRules,
            )
            val tierCount = tierRules.size
            val buckets = List(tierCount) { ArrayList<String>() }
            val seenTags = HashSet<String>()
            memberEntities.forEachIndexed { idx, _ ->
                val mTag = memberTags[idx]
                val tIdx = tierIndices.getOrElse(idx) { tierCount }
                if (mTag in uniqueTags && tIdx in 0 until tierCount && seenTags.add(mTag)) {
                    buckets[tIdx].add(mTag)
                }
            }
            tiers = buckets
        }
    }
}

/**
 * B7c/O7 层级组出站 tag：`<balancerTag> [T<n>]`（层级 n 从 1 计）或
 * `<balancerTag> [FB]`（保底层级）。后缀格式与 Go 侧 `parseTierTagIndex`
 *（`libcore/protocol/urltest/outbound.go`）约定一致，Go 侧据此解析层级；
 * 普通节点链 tag 没有该后缀，Go 侧按未分层处理（全部视为同一层，
 * 行为与改动前一致）。readableTag 不清洗字符，只去重，后缀原样保留。
 */
internal fun tierGroupTag(balancerTag: String, tierIndex: Int, isFallback: Boolean): String =
    if (isFallback) "$balancerTag [FB]" else "$balancerTag [T${tierIndex + 1}]"

/** B1/O3 冷启动预排序（OwnBox 8.13 BalancerMemberResolver.sortForColdStart 的
 * wanBox 本地等价实现；wanBox 无 BalancerMemberResolver 解析层）。
 * status 语义与 ConfigurationFragment 的测速写回一致：
 * 1 健康、0 未测、2 不支持、3 失败。
 * 排序：健康有延迟在前（按延迟升序）、有延迟但未确认健康其次、未测再次、
 * 已知失败（2/3）在后。只改成员顺序，不改任何持久化数据；仅 leastPing
 * 策略调用，failover 等策略保持原有成员顺序（上游只对 blank/leastPing 排序）。
 *
 * B4/O1 结论：本排序是纯顺序（order-only），不判断种子新鲜度——ProxyEntity
 * 无探针时间戳字段（只有 status 与 ping），Kotlin 侧无法判定缓存延迟是否
 * 过期；种子过期判定（超过 3*interval 视为无种子）与 idle 后重选均在 Go 侧
 * 强制执行（libcore URLTestGroup.freshHistory / selectedFresh），此处不得
 * 另造一套过期判定。 */
internal fun sortBalancerMembersForColdStart(entities: List<ProxyEntity>): List<ProxyEntity> {
    if (entities.size <= 1) return entities
    return entities.sortedWith(
        compareBy<ProxyEntity> { entity ->
            when {
                entity.status == 1 && entity.ping > 0 -> 0
                entity.status != 2 && entity.status != 3 && entity.status >= 0 && entity.ping > 0 -> 1
                entity.status != 2 && entity.status != 3 && entity.status >= 0 -> 2
                else -> 3
            }
        }.thenBy { entity ->
            if (entity.ping > 0 && entity.status != 2 && entity.status != 3 && entity.status >= 0) {
                entity.ping
            } else {
                Int.MAX_VALUE
            }
        },
    )
}

private fun endpointTag(value: Any?): String? {
    return (value as? Map<*, *>)?.get("tag")?.toString()?.takeIf { it.isNotBlank() }
}

private fun mergeEndpointList(
    existing: List<*>, incoming: List<*>, prependNew: Boolean = false
): MutableList<Any?> {
    val result = existing.toMutableList()
    val additions = mutableListOf<Any?>()

    incoming.forEach { endpoint ->
        val tag = endpointTag(endpoint)
        val existingIndex = tag?.let { candidate ->
            result.indexOfFirst { endpointTag(it) == candidate }
        } ?: -1
        val additionIndex = tag?.let { candidate ->
            additions.indexOfFirst { endpointTag(it) == candidate }
        } ?: -1

        when {
            existingIndex >= 0 -> result[existingIndex] = endpoint
            additionIndex >= 0 -> additions[additionIndex] = endpoint
            else -> additions.add(endpoint)
        }
    }

    if (prependNew) result.addAll(0, additions) else result.addAll(additions)
    return result
}

@Suppress("UNCHECKED_CAST")
private fun mergeRootConfig(dst: MutableMap<String, Any?>, json: String) {
    if (json.isBlank()) return
    val source = gson.fromJson(json, dst.javaClass) as? Map<String, Any?> ?: return
    val remaining = source.toMutableMap()

    // Root custom config precedence is automatic < global < selected profile. For endpoints,
    // a later non-empty tag replaces the earlier object in place; distinct/untagged objects
    // coexist. The existing +key/key+ list extension syntax remains prepend/append respectively.
    val replacement = remaining.remove("endpoints")
    val prepended = remaining.remove("+endpoints")
    val appended = remaining.remove("endpoints+")
    Util.mergeMap(dst, remaining)

    fun merge(value: Any?, prependNew: Boolean = false) {
        if (value !is List<*>) {
            if (value != null) dst["endpoints"] = value
            return
        }
        val current = dst["endpoints"] as? List<*> ?: emptyList<Any?>()
        dst["endpoints"] = mergeEndpointList(current, value, prependNew)
    }

    merge(replacement)
    merge(prepended, prependNew = true)
    merge(appended)
}

internal fun finalizeRootConfig(
    options: MyOptions,
    globalCustomConfig: String = "",
    profileCustomConfig: String = "",
): MutableMap<String, Any?> {
    val generatedEndpoints = options.outbounds.orEmpty().filter { it.isGeneratedEndpoint() }
    generatedEndpoints
        .filterIsInstance<Endpoint_WireGuardOptions>()
        .filter { endpoint -> endpoint.asMap()["detour"]?.toString().isNullOrBlank() }
        .forEach { endpoint -> endpoint.detourTo(TAG_DIRECT) }
    options.endpoints = options.endpoints.orEmpty() + generatedEndpoints.map { it as Endpoint }
    options.outbounds = options.outbounds.orEmpty().filterNot { it.isGeneratedEndpoint() }

    val configMap = options.asMap()
    mergeRootConfig(configMap, globalCustomConfig)
    mergeRootConfig(configMap, profileCustomConfig)
    return configMap
}

class ConfigBuildResult(
    var config: String,
    var externalIndex: List<IndexEntity>,
    var mainEntId: Long,
    var trafficMap: Map<String, List<ProxyEntity>>,
    var profileTagMap: Map<Long, String>,
    val selectorGroupId: Long,
    val balancerMemberMap: Map<Long, List<Long>> = emptyMap(),
    // PR-3: 策略快照解析所需映射（StrategySnapshotHelper 消费；旧构造点走默认值）。
    val balancerTagMap: Map<Long, String> = emptyMap(),
    val outboundTagProfileMap: Map<String, Long> = emptyMap(),
    val activeStrategyTag: String = "",
    val activeStrategyKind: String = "",
    val activeStrategyId: Long = 0L,
) {
    data class IndexEntity(
        var chain: LinkedHashMap<Int, ProxyEntity>,
        val amneziaWG: Map<Int, AmneziaWGAdapter> = emptyMap(),
    )

    // AWG loopback SOCKS adapter owned by the runtime (Root: rootbox process;
    // app-process test instances: Libcore.startAmneziaWG). Keyed by adapter port.
    data class AmneziaWGAdapter(val config: String, val password: String, val prepare: Boolean)
}

private fun sanitizeDnsEntry(value: String): String {
    return value.filterNot { it.isISOControl() }.trim()
}

private fun parseDnsHosts(value: String): Map<String, List<String>> {
    val hosts = linkedMapOf<String, MutableList<String>>()
    value.lineSequence().forEach { line ->
        val trimmed = line.trim()
        if (trimmed.isEmpty() || trimmed.startsWith("#")) return@forEach
        val tokens = trimmed.split("\\s+".toRegex())
        if (tokens.size < 2) return@forEach
        val domain = tokens.first()
        val addresses = tokens.drop(1).filter { it.isIpAddress() }
        if (addresses.isEmpty()) return@forEach
        hosts.getOrPut(domain) { mutableListOf() }.addAll(addresses)
    }
    return hosts.mapValues { (_, addresses) -> addresses.distinct() }
}

private fun serverHostOf(bean: AbstractBean): String? {
    val fallback = bean.serverAddress?.takeIf { it.isNotBlank() }
    if (bean is ConfigBean) {
        return try {
            val map = gson.fromJson(bean.config, mutableMapOf<String, Any>().javaClass)
            map["server"]?.toString()?.takeIf { it.isNotBlank() } ?: fallback
        } catch (_: Exception) {
            fallback
        }
    }
    return fallback
}

fun clashModeStringOf(dashboardMode: Int): String = when (dashboardMode) {
    1 -> "global"
    2 -> "direct"
    else -> "rule"
}

enum class RootInboundBackend { EBPF, TUN }

/** Readable outbound tags: the first free name, else `name-1`, `name-2`, ... */
internal class ReadableTags(reserved: Iterable<String>) {
    private val taken = reserved.toMutableSet()

    fun allocate(name: String): String {
        var candidate = name
        var count = 0
        while (!taken.add(candidate)) {
            count++
            candidate = "$name-$count"
        }
        return candidate
    }

    companion object {
        /** Core tags plus every group name and editor draft name (their runtime tags). */
        fun reservedFor(groupNames: Iterable<String?>, draftNames: Iterable<String>): Set<String> = buildSet {
            addAll(listOf(TAG_DIRECT, TAG_BYPASS, TAG_BLOCK, TAG_FRAGMENT, TAG_MIXED, TAG_PROXY))
            (groupNames + draftNames).mapNotNull { it?.trim()?.takeIf(String::isNotEmpty) }.forEach(::add)
        }
    }
}

/** 单行旧式明文 HTTP DNS 且带显式端口（例如 http://127.0.0.1:8053/dns-query、http://[::1]:8053/dns-query）。 */
internal fun isLegacyPlainHttpDnsWithExplicitPort(line: String): Boolean {
    val rest = line.trimStart()
    if (!rest.startsWith("http://", ignoreCase = true)) return false
    val authority = rest.substring(7).takeWhile { it != '/' && it != '?' && it != '#' }
    val afterBracketedHost = if (authority.startsWith("[")) {
        val end = authority.indexOf(']')
        if (end < 0) authority else authority.substring(end + 1)
    } else authority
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
 * and show a Toast, and buildDnsServer additionally guards the scheme, so an invalid
 * `type = "udp"` server is never produced. Port-less `http://` legacy DoH entries still
 * upgrade to `https://` unchanged.
 */
internal fun upgradeLegacyPlainHttpDns(raw: String): String = raw.split("\n").joinToString("\n") { line ->
    val leading = line.takeWhile { it.isWhitespace() }
    val rest = line.substring(leading.length)
    if (rest.startsWith("http://", ignoreCase = true) && !isLegacyPlainHttpDnsWithExplicitPort(rest)) {
        leading + "https://" + rest.substring(7)
    } else line
}

/**
 * F2 LAN bypass rule generation (pure, deterministic). Rule shape/priority are unchanged from the
 * former ip_is_private rule; LAN_DIRECT_CIDRS restores its link-local coverage (169.254.0.0/16, fe80::/10):
 * both flags off -> no rule; only bypassLanInCore -> TAG_BYPASS ("bypass");
 * bypassLan on -> TAG_DIRECT (when both on, only one rule is emitted and bypassLan wins).
 * Called on real configs ahead of clash_mode and user rules, so LAN rules match in both
 * global and rule mode; LAN_DIRECT_CIDRS excludes IPv4 FakeIP (198.18.0.0/15) and
 * IPv6 FakeIP (fc00::/18).
 */
internal fun lanDirectRules(bypassLan: Boolean, bypassLanInCore: Boolean): List<Rule_DefaultOptions> {
    val lanOutbound = when {
        bypassLan -> TAG_DIRECT
        bypassLanInCore -> TAG_BYPASS
        else -> null
    } ?: return emptyList()
    return listOf(Rule_DefaultOptions().apply {
        ip_cidr = LAN_DIRECT_CIDRS
        outbound = lanOutbound
    })
}

/** F12 inner group-chain member tag dedup preserving first-seen order (empty falls back to TAG_DIRECT). */
internal fun distinctChainMemberTags(tags: List<String>): List<String> =
    tags.distinct().ifEmpty { listOf(TAG_DIRECT) }

fun buildConfig(
    proxy: ProxyEntity, forTest: Boolean = false, forExport: Boolean = false,
    rootInboundBackend: RootInboundBackend = RootInboundBackend.TUN,
    rootRouteSnapshot: io.nekohasekai.sagernet.route.RootRouteBuildSnapshot? = null,
): ConfigBuildResult {
    // @author 雾晚: persist preview.3's choice as an ordinary routing rule before reading rules.
    if (!forTest && !forExport && rootRouteSnapshot == null) InputMethodRouteMigration.migrate()

    val frozenProfiles = rootRouteSnapshot?.allProfiles()
    fun profilesByIds(ids: List<Long>): List<ProxyEntity> =
        frozenProfiles?.filter { it.id in ids } ?: SagerDatabase.proxyDao.getEntities(ids)
    fun profileById(id: Long): ProxyEntity? =
        if (frozenProfiles != null) frozenProfiles.firstOrNull { it.id == id } else SagerDatabase.proxyDao.getById(id)
    fun profilesByGroup(id: Long): List<ProxyEntity> =
        frozenProfiles?.filter { it.groupId == id }?.sortedBy { it.userOrder } ?: SagerDatabase.proxyDao.getByGroup(id)
    fun allProfiles(): List<ProxyEntity> = frozenProfiles ?: SagerDatabase.proxyDao.getAll()

    if (proxy.type == TYPE_CONFIG) {
        val bean = proxy.requireBean() as ConfigBean
        if (bean.type == 0) {
            val tagProxy = proxy.displayName()
            return ConfigBuildResult(
                bean.config,
                listOf(),
                proxy.id, //
                mapOf(tagProxy to listOf(proxy)), //
                mapOf(proxy.id to tagProxy), //
                -1L
            )
        }
    }

    val trafficMap = HashMap<String, List<ProxyEntity>>()
    val tagMap = HashMap<Long, String>()
    // B7a/O7 组隔离：带策略组上下文（前置 detour / 前置·落地开关）的成员链
    // 按 (balancerId, memberId) 缓存。旧代码用 tagMap 的 -member.id 槽位，
    // 两组共享成员时第二组会复用第一组的链 tag，前置/落地代理链直接串线。
    // 隔离链不再进入 tagMap.values，顶层 selector/urltest 的成员列表因此
    // 不再含策略组内部成员链（策略组本体的 tag 仍在其中）；见 design.md B7a 记录。
    val balancerScopedTagMap = HashMap<Pair<Long, Long>, String>()
    val balancerMemberMap = HashMap<Long, List<Long>>()
    val balancerTagMap = HashMap<Long, String>()
    var mainProxyWiring = MainProxyWiring(emptyList(), TAG_PROXY, "")
    val globalOutbounds = HashMap<Long, String>()
    val allGroups = rootRouteSnapshot?.allGroups() ?: SagerDatabase.groupDao.allGroups()
    // Export keeps editor drafts too, so exported group members match the runtime build (P1-3).
    val editorDrafts = if (forTest) emptyMap() else rootRouteSnapshot?.editorDrafts()
        ?: io.nekohasekai.sagernet.group.editor.GroupEditorStore.effectiveDrafts(allGroups, allProfiles())
    val group = allGroups.firstOrNull { it.id == proxy.groupId }
    val groupTag = group?.name?.trim()?.takeIf { it.isNotBlank() } ?: TAG_PROXY
    // N2: every group / draft runtime tag is taken before any node is named, so a subscription node
    // named like an existing group gets a suffix instead of failing the build with duplicate_tag.
    val readableTags = ReadableTags(ReadableTags.reservedFor(allGroups.map { it.name } + groupTag,
        editorDrafts.values.map { it.name }))

    fun ProxyEntity.resolveChainInternal(visited: MutableSet<Long> = mutableSetOf()): MutableList<ProxyEntity> {
        if (!visited.add(id)) return mutableListOf()
        val bean = requireBean()
        if (bean is ChainBean) {
            val beans = profilesByIds(bean.proxies)
            val beansMap = beans.associateBy { it.id }
            val beanList = ArrayList<ProxyEntity>()
            for (proxyId in bean.proxies) {
                if (proxyId in visited) continue
                val item = beansMap[proxyId] ?: continue
                beanList.addAll(item.resolveChainInternal(visited))
            }
            return beanList.asReversed()
        }
        return mutableListOf(this)
    }

    fun readableTag(name_: String): String = readableTags.allocate(name_)

    fun ProxyEntity.resolveChain(useGroupFront: Boolean = true, useGroupLanding: Boolean = true): MutableList<ProxyEntity> {
        val thisGroup = SagerDatabase.groupDao.getById(groupId)
        val frontProxy = if (useGroupFront) thisGroup?.frontProxy?.let { profileById(it) } else null
        val landingProxy = if (useGroupLanding) thisGroup?.landingProxy?.let { profileById(it) } else null
        val list = resolveChainInternal()
        val seen = list.mapTo(HashSet()) { it.id }
        if (frontProxy != null && frontProxy.id != id && seen.add(frontProxy.id)) {
            list.add(frontProxy)
        }
        if (landingProxy != null && landingProxy.id != id && seen.add(landingProxy.id)) {
            list.add(0, landingProxy)
        }
        return list
    }

    // PR-3 SmartRouting：smart 模式以 SmartRouteRules 生成规则替代用户规则（上游语义，
    // 顺序即智能引擎优先级，不再经 RouteRulePriority.order 重排）；Root 快照模式下同样
    // 在 app 侧生成（分类只读已装应用/本地离线库，不依赖守护进程快照端点）。
    val isSmartRouting = !forTest && DataStore.smartMode && !DataStore.globalMode
    val extraRules = when {
        forTest -> listOf()
        isSmartRouting -> io.nekohasekai.sagernet.route.SmartRouteRules.buildSmartRules(DataStore.smartRouteCountry)
        else -> RouteRulePriority.order(rootRouteSnapshot?.enabledRules() ?: SagerDatabase.rulesDao.enabledRules())
    }
    val extraProxies =
        if (forTest) mapOf() else profilesByIds(extraRules.mapNotNull { rule ->
            rule.outbound.takeIf { it > 0 && it != proxy.id }
        }.toHashSet().toList()).associateBy { it.id }
    // @author 雾晚: hot-switch: module configs always carry a top-level selector
    // (TAG_PROXY) over the group's nodes, so switching nodes only moves the
    // selector via the runtime Clash API instead of restarting the core.
    // forTest/forExport keep the previous behavior.
    val buildSelector = !forTest && !forExport
    val isGroupUrlTest = group?.let { DataStore.isGroupUrlTest(it.id) } == true
    val isGroupLoadBalance = group?.let { DataStore.isGroupLoadBalance(it.id) } == true
    val useAutoSelect = !forTest && !forExport && isGroupUrlTest
    val useLoadBalance = !forTest && !forExport && isGroupLoadBalance
    val userDNSRuleList = mutableListOf<DNSRule_DefaultOptions>()
    val domainListDNSDirectForce = mutableListOf<String>()
    val bypassDNSBeans = hashSetOf<AbstractBean>()
    val perGroupResolver = HashMap<Long, String>()
    val perGroupServerHosts = HashMap<Long, MutableSet<String>>()
    val hostResolvers = HashMap<String, MutableSet<String>>()
    val nonCustomFinalHosts = hashSetOf<String>()
    val groupCache = HashMap<Long, ProxyGroup?>()
    val isRootTun = !forTest
    // The managed root-module runtime uses the fork's eBPF inbound. Keep the old
    // TUN builder as an explicit safe fallback and for exported/test configs.
    val useEbpfRootInbound = !forTest && !forExport && rootInboundBackend == RootInboundBackend.EBPF
    val useTun = !forTest && !useEbpfRootInbound
    val bind = if (!forTest && DataStore.allowAccess) "0.0.0.0" else LOCALHOST
    val remoteDns = DataStore.remoteDns.split("\n")
        .mapNotNull { dns -> dns.trim().takeIf { it.isNotBlank() && !it.startsWith("#") } }
    val directDNS = DataStore.directDns.split("\n")
        .mapNotNull { dns -> dns.trim().takeIf { it.isNotBlank() && !it.startsWith("#") } }
    val dnsHosts by lazy { parseDnsHosts(DataStore.dnsHosts) }
    val enableDnsRouting = DataStore.enableDnsRouting
    val useFakeDns = DataStore.enableFakeDns && !forTest
    // sing-box 1.13 已移除 sniff_override_destination（sniff 规则动作不再覆盖目标地址），
    // trafficSniffing 退化为开关语义（>0 即启用）。
    val needSniff = DataStore.trafficSniffing > 0
    val externalIndexMap = ArrayList<IndexEntity>()
    // AWG UDP 转发映射入站 tag 集合：拦截 QUIC 时仅豁免内部 AWG 443 转发，不豁免普通应用。
    val awgMappingTags = linkedSetOf<String>()

    // PR-3 SmartRouting QUIC 拦截（wan 适配）：无 AWG 映射时直出 reject 规则；
    // 有 AWG 映射时复用 1830 处全局 QUIC 的 logical AND + inbound invert 豁免写法，
    // 避免误杀 AWG 隧道自身可能走的 UDP 443（上游 excludeAwgTransport 的等价语义）。
    fun smartQuicReject(matcher: Rule_DefaultOptions): SingBoxOptions.Rule {
        if (awgMappingTags.isEmpty()) return matcher
        val match = matcher.asMap().toMutableMap().apply { remove("action") }
        return SingBoxOptions.Rule().apply {
            type = "logical"
            _hack_config_map["mode"] = "and"
            _hack_config_map["rules"] = listOf(match, mapOf("inbound" to awgMappingTags.toList(), "invert" to true))
            _hack_config_map["action"] = "reject"
        }
    }
    // 测速配置必须与正式连接一致（对齐 husi）：沿用用户的 IPv6 模式。
    // 曾强制 ENABLE——测速拨号的协议族选择与真实路径不同，
    // v6 不通的网络里测速假 err（节点实际可用），反之假成功。
    val ipv6Mode = DataStore.ipv6Mode

    fun genDomainStrategy(noAsIs: Boolean): String {
        return when {
            !noAsIs -> ""
            ipv6Mode == IPv6Mode.DISABLE -> "ipv4_only"
            ipv6Mode == IPv6Mode.PREFER -> "prefer_ipv6"
            ipv6Mode == IPv6Mode.ONLY -> "ipv6_only"
            else -> "prefer_ipv4"
        }
    }

    // 旧 fork 的 "hosts" DNS 地址 = 系统解析器；官方内核无此 scheme，对应 "local"
    // （官方 legacy 升级会把裸 "hosts" 误判为 UDP 服务器域名，静默失败）。
    // 仅用于 dns-direct / 订阅 resolver 等"本就应本机直解"的场景，远程 DNS 禁止走此函数。
    // 旧式带端口明文 HTTP DNS（官方内核无明文 HTTP DNS 传输）：回退本槽位默认 DoH 并 Toast。
    fun normalizeDnsAddress(address: String): String {
        if (isLegacyPlainHttpDnsWithExplicitPort(address)) {
            showToastOnMain(
                "Warning: \"$address\" is a plain-HTTP DNS address, which this core does not support; it has been replaced with https://223.5.5.5/dns-query. Please change direct DNS to an https://, tls://, quic:// or udp:// address.",
                Toast.LENGTH_LONG
            )
            return "https://223.5.5.5/dns-query"
        }
        return if (address == "hosts") "local" else address
    }

    // 远程 DNS 必须由节点代访问（配合下方 detour=当前节点），绝不能归一化为本机直解的 local：
    // 官方内核下 local/hosts/fakeip 都是本机解析占位符（Android 上 local 走平台接口经物理网卡
    // 直连系统 DNS），用作远程即 DNS 泄露，与 fork 时代 hosts 语义不对齐。
    // 统一回退为公共 DoH 并 Toast 提示用户修改设置。
    fun normalizeRemoteDnsAddress(address: String): String {
        if (isLegacyPlainHttpDnsWithExplicitPort(address)) {
            showToastOnMain(
                "Warning: \"$address\" is a plain-HTTP DNS address, which this core does not support; it has been replaced with https://8.8.8.8/dns-query. Please change remote DNS to an https://, tls://, quic:// or udp:// address.",
                Toast.LENGTH_LONG
            )
            return "https://8.8.8.8/dns-query"
        }
        return when (address) {
            "hosts", "local", "localhost", "fakeip" -> {
                showToastOnMain(
                    "Warning: \"$address\" is not supported as remote DNS and has been replaced with https://8.8.8.8/dns-query. Please update your remote DNS setting.",
                    Toast.LENGTH_LONG
                )
                "https://8.8.8.8/dns-query"
            }

            else -> address
        }
    }

    fun extractDnsTargets(dnsList: List<String>, isRemote: Boolean): Pair<Set<String>, Set<String>> {
        val domains = mutableSetOf<String>()
        val ips = mutableSetOf<String>()

        if (isRemote) {
            domains.addAll(
                listOf(
                    "dns.google",
                    "cloudflare-dns.com",
                    "one.one.one.one",
                    "dns.quad9.net",
                    "dns.opendns.com"
                )
            )
            ips.addAll(
                listOf(
                    "8.8.8.8", "8.8.4.4",
                    "1.1.1.1", "1.0.0.1",
                    "9.9.9.9", "149.112.112.112",
                    "208.67.222.222", "208.67.220.220",
                    "2001:4860:4860::8888", "2001:4860:4860::8844",
                    "2606:4700:4700::1111", "2606:4700:4700::1001",
                    "2620:fe::fe", "2620:fe::9",
                    "2620:119:35::35", "2620:119:53::53"
                )
            )
        } else {
            domains.addAll(
                listOf(
                    "dns.alidns.com",
                    "doh.pub",
                    "dot.pub",
                    "doh.360.cn",
                    "dot.360.cn"
                )
            )
            ips.addAll(
                listOf(
                    "223.5.5.5", "223.6.6.6",
                    "119.29.29.29", "1.12.12.12", "120.53.53.53",
                    "114.114.114.114", "114.114.115.115",
                    "180.76.76.76",
                    "1.2.4.8", "210.2.4.8",
                    "2400:3200::1", "2400:3200:baba::1"
                )
            )
        }

        dnsList.forEach { raw ->
            val trimmed = raw.trim()
            if (trimmed.isBlank() || trimmed.startsWith("#")) return@forEach
            if (trimmed == "local" || trimmed == "hosts" || trimmed == "fakeip") return@forEach

            val host: String? = if (trimmed.contains("://")) {
                val uri = runCatching { java.net.URI(trimmed) }.getOrNull()
                uri?.host ?: trimmed.substringAfter("://").substringBefore("/").substringBefore(":")
            } else {
                val rawNoPath = trimmed.substringBefore("/")
                if (rawNoPath.startsWith("[") && rawNoPath.contains("]")) {
                    rawNoPath.substringAfter("[").substringBefore("]")
                } else if (rawNoPath.contains(":") && rawNoPath.indexOf(":") == rawNoPath.lastIndexOf(":")) {
                    rawNoPath.substringBefore(":")
                } else {
                    rawNoPath
                }
            }

            val cleanHost = host?.trim()?.unwrapIPV6Host()?.lowercase()
            if (!cleanHost.isNullOrBlank()) {
                if (cleanHost.isIpAddress()) {
                    ips.add(cleanHost)
                } else {
                    domains.add(cleanHost)
                }
            }
        }

        val formattedCidrs = ips.mapNotNull { ip ->
            val clean = ip.trim().unwrapIPV6Host()
            if (ipv6Mode == IPv6Mode.DISABLE && clean.isIpAddressV6()) return@mapNotNull null
            if (ipv6Mode == IPv6Mode.ONLY && !clean.isIpAddressV6()) return@mapNotNull null
            if (clean.contains("/")) clean
            else if (clean.isIpAddressV6()) "$clean/128"
            else "$clean/32"
        }.toSet()

        return Pair(domains, formattedCidrs)
    }

    fun buildDnsServer(
        address: String,
        tag: String,
        detour: String? = null,
        domainResolver: String? = null,
        domainStrategy: String? = null
    ): DNSServerOptions {
        val legacyUpgraded = upgradeLegacyPlainHttpDns(address.trim())
        // 防守：sing-box 1.15 没有明文 HTTP DNS 传输；遗留 http:// 只能进入 https 解析分支，绝不能落入 type = udp。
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

    return MyOptions().apply {
        // forTest 不配 experimental：Go 侧 NewTestSingBoxInstance 不注册
        // PlatformLogWriter，官方内核据此不再强制创建 CacheFile/ClashServer
        // （官方 box.go 的 needCacheFile/needClashAPI 分支），测速完全不产生
        // cache.db——曾因此引发主进程并发共享 bbolt 文件损坏闪退，现从根上移除。
        if (!forTest) {
            experimental = ExperimentalOptions().apply {
                cache_file = CacheFile().apply {
                    enabled = true
                    path = "../cache/cache.db"
                    // if (DataStore.enableClashAPI) {
                    store_fakeip = true
                    // }
                }

                // @author 雾晚: hot-switch: module configs (!forTest && !forExport) always
                // expose the Clash API on loopback so wanboxctl can move the top-level
                // selector at runtime (node select) without restarting the core.
                // The secret is stable (DataStore.clashApiSecret) so snapshot bytes stay
                // identical when nothing changed.
                if (!forExport || DataStore.enableClashAPI || DataStore.allowAccess) {
                    clash_api = ClashAPIOptions().apply {
                external_controller = "127.0.0.1:${ClashControllerPort.current()}"
                        secret = DataStore.clashApiSecret
                        // @author 雾晚 (size-budget): 不再下发 external_ui。yacd 网页面板已从
                        // APK 移除（省 0.73MiB assets），Clash API 本身保留——首页仪表盘的
                        // 速率/总流量/连接数全靠 wanboxctl → Clash API 采集，砍掉它仪表盘就空了。
                        if (!forExport) default_mode = clashModeStringOf(DataStore.dashboardMode)
                    }
                }
            }
        }

        log = LogOptions().apply {
            level = when (DataStore.logLevel) {
                0 -> "panic"
                1 -> "warn"
                2 -> "info"
                3 -> "debug"
                4 -> "trace"
                else -> "info"
            }
        }

        dns = DNSOptions().apply {
            servers = mutableListOf()
            rules = mutableListOf()
            independent_cache = true
        }

        fun autoDnsDomainStrategy(s: String, isProxied: Boolean = false): String? {
            if (ipv6Mode == IPv6Mode.DISABLE) {
                return "ipv4_only"
            }
            if (ipv6Mode == IPv6Mode.ONLY) {
                return "ipv6_only"
            }
            if (s.isNotEmpty()) {
                return s
            }
            return when (ipv6Mode) {
                IPv6Mode.DISABLE -> "ipv4_only"
                IPv6Mode.ENABLE -> "prefer_ipv4"
                IPv6Mode.PREFER -> if (isProxied) "prefer_ipv4" else "prefer_ipv6"
                IPv6Mode.ONLY -> "ipv6_only"
                else -> null
            }
        }

        inbounds = mutableListOf()

        if (!forTest) {
            // B6（N5）：分应用名单按 <userId>:<package> 解析（Root 侧按用户查
            // package service 后合并；同一包名在不同用户下是不同条目）。
            // 名单只筛选本机应用（进 local 路径的 include/exclude UID），
            // 永不进入 shared 路径：仅 eBPF 共享路径时不查询应用 UID，
            // 不把本机应用名单当成热点客户端过滤器。
            val selectedUids = if (DataStore.proxyApps) {
                PerUserApps.resolveUids(PerUserApps.currentRefs())
                    .filter { it != SagerNet.application.applicationInfo.uid }
            } else emptyList()
            val uidFilter = rootEbpfUidFilter(
                proxyApps = DataStore.proxyApps,
                bypass = DataStore.bypass,
                selectedUids = selectedUids,
                appUid = SagerNet.application.applicationInfo.uid,
                rootUidPolicy = DataStore.rootUidPolicy,
            )
            if (useEbpfRootInbound) {
                // B6（N4）：共享接管只走 eBPF 共享路径；默认关闭。
                val sharedCfg = SharedInterception.parse(DataStore.sharedInterceptionConfig)
                    .getOrDefault(SharedInterception.defaults())
                inbounds.add(buildRootEbpfInbound(
                    includeUids = uidFilter.includeUids,
                    excludeUids = uidFilter.excludeUids,
                    ipv6 = ipv6Mode != IPv6Mode.DISABLE,
                    bypassPrivateAddress = DataStore.bypassLan,
                    excludeUidRange = uidFilter.excludeUidRange,
                    shared = RootEbpfSharedConfig(
                        enabled = DataStore.sharedInterceptionEnabled && sharedCfg.interfaces.isNotEmpty(),
                        interfaces = sharedCfg.interfaces,
                        dataPlane = sharedCfg.dataPlane,
                        dnsMode = sharedCfg.dnsMode,
                        defaultInterface = DataStore.sharedInterceptionDefaultInterface,
                        udpTimeout = SharedInterception.formatDuration(sharedCfg.udpTimeoutSeconds),
                        includeSourceCidr = sharedCfg.includeSourceCidr,
                        excludeSourceCidr = sharedCfg.excludeSourceCidr,
                        includeMacAddress = sharedCfg.includeMacAddress,
                        excludeMacAddress = sharedCfg.excludeMacAddress,
                    ),
                ))
            }
            if (useTun) inbounds.add(Inbound_TunOptions().apply {
                type = "tun"
                tag = "tun-in"
                interface_name = "tun0"
                /* @author 雾晚 (B 路线): 省略 stack 字段启用 sing-box 1.15 新 Go 栈；
                   旧 system 字段已弃用并计划 1.17 移除，不再写入生成配置。 */
                mtu = DataStore.mtu
                auto_route = true
                auto_redirect = if (isRootTun) true else null
                strict_route = DataStore.strictRoute
                // @author 雾晚: Root TUN has no VpnService.Builder app filter. Apply
                // the same selected-app UIDs here so system traffic is not captured
                // unexpectedly when the user selected an allowlist in VPN settings.
                // B6（N5）：与 eBPF 路径共用同一份按用户解析的 UID 名单与空白名单护栏；
                // TUN 下共享接管明确不支持（不建 local/shared 映射）。
                if (isRootTun && DataStore.proxyApps) {
                                        /* preview.17: Root 进程 (UID 0) 独立策略 */ val rootUidExtra = when (DataStore.rootUidPolicy) { 1 -> listOf(0) else -> emptyList() }; if (DataStore.bypass) { val excludeList = selectedUids.toMutableList(); if (DataStore.rootUidPolicy == 2) { excludeList.add(0) }; exclude_uid = excludeList.takeIf { it.isNotEmpty() } } else if (uidFilter.excludeUidRange != null) { /* 空白名单护栏：只设 exclude_uid_range，不生成空 include_uid。 */ exclude_uid_range = uidFilter.excludeUidRange } else { val includeList = (selectedUids + SagerNet.application.applicationInfo.uid + rootUidExtra).distinct(); include_uid = includeList.takeIf { it.isNotEmpty() } }; /* Global Root TUN also needs to honor an explicit UID 0 bypass. */ if (isRootTun && !DataStore.proxyApps && DataStore.rootUidPolicy == 2) { exclude_uid = listOf(0) }
                }
                // sing-box 1.13 移除了入站 sniff/domain_strategy 字段，
                // 改由路由规则动作实现（见下方 route.rules 构建处）；
                // inet4_address/inet6_address 与 endpoint_independent_nat 已于 1.12 移除（构造函数硬报错），
                // address 为合并后的新字段。
                address = when (ipv6Mode) {
                    IPv6Mode.DISABLE -> listOf(TunAddresses.PRIVATE_VLAN4_CLIENT + "/30")
                    IPv6Mode.ONLY -> listOf(TunAddresses.PRIVATE_VLAN6_CLIENT + "/126")
                    else -> listOf(
                        TunAddresses.PRIVATE_VLAN4_CLIENT + "/30",
                        TunAddresses.PRIVATE_VLAN6_CLIENT + "/126"
                    )
                }
            })
            if (!DataStore.mixedInboundDisabled) inbounds.add(Inbound_MixedOptions().apply {
                type = "mixed"
                tag = TAG_MIXED
                listen = bind
                listen_port = DataStore.mixedPort
                if (DataStore.mixedInboundNeedsAuth) {
                    users = listOf(User().also { u ->
                        u.username = DataStore.mixedUsername
                        u.password = DataStore.mixedPassword
                    })
                }
            })
            // Dedicated loopback-only inbound for subscription fetches. Its route
            // rules (below, ahead of user/direct rules and the direct dashboard
            // mode) pin this traffic to the selected proxy outbound, so the
            // proxy-only subscription policy cannot leak the real IP through a
            // direct rule on the shared mixed inbound. It stays available even
            // when the mixed inbound is disabled.
            //
            // A1: loopback is not a security boundary — any app with network
            // permission can connect to 127.0.0.1 — so every core generation
            // gets a fresh random port plus cryptographically random
            // credentials, and the route rules admit the manager's own UID
            // only. Exported configurations never contain this inbound.
            val subFetchEndpoint = if (forExport) null else SubscriptionFetchEndpointStore.rotate(
                excludedPorts = setOf(DataStore.mixedPort)
            )
            if (subFetchEndpoint != null) inbounds.add(Inbound_MixedOptions().apply {
                type = "mixed"
                tag = TAG_SUB_FETCH
                listen = LOCALHOST
                listen_port = subFetchEndpoint.port
                users = listOf(User().also { u ->
                    u.username = subFetchEndpoint.username
                    u.password = subFetchEndpoint.password
                })
            })
        }

        endpoints = mutableListOf()
        outbounds = mutableListOf()

        // init routing object
        route = RouteOptions().apply {
            auto_detect_interface = true
            override_android_vpn = false
            find_process = true
            rules = mutableListOf()
            rule_set = mutableListOf()

            // 默认域名解析器强制走直连物理 DNS，彻底消除出站节点服务器域名在内核启动与规则集拉取时的循环死锁
            default_domain_resolver = "dns-direct"

            // 双网络加速与并发拨号策略
            // hybrid: 在所有可用接口并发传输；fallback: 并发快速容灾拨号（Happy Eyeballs）
            if (DataStore.dualNetworkAcceleration) {
                default_network_strategy = "hybrid"
            } else if (DataStore.concurrentDial) {
                default_network_strategy = "fallback"
            }
        }

        // returns outbound tag
        @Suppress("UNCHECKED_CAST")
        fun buildChain(
            chainId: Long,
            entity: ProxyEntity,
            useGroupFront: Boolean = true,
            useGroupLanding: Boolean = true,
            externalDetour: String? = null,
            // B7a/O7 组隔离键：非空时本次构建的链归属该策略组——出口跳点不进
            // globalOutbounds 共享（否则第二组的 detour 会被静默丢弃而串线），
            // 中间跳点 tag 加后缀防重复。键形如 "b<balancerEntityId>"。
            isolationKey: String? = null,
        ): String {
            if (isolationKey == null && externalDetour == null) {
                tagMap[entity.id]?.let { return it }
            }
            if (entity.type == ProxyEntity.TYPE_BALANCER) {
                val balancerBean = entity.balancerBean ?: (entity.requireBean() as? BalancerBean) ?: BalancerBean()
                val balancerFrontEntity = if (balancerBean.frontProxy > 0L && balancerBean.frontProxy != entity.id) {
                    profileById(balancerBean.frontProxy)
                } else null
                val balancerLandingEntity = if (balancerBean.landingProxy > 0L && balancerBean.landingProxy != entity.id) {
                    profileById(balancerBean.landingProxy)
                } else null

                val balancerFrontTag = balancerFrontEntity?.let { front ->
                    tagMap[front.id] ?: buildChain(front.id, front).also { tagMap[front.id] = it }
                }

                // B7a/O7 混搭来源：成员展开走 BalancerMemberResolver（分组+散装
                // 去重、正则只过滤分组来源、上限截断）。正则失效时解析层按未设置
                // 处理（设置页会拦截保存），此处不因脏正则丢成员。
                val targetGids = when {
                    balancerBean.targetGroupIds.isNotEmpty() -> balancerBean.targetGroupIds
                    balancerBean.targetGroupId > 0L -> listOf(balancerBean.targetGroupId)
                    else -> emptyList()
                }
                val candidateEntities = (
                    targetGids.flatMap { gid ->
                        editorDrafts[gid]?.members?.mapNotNull(::profileById) ?: profilesByGroup(gid)
                    } + profilesByIds(balancerBean.proxies ?: emptyList())
                    ).associateBy { it.id }
                val resolution = resolveBalancerMembers(balancerBean) { gid ->
                    (editorDrafts[gid]?.members?.mapNotNull(::profileById) ?: profilesByGroup(gid))
                        .map { BalancerMemberRef(it.id, it.displayName()) }
                }
                val memberEntities = resolution.memberIds.mapNotNull { candidateEntities[it] }.filter {
                    it.id != entity.id &&
                    it.id != (balancerFrontEntity?.id ?: 0L) &&
                    it.id != (balancerLandingEntity?.id ?: 0L) &&
                    it.type != ProxyEntity.TYPE_BALANCER &&
                    !DataStore.isGroupDisabled(it.groupId) &&
                    // B7c/O7：优先级模式下，优先级页排除名单里的分组来源成员
                    // 不再出现（散装成员移除时直接从 proxies 删除，不进排除名单；
                    // 切回其他策略时排除失效、成员恢复——排除是优先级模式的构造）。
                    !(balancerBean.strategy == BalancerBean.STRATEGY_PRIORITY_ORDER &&
                        (balancerBean.priorityExcluded ?: emptyList()).contains(it.id))
                }

                // B7c/O7：优先级模式下成员顺序 = 显式优先级顺序（在表里的按表序，
                // 未在表里的按解析顺序追加）；不做冷启动延迟排序——层内择优在
                // 核心侧按延迟 + 容差执行，顺序只作同延迟时的优先依据。
                // B1/O3: leastPing 组冷启动预排序（见 sortBalancerMembersForColdStart）；
                // 上游 8.13 只对 blank/leastPing 排序，wanBox 的 strategy 空值已在
                // BalancerBean 内归一化为 leastPing，此处沿用同一守卫。
                val sortedMemberEntities = if (balancerBean.strategy == BalancerBean.STRATEGY_PRIORITY_ORDER) {
                    val byId = memberEntities.associateBy { it.id }
                    applyPriorityOrder(
                        memberEntities.map { it.id },
                        balancerBean.priorityOrder ?: emptyList(),
                    ).mapNotNull { byId[it] }
                } else if (balancerBean.strategy.isNullOrBlank() ||
                    balancerBean.strategy == BalancerBean.STRATEGY_LEAST_PING ||
                    balancerBean.strategy == "least_ping") {
                    sortBalancerMembersForColdStart(memberEntities)
                } else {
                    memberEntities
                }

                // B7a/O7：混搭类型的前置/落地开关与分组类型一致（不再只认 TYPE_GROUP）。
                val useFront = if (balancerBean.balancerType != BalancerBean.TYPE_LIST) balancerBean.useFrontProxy else true
                val useLanding = if (balancerBean.balancerType != BalancerBean.TYPE_LIST) balancerBean.useLandingProxy else true

                val memberEffectiveDetour = balancerFrontTag ?: externalDetour

                // B7a/O7 组隔离：成员链带策略组上下文（前置 detour 或前置/落地开关
                // 关断）时按 (balancerId, memberId) 隔离缓存并隔离构建；无上下文
                // 时沿用 tagMap[member.id] 共享链（与顶层 selector 的行为一致）。
                val isolationKey = "b${entity.id}"
                // B7b/O7：保留成员 id→链 tag 对照，供严格手动锁定取锁定成员的 tag。
                val memberTagPairs = sortedMemberEntities.mapNotNull { member ->
                    val scoped = memberEffectiveDetour != null ||
                        (balancerBean.balancerType != BalancerBean.TYPE_LIST && (!useFront || !useLanding))
                    val tag = if (scoped) {
                        balancerScopedTagMap[entity.id to member.id] ?: buildChain(
                            member.id,
                            member,
                            useGroupFront = if (memberEffectiveDetour != null) false else useFront,
                            useGroupLanding = useLanding,
                            externalDetour = memberEffectiveDetour,
                            isolationKey = isolationKey,
                        ).also { balancerScopedTagMap[entity.id to member.id] = it }
                    } else {
                        tagMap[member.id] ?: buildChain(
                            member.id,
                            member,
                            useGroupFront = useFront,
                            useGroupLanding = useLanding,
                            externalDetour = null,
                        ).also { tagMap[member.id] = it }
                    }
                    member.id to tag
                }
                val memberTags = distinctChainMemberTags(memberTagPairs.map { it.second })

                val balancerTag = readableTag(entity.displayName())

                // B7b/O7 严格手动锁定：锁定时该策略组生成 selector（default = 锁定成员），
                // 核心不再自动切换；锁定成员不在成员列表里时回落自动生成（锁仍保留，
                // 横幅红字提示锁定节点不可用）。导出/测试配置不带运行时锁定
                // （与 useAutoSelect 同一守卫）。
                // selector 默认不中断现有连接（sing-box 默认 interrupt_exist_connections
                // = false，与既有 buildSelectorOutbound 一致，不另设 true；断开只在
                // 用户显式开启对应开关时发生，本批不提供该开关）。
                val lockedTag = if (!forTest && !forExport) {
                    lockedMemberTag(
                        memberTagPairs,
                        BalancerLockState.decode(DataStore.balancerManualLock),
                        entity.id,
                    )
                } else null

                val balancerOutbound: SingBoxOption = if (lockedTag != null) {
                    buildSelectorOutbound(defaultTag = lockedTag, memberTags = memberTags, customTag = balancerTag)
                } else if (balancerBean.isAutoSelectMode() && memberTagPairs.isNotEmpty()) {
                    // PR-3 autoselect 显式模式（selectionMode 非空）：生成 autoselect 出站。
                    // 空 selectionMode 不进此分支，旧 strategy 路径逐字不变；空组不进此分支，
                    // 沿用下方既有 direct 回落（memberTags = [direct]）。成员与标签按
                    // sortedMemberEntities / memberTagPairs 索引对齐。
                    buildAutoSelectOutbound(
                        balancer = balancerBean,
                        memberEntities = sortedMemberEntities,
                        memberTags = memberTagPairs.map { it.second },
                        customTag = balancerTag,
                        cacheKey = "group_${entity.id}",
                    )
                } else if (balancerBean.strategy == BalancerBean.STRATEGY_PRIORITY_ORDER) {
                    // B7c/O7「按优先级顺序」：按层级生成嵌套 urltest——每个非空层级
                    // 一个内层 urltest（层内按延迟 + 容差择优，成员顺序即优先级
                    // 顺序），外层 urltest 以层级组为成员（Go 侧按层级 tag 解析
                    // 层级：高层全灭回退下一层，恢复后按双重门槛受控回切）。
                    // 层级组 tag 带 [T<n>] / [FB] 后缀（见 tierGroupTag），
                    // 不进 tagMap.values，不会泄漏进顶层 selector。
                    // 探测间隔与内外层共用同一 iv（>=10 秒钳制，不为层级检查
                    // 新增更密的探测）；回切不断现有连接（interruptExist=false）。
                    val iv = balancerBean.interval.toLong().coerceAtLeast(10L)
                    val toleranceMs = balancerBean.calculateToleranceMs().coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
                    val udpProbeServer = effectiveUdpProbeServer(forTest, forExport, DataStore.udpProbeServer)
                    val tierRules = decodeBalancerTierRules(balancerBean.tierRules)
                    val tiers = assignBalancerTiers(
                        sortedMemberEntities.map { BalancerMemberRef(it.id, it.displayName()) },
                        tierRules,
                    )
                    val tierGroups = LinkedHashMap<Int, MutableList<String>>()
                    memberTagPairs.forEachIndexed { index, (_, tag) ->
                        val tier = tiers.getOrElse(index) { tierRules.size }
                        tierGroups.getOrPut(tier) { ArrayList() }.add(tag)
                    }
                    if (tierGroups.size <= 1) {
                        // 只有一层有成员（无规则或全部落入同一层）：与 leastPing
                        // 同形的单个 urltest，不嵌套。
                        buildUrlTestOutbound(
                            memberTags = memberTags,
                            testUrl = balancerBean.testUrl,
                            intervalSec = iv,
                            toleranceMs = toleranceMs,
                            idleTimeoutStr = "${iv}s",
                            interruptExist = false,
                            customTag = balancerTag,
                            udpProbeServer = udpProbeServer
                        )
                    } else {
                        val tierTags = ArrayList<String>()
                        for ((tier, tags) in tierGroups) {
                            val tierTag = readableTag(
                                tierGroupTag(balancerTag, tier, tier >= tierRules.size)
                            )
                            tierTags.add(tierTag)
                            outbounds.add(
                                buildUrlTestOutbound(
                                    memberTags = tags,
                                    testUrl = balancerBean.testUrl,
                                    intervalSec = iv,
                                    toleranceMs = toleranceMs,
                                    idleTimeoutStr = "${iv}s",
                                    interruptExist = false,
                                    customTag = tierTag,
                                    udpProbeServer = udpProbeServer
                                )
                            )
                        }
                        buildUrlTestOutbound(
                            memberTags = tierTags,
                            testUrl = balancerBean.testUrl,
                            intervalSec = iv,
                            toleranceMs = toleranceMs,
                            idleTimeoutStr = "${iv}s",
                            interruptExist = false,
                            customTag = balancerTag,
                            udpProbeServer = udpProbeServer
                        )
                    }
                } else if (balancerBean.strategy == "leastPing") {
                    val iv = balancerBean.interval.toLong().coerceAtLeast(10L)
                    val toleranceMs = balancerBean.calculateToleranceMs().coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
                    buildUrlTestOutbound(
                        memberTags = memberTags,
                        testUrl = balancerBean.testUrl,
                        intervalSec = iv,
                        toleranceMs = toleranceMs,
                        idleTimeoutStr = "${iv}s",
                        interruptExist = false,
                        customTag = balancerTag
                    )
                } else {
                    val iv = balancerBean.interval.toLong().coerceAtLeast(10L)
                    val toleranceMs = balancerBean.calculateToleranceMs().coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
                    val strat = when (balancerBean.strategy) {
                        "failover" -> "failover"
                        "stable" -> "stable"
                        "consistent_hash", "consistentHash" -> "consistent_hash"
                        "leastLoad" -> "leastLoad"
                        "round_robin", "roundRobin" -> "round_robin"
                        "random" -> "random"
                        else -> balancerBean.strategy?.takeIf { it.isNotBlank() } ?: "round_robin"
                    }
                    buildLoadBalanceOutbound(
                        memberTags = memberTags,
                        strategy = strat,
                        testUrl = balancerBean.testUrl,
                        intervalSec = iv,
                        toleranceMs = toleranceMs,
                        idleTimeoutStr = "${iv}s",
                        interruptExist = false,
                        customTag = balancerTag
                    )
                }

                outbounds.add(balancerOutbound)
                trafficMap[balancerTag] = listOf(entity)
                balancerMemberMap[entity.id] = memberEntities.map { it.id }
                balancerTagMap[entity.id] = balancerTag

                val finalBalancerTag = if (balancerLandingEntity != null) {
                    val landingTag = buildChain(
                        chainId = -balancerLandingEntity.id,
                        entity = balancerLandingEntity,
                        useGroupFront = false,
                        useGroupLanding = false,
                        externalDetour = balancerTag,
                        // B7a/O7：落地链的 detour 就是本组 tag，两组共享同一落地节点时
                        // 各建各的链，不得复用对方的出口跳点。
                        isolationKey = isolationKey,
                    )
                    landingTag
                } else {
                    balancerTag
                }

                return finalBalancerTag
            }

            val profileList = entity.resolveChain(useGroupFront, useGroupLanding)
            if (forExport && profileList.any { it.wgBean?.isAwg == true }) {
                throw IllegalArgumentException(
                    runCatching { SagerNet.application.getString(R.string.amneziawg_config_export) }
                        .getOrElse { "A standalone sing-box configuration cannot include AmneziaWG. Export the node link instead." }
                )
            }
            // profileList 的顺序即应用流量经过各 outbound 的顺序：前一跳通过
            // detour 交给后一跳拨号，最后一项直接连接物理网络。
            Logs.d(
                "Outbound chain id=$chainId forTest=$forTest appToEgress=" +
                    profileList.joinToString(" -> ") { hop ->
                        val hopBean = hop.requireBean()
                        val host = serverHostOf(hopBean) ?: "<unknown>"
                        val endpoint = hopBean.displayAddress().takeIf { it.isNotBlank() }
                            ?: "$host:${hopBean.serverPort}"
                        "${hop.id}:${hop.displayType()}@$endpoint"
                    }
            )
            val chainTrafficSet = HashSet<ProxyEntity>().apply {
                plusAssign(profileList)
                add(entity)
            }

            var currentOutbound: SingBoxOption
            lateinit var pastOutbound: SingBoxOption
            lateinit var pastInboundTag: String
            var pastEntity: ProxyEntity? = null
            val externalChainMap = LinkedHashMap<Int, ProxyEntity>()
            val amneziaWG = mutableMapOf<Int, ConfigBuildResult.AmneziaWGAdapter>()
            externalIndexMap.add(IndexEntity(externalChainMap, amneziaWG))
            var terminalUsesMapping = false
            val chainOutbounds = ArrayList<SingBoxOption>()

            // chainTagOut: v2ray outbound tag for this chain
            var chainTagOut = ""
            // B7a/O7：隔离构建时中间跳点 tag 加组后缀，否则两组共享同一多跳成员
            // 会发出重复 tag（sing-box 拒收）；单跳成员不受影响（入口 tag 走 readableTag）。
            val chainTag = (if (chainId < 0) "c-m${-chainId}" else "c-$chainId") +
                (isolationKey?.let { "-$it" } ?: "")
            var muxApplied = false

            val defaultServerDomainStrategy = if (ipv6Mode == IPv6Mode.DISABLE) "ipv4_only" else if (ipv6Mode == IPv6Mode.ONLY) "ipv6_only" else SingBoxOptionsUtil.domainStrategy("server")

            profileList.forEachIndexed { index, proxyEntity ->
                val bean = proxyEntity.requireBean()

                // tagOut: v2ray outbound tag for a profile
                // profile2 (in) (global)   tag g-(id)
                // profile1                 tag (chainTag)-(id)
                // profile0 (out)           tag (chainTag)-(id) / single: "proxy"
                var tagOut = "$chainTag-${proxyEntity.id}"

                // needGlobal: can only contain one?
                var needGlobal = false

                // first profile set as global
                if (index == profileList.lastIndex) {
                    needGlobal = true
                    // B7a/O7：隔离构建的出口跳点不得复用全局 "g-<id>" tag——它要挂
                    // 本组的 detour（前置代理链），复用会让第二组静默走第一组的前置。
                    tagOut = if (isolationKey != null) {
                        "g-${proxyEntity.id}-$isolationKey"
                    } else {
                        "g-" + proxyEntity.id
                    }
                    bypassDNSBeans += proxyEntity.requireBean()

                    if (!forTest) {
                        val ownerGid = entity.groupId
                        val ownerGroup = groupCache.getOrPut(ownerGid) {
                            SagerDatabase.groupDao.getById(ownerGid)
                        }
                        val resolver = ownerGroup
                            ?.takeIf { it.type == GroupType.SUBSCRIPTION }
                            ?.subscription?.serverDnsResolver
                            ?.let { sanitizeDnsEntry(it) }
                            ?.takeIf { it.isNotBlank() }

                        if (resolver != null) {
                            profileList.forEach { hop ->
                                val host = serverHostOf(hop.requireBean())
                                if (host != null && !host.isIpAddress()) {
                                    if (hop.groupId == ownerGid) {
                                        perGroupResolver[ownerGid] = resolver
                                        perGroupServerHosts.getOrPut(ownerGid) { mutableSetOf() }
                                            .add(host)
                                        hostResolvers.getOrPut(host) { mutableSetOf() }.add(resolver)
                                    } else {
                                        nonCustomFinalHosts.add(host)
                                    }
                                }
                            }
                        } else {
                            profileList.forEach { hop ->
                                val host = serverHostOf(hop.requireBean())
                                if (host != null && !host.isIpAddress()) {
                                    nonCustomFinalHosts.add(host)
                                }
                            }
                        }
                    }
                }

                if (index == 0) {
                    tagOut = readableTag(bean.displayName())
                }

                // Resolve a globally shared hop before writing the edge that references it.
                // A hop built by an earlier rule may use a readable or endpoint tag instead of
                // this chain's proposed g-<id> tag; the global map is the source of truth.
                // B7a/O7：隔离构建不查全局共享表——共享出口跳点会把本组的 detour
                // 丢掉（复用分支直接跳过出站生成，detour 无处可挂）；needGlobal
                // 本身保持 true，TLS fragment 等其他逻辑不受影响。
                val resolvedTag = resolveChainHopTag(
                    proxyEntity.id,
                    tagOut,
                    needGlobal && isolationKey == null,
                    globalOutbounds,
                )
                tagOut = resolvedTag.tag

                // chain rules
                if (index > 0) {
                    // chain route/proxy rules
                    if (pastEntity!!.needExternal()) {
                        route.rules.add(Rule_DefaultOptions().apply {
                            inbound = listOf(pastInboundTag)
                            outbound = tagOut
                        })
                    } else {
                        pastOutbound.detourTo(tagOut)
                    }
                } else {
                    // index == 0 means last profile in chain / not chain
                    chainTagOut = tagOut
                }

                // The edge now points at the previously generated final tag, so the duplicate
                // object can be skipped without leaving a dangling detour.
                if (resolvedTag.reused) return@forEachIndexed

                val awgBean = (bean as? WireGuardBean)?.takeIf { it.isAwg }
                var localAdapterPort: Int? = null
                if (proxyEntity.needExternal()) { // externel outbound
                    val localPort = mkPort()
                    localAdapterPort = localPort
                    externalChainMap[localPort] = proxyEntity
                    currentOutbound = Outbound_SocksOptions().apply {
                        type = "socks"
                        server = LOCALHOST
                        server_port = localPort
                    }
                } else {
                    // internal outbound

                    currentOutbound = when (bean) {
                        is ConfigBean -> CustomSingBoxOption(bean.config) as SingBoxOption

                        is ShadowTLSBean -> // before StandardV2RayBean
                            buildSingBoxOutboundShadowTLSBean(bean)

                        is StandardV2RayBean -> // http/trojan/vmess/vless
                            buildSingBoxOutboundStandardV2RayBean(bean)

                        is HysteriaBean ->
                            buildSingBoxOutboundHysteriaBean(bean)

                        is TuicBean ->
                            buildSingBoxOutboundTuicBean(bean)

                        is JuicityBean ->
                            buildSingBoxOutboundJuicityBean(bean)

                        is SOCKSBean ->
                            buildSingBoxOutboundSocksBean(bean)

                        is ShadowsocksBean ->
                            buildSingBoxOutboundShadowsocksBean(bean)

                        is ShadowsocksRBean ->
                            buildSingBoxOutboundShadowsocksRBean(bean)

                        is WireGuardBean -> {
                            val endpointMtu = bean.mtu?.takeIf { it > 0 }
                            val peerAddressFamily = when {
                                bean.serverAddress?.contains(':') == true -> "ipv6"
                                bean.serverAddress?.isNotBlank() == true -> "ipv4-or-domain"
                                else -> "missing"
                            }
                            Logs.i(
                                "WireGuardEndpointTrace profileId=${proxyEntity.id} forTest=$forTest " +
                                    "endpointMtu=${endpointMtu ?: "default(1408)"} " +
                                    "tunMtu=${DataStore.mtu} peerAddressFamily=$peerAddressFamily " +
                                    "peerPort=${bean.serverPort}"
                            )
                            buildSingBoxEndpointWireGuardBean(bean)
                        }

                        is SSHBean ->
                            buildSingBoxOutboundSSHBean(bean)

                        is AnyTLSBean ->
                            buildSingBoxOutboundAnyTLSBean(bean)

                        is SnellBean ->
                            buildSingBoxOutboundSnellBean(bean)

                        else -> throw IllegalStateException("can't reach")
                    }

                    // internal mux
                    if (!muxApplied) {
                        val muxObj = proxyEntity.singMux()
                        if (muxObj != null && muxObj.enabled) {
                            muxApplied = true
                            currentOutbound._hack_config_map["multiplex"] = muxObj.asMap()
                        }
                    }

                    if (needGlobal && DataStore.enableTLSFragment) {
                        val outboundMap = currentOutbound.asMap()
                        val tlsOptions = outboundMap["tls"] as? Map<*, *>
                        if (tlsOptions?.get("enabled") == true) {
                            val delay = fragmentIntervalDelay(DataStore.fragmentInterval)
                            currentOutbound._hack_config_map["tls"] = applyTLSFragmentOptions(tlsOptions, delay)
                        }
                    }
                }

                // internal & external
                currentOutbound.apply {
                    // udp over tcp
                    try {
                        val sUoT = bean.javaClass.getField("sUoT").get(bean)
                        if (sUoT is Boolean && sUoT) {
                            _hack_config_map["udp_over_tcp"] = true
                        }
                    } catch (_: Exception) {
                    }

                    // domain_strategy
                    pastEntity?.requireBean()?.apply {
                        // don't loopback
                        if (defaultServerDomainStrategy != "" && !serverAddress.isIpAddress()) {
                            domainListDNSDirectForce.add("full:$serverAddress")
                        }
                    }
                    // 测速配置必须与正式连接一致（对齐 husi）：沿用统一的服务器
                    // 域名解析策略。曾强制空——测速解析出的 IP/协议族与真实路径不同。
                    _hack_config_map["domain_strategy"] = defaultServerDomainStrategy

                    _hack_config_map["tag"] = tagOut

                    _hack_custom_config = bean.customOutboundJson
                }

                // External proxy need a dokodemo-door inbound to forward the traffic
                // For external proxy software, their traffic must goes to v2ray-core to use protected fd.
                bean.finalAddress = bean.serverAddress
                bean.finalPort = bean.serverPort
                terminalUsesMapping = false
                if (bean.canMapping() && proxyEntity.needExternal()) {
                    // With ss protect, don't use mapping
                    var needExternal = true
                    if (index == profileList.lastIndex) {
                        val pluginId = when (bean) {
                            is HysteriaBean -> if (bean.protocolVersion == 1) "hysteria-plugin" else "hysteria2-plugin"
                            else -> ""
                        }
                        if (Plugins.isUsingMatsuriExe(pluginId)) {
                            needExternal = false
                        } else if (Plugins.getPluginExternal(pluginId) != null) {
                            throw Exception("You are using an unsupported $pluginId, please download the correct plugin.")
                        }
                    }
                    if (needExternal) {
                        val mappingPort = mkPort()
                        bean.finalAddress = LOCALHOST
                        bean.finalPort = mappingPort
                        if (awgBean != null && localAdapterPort != null) {
                            val password = java.util.UUID.randomUUID().toString()
                            amneziaWG[localAdapterPort] = ConfigBuildResult.AmneziaWGAdapter(
                                awgBean.buildAmneziaWGConfig(mappingPort), password,
                                proxyEntity.id == proxy.id,
                            )
                            (currentOutbound as Outbound_SocksOptions).apply {
                                username = "ownbox"
                                this.password = password
                                udp_over_tcp = UDPOverTCPOptions().apply {
                                    enabled = true
                                    version = 2
                                }
                            }
                            terminalUsesMapping = true
                        }

                        inbounds.add(Inbound_DirectOptions().apply {
                            type = "direct"
                            listen = LOCALHOST
                            listen_port = mappingPort
                            tag = "$chainTag-mapping-${proxyEntity.id}"

                            override_address = bean.serverAddress
                            override_port = bean.serverPort

                            pastInboundTag = tag
                            if (awgBean != null) awgMappingTags.add(tag)

                            // no chain rule and not outbound, so need to set to direct
                            if (index == profileList.lastIndex) {
                                route.rules.add(Rule_DefaultOptions().apply {
                                    inbound = listOf(tag)
                                    outbound = if (awgBean != null) externalDetour ?: TAG_DIRECT else TAG_DIRECT
                                })
                            }
                        })
                    }
                }

                outbounds.add(currentOutbound)
                chainOutbounds.add(currentOutbound)
                pastOutbound = currentOutbound
                pastEntity = proxyEntity
            }

            if (!externalDetour.isNullOrBlank() && chainOutbounds.isNotEmpty() && !terminalUsesMapping) {
                chainOutbounds.last().detourTo(externalDetour)
            }

            trafficMap[chainTagOut] = chainTrafficSet.toList()
            return chainTagOut
        }

        // build outbounds
        val mainActiveStrategyTag = balancerTagMap[proxy.id] ?: ""
        mainProxyWiring = if (buildSelector || useAutoSelect || useLoadBalance) {
            val list = if (group != null && group.id != 0L) {
                profilesByGroup(group.id)
            } else {
                val all = allProfiles()
                if (all.size > 1) all else listOf(proxy)
            }.filter { entity ->
                !DataStore.isGroupDisabled(entity.groupId)
            }.ifEmpty { listOf(proxy) }

            list.forEach {
                if (it.id !in tagMap) tagMap[it.id] = buildChain(it.id, it)
            }
            val wiring = planMainProxyWiring(
                mainChainTag = tagMap[proxy.id],
                selectorMembers = list.mapNotNull { tagMap[it.id] }.distinct(),
                activeStrategyTag = mainActiveStrategyTag,
                buildSelector = buildSelector,
                useAutoSelect = useAutoSelect,
                useLoadBalance = useLoadBalance,
            )
            mainProxyWiring = wiring
            if (useAutoSelect && mainProxyWiring.selectorMembers.isNotEmpty()) {
                val testUrl = group?.let { DataStore.resolvedGroupUrlTestUrl(it.id) }
                val intervalVal = group?.let { DataStore.groupUrlTestInterval(it.id) }
                val toleranceVal = group?.let { DataStore.groupUrlTestTolerance(it.id) }
                val idleTimeoutVal = group?.let { DataStore.groupUrlTestIdleTimeout(it.id) }
                val interruptVal = group?.let { DataStore.groupUrlTestInterrupt(it.id) }
                outbounds.add(
                    0, buildUrlTestOutbound(
                        mainProxyWiring.selectorMembers,
                        testUrl = testUrl,
                        intervalSec = intervalVal,
                        toleranceMs = toleranceVal,
                        idleTimeoutStr = idleTimeoutVal,
                        interruptExist = interruptVal,
                        customTag = TAG_PROXY
                    )
                )
            } else if (useLoadBalance && mainProxyWiring.selectorMembers.isNotEmpty()) {
                outbounds.add(
                    0,
                    buildLoadBalanceOutbound(
                        mainProxyWiring.selectorMembers,
                        testUrl = group?.let { DataStore.resolvedGroupUrlTestUrl(it.id) },
                        customTag = TAG_PROXY
                    )
                )
                balancerMemberMap[proxy.id] = list.mapNotNull { it.id.takeIf { id -> id != proxy.id } }
            } else {
                outbounds.add(0, buildSelectorOutbound(tagMap[proxy.id], mainProxyWiring.selectorMembers, customTag = TAG_PROXY))
            }
            trafficMap[TAG_PROXY] = listOf(proxy)
            mainProxyWiring
        } else {
            val mainTag = buildChain(0, proxy)
            tagMap[proxy.id] = mainTag
            planMainProxyWiring(
                mainChainTag = tagMap[proxy.id],
                selectorMembers = emptyList(),
                activeStrategyTag = mainActiveStrategyTag,
                buildSelector = buildSelector,
                useAutoSelect = useAutoSelect,
                useLoadBalance = useLoadBalance,
            )
        }
        // build outbounds from route item
        extraProxies.forEach { (key, p) ->
            tagMap[key] = buildChain(key, p)
        }

        // Build by stable IDs before patching group outbounds. Existing chain tag generation stays authoritative.
        editorDrafts.values.forEach { draft ->
            draft.members.forEach { memberId ->
                if (memberId !in tagMap) {
                    val member = profileById(memberId) ?: throw IllegalArgumentException("missing_entity")
                    tagMap[memberId] = buildChain(memberId, member)
                }
            }
        }

        // N6：规则目标策略组。主组用已存在的 TAG_PROXY；被引用的非主组在此建一个
        // selector 出站（tag 为 trim 后组名，与既有组 tag 契约一致），使规则的 outbound
        // 能解析；建不出来的组（不存在、组名空白、成员为空、tag 已被他组占用）不记入
        // 映射，引用它的规则随后按缺失出站处理（提示后丢弃，不静默回退主代理）。
        // 位置在用户规则循环之前：这些出站必须先于末尾的出站 tag 同步检查存在。
        val policyGroupTargetTags = mutableMapOf<Long, String>()
        for (gid in io.nekohasekai.sagernet.route.RouteGroupTarget.referencedGroupIds(extraRules)) {
            val target = allGroups.firstOrNull { it.id == gid } ?: continue
            if (gid == proxy.groupId) {
                policyGroupTargetTags[gid] = TAG_PROXY
                continue
            }
            val tag = io.nekohasekai.sagernet.route.RouteGroupTarget.runtimeTag(target.name, false) ?: continue
            val takenTags = outbounds.mapNotNull { it.asMap()["tag"]?.toString() }.toSet()
            if (tag in takenTags || tag in policyGroupTargetTags.values) continue
            val members = (editorDrafts[gid]?.members?.mapNotNull(::profileById) ?: profilesByGroup(gid))
                .filter { !DataStore.isGroupDisabled(it.groupId) }
            val memberTags = members.mapNotNull { member ->
                tagMap[member.id] ?: buildChain(member.id, member).also { tagMap[member.id] = it }
            }.distinct()
            if (memberTags.isEmpty()) continue
            outbounds.add(buildSelectorOutbound(memberTags.firstOrNull(), memberTags, customTag = tag))
            trafficMap[tag] = members
            policyGroupTargetTags[gid] = tag
        }

        val mainProxyTag = mainProxyWiring.finalTag

        if (!forTest) {
            // 关键安全隔离：本地回环、多播与链路本地地址强制直连，
            // 彻底防止 TUN 内部回环（TX/RX 对称空耗 50kB/s、CPU 狂飙 340% 的根本原因）
            route.rules.add(Rule_DefaultOptions().apply {
                ip_cidr = listOf(
                    "127.0.0.0/8",
                    "::1/128",
                    "224.0.0.0/4",
                    "169.254.0.0/16",
                    "fe80::/10"
                )
                outbound = TAG_DIRECT
            })

            // 绕过内部网络（无论全局还是规则模式，只要开启绕过局域网均生效）。
            // 两开关同开时只发一条，保留原先 bypassLan 的 TAG_DIRECT 生效结果。
            route.rules.addAll(lanDirectRules(DataStore.bypassLan, DataStore.bypassLanInCore))
        }

        // PR-3 SmartRouting：smart 时全局 QUIC 拦截让位于逐规则拦截（仅代理边界拦 udp443，
        // 直连国内应用的 QUIC 不误伤；逐规则与循环后兜底见用户规则循环）。
        if (!forTest && !forExport && DataStore.blockQuic && !isSmartRouting) {
            val quicRule = Rule_DefaultOptions().apply {
                network = listOf("udp")
                port = listOf(443)
                action = "reject"
            }
            if (awgMappingTags.isEmpty()) {
                route.rules.add(quicRule)
            } else {
                // AWG transport can itself use UDP 443. Exempt only our loopback
                // mappings from automatic QUIC blocking, leaving their normal
                // chain routing intact; ordinary app QUIC stays blocked.
                val match = quicRule.asMap().toMutableMap().apply { remove("action") }
                route.rules.add(SingBoxOptions.Rule().apply {
                    type = "logical"
                    _hack_config_map["mode"] = "and"
                    _hack_config_map["rules"] = listOf(match, mapOf("inbound" to awgMappingTags.toList(), "invert" to true))
                    _hack_config_map["action"] = "reject"
                })
            }
        }

        // @author 雾晚: 仅 export 保留历史全局截断分支；runtime (!forExport) 走动态 clash_mode 规则
        if (!forTest && forExport && DataStore.globalMode) {
            // 全局模式下的规则处理
            route.rules.add(Rule_DefaultOptions().apply {
                inbound = listOf("tun-in")
                outbound = mainProxyTag
            })

            // 禁用混合入站时不生成入站系的规则
            if (!DataStore.mixedInboundDisabled) route.rules.add(Rule_DefaultOptions().apply {
                inbound = listOf(TAG_MIXED)
                outbound = mainProxyTag
            })

            route.final_ = mainProxyTag
        } else {
            // @author 雾晚: explicit user matches precede rule-set-only fallbacks.
            // Keep userOrder within each tier; custom JSON and scoped rule sets stay explicit.
            // Core DNS/loop protections stay ahead, App-owned fallbacks are appended below.
            // @author 雾晚：仪表盘运行模式（规则/全局/直连），通过 clash_mode 条件规则实现。
            // 置于 Core DNS/安全规则之后、普通用户路由之前，确保模式切换不覆盖必要规则。
            // 运行时通过 Clash API PATCH /configs 切换模式，无需重启核心。
            if (!forTest && !forExport) {
                // 全局模式：clash_mode=global 时全部走代理
                route.rules.add(Rule_DefaultOptions().apply {
                    clash_mode = "global"
                    outbound = TAG_PROXY
                })
                // 直连模式：clash_mode=direct 时全部直连
                route.rules.add(Rule_DefaultOptions().apply {
                    clash_mode = "direct"
                    outbound = "direct"
                })
                // 规则模式（默认）：不添加额外规则，按现有规则路由
            }
            // 应用用户规则
            val rulesetFailures = ArrayList<RuleSetEntryFailure>()
            var resolvedForGeoIp = false
            for (rule in extraRules) {
                // @author 雾晚: resolve only after explicit/domain rules had a chance to
                // match. Official alpha.10 has no fork-specific match_only option.
                // Normal DNS routing chooses the resolver; never force public/direct DNS.
                if (!resolvedForGeoIp && RouteRulePriority.needsIpResolution(rule)) {
                    // @author 雾晚: narrow the resolve scope: only direct/bypass/block-bound
                    // IP rules need the locally resolved address for the routing decision.
                    // Proxy-bound IP rules keep the domain intact so the proxy-side DNS
                    // resolves it; resolving via direct DNS first risks acting on poisoned
                    // answers in filtered environments.
                    if (rule.outbound == -1L || rule.outbound == -2L) {
                        route.rules.add(Rule_DefaultOptions().apply {
                            action = "resolve"
                            _hack_config_map["timeout"] = "3s"
                        })
                        resolvedForGeoIp = true
                    }
                }
                if (rule.packages.isNotEmpty()) {
                    PackageCache.awaitLoadSync()
                }
                val uidList = rule.packages.flatMap { pkg ->
                    if (!useTun) {
                        // @author 雾晚: config building runs on IO coroutines, so show it on main.
                        showToastOnMain(
                            SagerNet.application.getString(R.string.route_need_vpn, rule.displayName()),
                            Toast.LENGTH_SHORT
                        )
                    }
                    // @author 雾晚: match the package on all users (cloned/dual apps).
                    PackageCache.uidsForPackage(pkg).filter { uid -> uid >= 1000 }
                }.toHashSet()
                val ruleSets = mutableListOf<RuleSet>()

                val domainList = if (rule.domains.isNotBlank()) rule.domains.listByLineOrComma() else null
                val ipList = if (rule.ip.isNotBlank()) rule.ip.listByLineOrComma() else null

                // 存储ruleset标签和类型信息: Pair(tag, isIPRuleset)
                val rulesetTags = mutableListOf<Pair<String, Boolean>>()
                if (rule.ruleset.isNotBlank()) {
                    // PR-3: RuleSetCatalog.resolveEntry 三元组（catalog 名/直连 URL/local: 本地文件，
                    // 兼容旧 rsip:/rssite: 前缀）；preferredTag 保 catalog tag 稳定。
                    // preview.1 复审 P2-3：经 resolveRuleSetEntries 逐条收口，无法识别的
                    // 条目跳过并本地化提示，不再抛英文异常拖垮整份配置。
                    val (resolvedEntries, failedEntries) = resolveRuleSetEntries(
                        ruleId = rule.id,
                        ruleName = rule.displayName(),
                        raw = rule.ruleset,
                    ) { entry -> io.nekohasekai.sagernet.route.RuleSetCatalog.resolveEntry(entry) }
                    for (resolved in resolvedEntries) {
                        val tag = generateRemoteRuleSet(resolved.url, ruleSets, DataStore.rulesUpdateInterval, resolved.preferredTag, downloadDetour = mainProxyTag)
                        rulesetTags.add(Pair(tag, resolved.isIPRuleset))
                    }
                    if (failedEntries.isNotEmpty()) {
                        rulesetFailures += failedEntries
                        for (failure in failedEntries) {
                            Logs.w(
                                "RuleSet entry skipped rule=${rule.id} " +
                                    "entry=${redactRuleSetEntryForLog(failure.entry)}"
                            )
                        }
                    }
                }

                val hasDomainCriteria = !domainList.isNullOrEmpty()
                val hasIpCriteria = !ipList.isNullOrEmpty() || rulesetTags.any { it.second }
                val hasDomainRuleset = rulesetTags.any { !it.second }
                val isAppOnlyDns =
                    (uidList.isNotEmpty() || rule.packages.isNotEmpty()) &&
                        !hasDomainCriteria &&
                        !hasIpCriteria &&
                        !hasDomainRuleset &&
                        rule.port.isBlank() &&
                        rule.sourcePort.isBlank() &&
                        rule.network.isBlank() &&
                        rule.source.isBlank() &&
                        rule.protocol.isBlank()
                // @author 雾晚: auxiliary route actions do not select a DNS outbound.
                val routingAction = RouteRuleEditor.action(rule.config, rule.outbound)
                // DNS queries cannot represent destination-IP/port or inverted mixed predicates.
                // Such extended rules use the existing DNS policy instead of a broader derived rule.
                val extendedMatch = RouteRuleEditor.json(rule.config)
                val scopedMatch = setOf("domain", "domain_suffix", "domain_keyword", "domain_regex", "inbound",
                    "ip_version", "ip_is_private", "source_ip_is_private", "invert", "port", "port_range",
                    "source_ip_cidr", "source_port", "source_port_range")
                val usesDnsOutbound = routingAction in setOf("route", "reject") && scopedMatch.none { extendedMatch.has(it) }
                val shouldAddDnsRule = usesDnsOutbound && (hasDomainCriteria || isAppOnlyDns)

                // PR-3: DNS 侧与路由侧一致分拆——域名条件只带域名，应用限定（uid/package）
                // 单独成规则，不再与 domain AND（否则同域跨应用查询走错 DNS）。
                fun makeDomainDnsRuleObj(): DNSRule_DefaultOptions? {
                    if (domainList.isNullOrEmpty()) return null
                    return DNSRule_DefaultOptions().apply { domainList?.let { makeSingBoxRule(it) } }
                }

                fun makeAppDnsRuleObjs(): List<DNSRule_DefaultOptions> = buildList {
                    if (uidList.isNotEmpty()) add(DNSRule_DefaultOptions().apply { user_id = uidList.toList() })
                    if (rule.packages.isNotEmpty()) add(DNSRule_DefaultOptions().apply { package_name = rule.packages.toList() })
                }

                val domainDnsApplicable = usesDnsOutbound && hasDomainCriteria
                val appDnsApplicable = usesDnsOutbound && isAppOnlyDns

                when (if (routingAction == "reject") -2L else rule.outbound) {
                    -1L -> {
                        if (domainDnsApplicable) {
                            makeDomainDnsRuleObj()?.let { userDNSRuleList += it.apply { server = "dns-direct" } }
                        }
                        if (appDnsApplicable) {
                            makeAppDnsRuleObjs().forEach { userDNSRuleList += it.apply { server = "dns-direct" } }
                        }
                        for ((tag, isIP) in rulesetTags.filter { usesDnsOutbound }) {
                            if (!isIP) {
                                userDNSRuleList += DNSRule_DefaultOptions().apply {
                                    rule_set = mutableListOf(tag)
                                    server = "dns-direct"
                                }
                            }
                        }
                    }

                    -2L -> {
                        if (domainDnsApplicable) {
                            makeDomainDnsRuleObj()?.let { userDNSRuleList += it.apply { action = "reject" } }
                        }
                        if (appDnsApplicable) {
                            makeAppDnsRuleObjs().forEach { userDNSRuleList += it.apply { action = "reject" } }
                        }
                        for ((tag, isIP) in rulesetTags.filter { usesDnsOutbound }) {
                            if (!isIP) {
                                userDNSRuleList += DNSRule_DefaultOptions().apply {
                                    rule_set = mutableListOf(tag)
                                    action = "reject"
                                }
                            }
                        }
                    }

                    else -> {
                        if (domainDnsApplicable) {
                            makeDomainDnsRuleObj()?.let {
                                if (useFakeDns) {
                                    userDNSRuleList += it.apply {
                                        server = "dns-fake"
                                        inbound = listOf("tun-in")
                                        query_type = listOf("A", "AAAA")
                                    }
                                } else {
                                    userDNSRuleList += it.apply { server = "dns-remote" }
                                }
                            }
                        }
                        if (appDnsApplicable) {
                            makeAppDnsRuleObjs().forEach {
                                if (useFakeDns) {
                                    userDNSRuleList += it.apply {
                                        server = "dns-fake"
                                        inbound = listOf("tun-in")
                                        query_type = listOf("A", "AAAA")
                                    }
                                } else {
                                    userDNSRuleList += it.apply { server = "dns-remote" }
                                }
                            }
                        }
                        for ((tag, isIP) in rulesetTags.filter { usesDnsOutbound }) {
                            if (!isIP) {
                                if (useFakeDns) {
                                    userDNSRuleList += DNSRule_DefaultOptions().apply {
                                        rule_set = mutableListOf(tag)
                                        server = "dns-fake"
                                        inbound = listOf("tun-in")
                                        query_type = listOf("A", "AAAA")
                                    }
                                } else {
                                    userDNSRuleList += DNSRule_DefaultOptions().apply {
                                        rule_set = mutableListOf(tag)
                                        server = "dns-remote"
                                    }
                                }
                            }
                        }
                    }
                }

                // N6：组目标优先于节点出站；映射缺失（组不存在/建不出 selector）
                // 时取空串，随后走既有缺失出站分支（提示后丢弃该规则，不静默回退主代理）。
                // 组目标规则仍在同一用户规则循环内生成：位于 clash_mode 全局/直连规则、
                // 顶部 DNS 接管与链式快捷规则之后，内置站点分流（fallback 层）之前。
                val targetOutbound = when {
                    rule.policyGroupId != null -> policyGroupTargetTags[rule.policyGroupId] ?: ""
                    else -> when (val outId = rule.outbound) {
                        0L -> mainProxyTag
                        -1L -> TAG_BYPASS
                        -2L -> TAG_BLOCK
                        else -> if (outId == proxy.id) mainProxyTag else tagMap[outId] ?: ""
                    }
                }

                if (rule.packages.isNotEmpty()) {
                    // @author 雾晚: identifiers/counts only; never log package names or endpoints.
                    Logs.d("ApplicationRouteConfig mode=${if (isRootTun) "root" else "vpn"} " +
                        "ruleId=${rule.id} packages=${rule.packages.size} uids=${uidList.size} " +
                        "outboundId=${rule.outbound} identity=package-or-uid")
                }

                // PR-3 OR 分拆：uid/package 不再注入每条子规则（会与 domain/ip 形成 AND 死锁），
                // 改在下方生成独立 app 子规则；此处只留 port/sourcePort/network/source/protocol 与 outbound/action。
                fun applyCommonFilters(ruleObj: Rule_DefaultOptions) {
                    if (rule.port.isNotBlank()) {
                        ruleObj.port = mutableListOf<Int>()
                        ruleObj.port_range = mutableListOf<String>()
                        rule.port.listByLineOrComma().forEach {
                            if (it.contains(":")) {
                                ruleObj.port_range.add(it)
                            } else {
                                it.toIntOrNull()?.let { p -> ruleObj.port.add(p) }
                            }
                        }
                    }
                    if (rule.sourcePort.isNotBlank()) {
                        ruleObj.source_port = mutableListOf<Int>()
                        ruleObj.source_port_range = mutableListOf<String>()
                        rule.sourcePort.listByLineOrComma().forEach {
                            if (it.contains(":")) {
                                ruleObj.source_port_range.add(it)
                            } else {
                                it.toIntOrNull()?.let { p -> ruleObj.source_port.add(p) }
                            }
                        }
                    }
                    if (rule.network.isNotBlank()) {
                        // @author 雾晚: the multiline editor stores one network per line.
                        ruleObj.network = rule.network.listByLineOrComma()
                    }
                    if (rule.source.isNotBlank()) {
                        ruleObj.source_ip_cidr = rule.source.listByLineOrComma()
                    }
                    if (rule.protocol.isNotBlank()) {
                        ruleObj.protocol = rule.protocol.listByLineOrComma()
                    }
                    if (targetOutbound == TAG_BLOCK) {
                        ruleObj.outbound = null
                        ruleObj.action = "reject"
                    } else {
                        ruleObj.outbound = targetOutbound
                    }
                    // @author 雾晚: non-routing actions must not inherit an outbound.
                    RouteRuleEditor.applyAction(ruleObj, rule.config)
                }

                // PR-3 OR 六分拆（上游语义）：inline domain / domain rule-set / inline IP /
                // IP rule-set / uid / package 各自独立子规则，sing-box 规则列表即 OR；
                // 公共过滤（port 等）仍由 applyCommonFilters 叠加在每条子规则上（AND 公共项）。
                val generatedSubRules = mutableListOf<Rule_DefaultOptions>()
                val hasInlineDomain = !domainList.isNullOrEmpty()
                val hasInlineIp = !ipList.isNullOrEmpty()
                val domainRulesetTags = rulesetTags.filter { !it.second }.map { it.first }
                val ipRulesetTags = rulesetTags.filter { it.second }.map { it.first }
                val hasApp = uidList.isNotEmpty() || rule.packages.isNotEmpty()

                if (hasInlineDomain) {
                    val domainSubRule = Rule_DefaultOptions().apply {
                        domainList?.let { makeSingBoxRule(it, false) }
                        if (rule_set != null) generateRuleSet(rule_set, ruleSets)
                        applyCommonFilters(this)
                    }
                    if (!domainSubRule.checkEmpty()) generatedSubRules.add(domainSubRule)
                }

                if (domainRulesetTags.isNotEmpty()) {
                    val domainRulesetSubRule = Rule_DefaultOptions().apply {
                        rule_set = domainRulesetTags.toMutableList()
                        generateRuleSet(rule_set, ruleSets)
                        applyCommonFilters(this)
                    }
                    if (!domainRulesetSubRule.checkEmpty()) generatedSubRules.add(domainRulesetSubRule)
                }

                if (hasInlineIp) {
                    val ipSubRule = Rule_DefaultOptions().apply {
                        ipList?.let { makeSingBoxRule(it, true) }
                        if (rule_set != null) generateRuleSet(rule_set, ruleSets)
                        applyCommonFilters(this)
                    }
                    if (!ipSubRule.checkEmpty()) generatedSubRules.add(ipSubRule)
                }

                if (ipRulesetTags.isNotEmpty()) {
                    val ipRulesetSubRule = Rule_DefaultOptions().apply {
                        rule_set = ipRulesetTags.toMutableList()
                        generateRuleSet(rule_set, ruleSets)
                        applyCommonFilters(this)
                    }
                    if (!ipRulesetSubRule.checkEmpty()) generatedSubRules.add(ipRulesetSubRule)
                }

                if (hasApp) {
                    if (uidList.isNotEmpty()) {
                        val appSubRule = Rule_DefaultOptions().apply {
                            user_id = uidList.toList()
                            applyCommonFilters(this)
                        }
                        if (!appSubRule.checkEmpty()) generatedSubRules.add(appSubRule)
                    }
                    if (rule.packages.isNotEmpty()) {
                        val pkgSubRule = Rule_DefaultOptions().apply {
                            package_name = rule.packages.toList()
                            applyCommonFilters(this)
                        }
                        if (!pkgSubRule.checkEmpty()) generatedSubRules.add(pkgSubRule)
                    }
                }

                if (!hasInlineDomain && domainRulesetTags.isEmpty() && !hasInlineIp &&
                    ipRulesetTags.isEmpty() && !hasApp) {
                    val fallbackRule = Rule_DefaultOptions().apply {
                        applyCommonFilters(this)
                    }
                    if (!fallbackRule.checkEmpty()) generatedSubRules.add(fallbackRule)
                }

                // @author 雾晚: NOT(domain OR IP) must not become NOT(domain) OR NOT(IP).
                val invertedGroup = RouteRuleEditor.invertedGroup(generatedSubRules)
                if (invertedGroup != null) {
                    route.rules.add(invertedGroup)
                    route.rule_set.addAll(ruleSets)
                    continue
                }
                for (subRule in generatedSubRules) {
                    if (subRule.action !in setOf("reject", "sniff", "resolve", "hijack-dns", "route-options") && subRule.outbound.isNullOrBlank()) {
                        // @author 雾晚: connect and the locked discard rebuild build on IO; a toast
                        // created off the main looper throws and used to fail the whole rebuild.
                        showToastOnMain(
                            "Warning: " + rule.displayName() + ": A non-existent outbound was specified.",
                            Toast.LENGTH_LONG
                        )
                    } else {
                        if (isSmartRouting && DataStore.blockQuic && subRule.action == null &&
                            subRule.outbound == mainProxyTag) {
                            val hasSelectors = subRule.package_name?.isNotEmpty() == true ||
                                subRule.user_id?.isNotEmpty() == true ||
                                subRule.rule_set?.isNotEmpty() == true ||
                                subRule.domain?.isNotEmpty() == true ||
                                subRule.domain_suffix?.isNotEmpty() == true ||
                                subRule.domain_keyword?.isNotEmpty() == true ||
                                subRule.domain_regex?.isNotEmpty() == true
                            if (hasSelectors) {
                                route.rules.add(smartQuicReject(Rule_DefaultOptions().apply {
                                    package_name = subRule.package_name
                                    user_id = subRule.user_id
                                    rule_set = subRule.rule_set
                                    domain = subRule.domain
                                    domain_suffix = subRule.domain_suffix
                                    domain_keyword = subRule.domain_keyword
                                    domain_regex = subRule.domain_regex
                                    network = listOf("udp")
                                    port = listOf(443)
                                    action = "reject"
                                }))
                            }
                        }
                        route.rules.add(subRule)
                        route.rule_set.addAll(ruleSets)
                        Logs.d("[ConfigBuilder] Route rule '${rule.displayName()}' condition added -> ${subRule.outbound ?: subRule.action}")
                    }
                }
            }
            if (rulesetFailures.isNotEmpty()) {
                val digest = digestRuleSetFailures(rulesetFailures)
                val detail = buildString {
                    append(digest.text)
                    if (digest.omittedCount > 0) {
                        if (isNotEmpty()) append(' ')
                        append(
                            SagerNet.application.getString(
                                R.string.route_ruleset_entries_more,
                                digest.omittedCount,
                            )
                        )
                    }
                }.take(220)
                val message = if (rulesetFailures.size == 1) {
                    val failure = rulesetFailures.single()
                    SagerNet.application.getString(
                        R.string.route_ruleset_entry_unrecognized,
                        failure.ruleName.take(32),
                        redactRuleSetEntryForLog(failure.entry, maxLength = 60),
                    )
                } else {
                    SagerNet.application.getString(
                        R.string.route_ruleset_entries_unrecognized,
                        rulesetFailures.size,
                        detail,
                    )
                }
                showToastOnMain(message, Toast.LENGTH_LONG)
            }
            // PR-3 SmartRouting 兜底（用户规则之后、final 之前）：本国核心域名后缀静态直连
            // （DNS 与路由双路）；geoip:<country> 直连规则的按需解析复用循环内既有
            // needsIpResolution 插入（Smart-Domestic-IP 出站 -1 命中该路径）。
            if (isSmartRouting) {
                val domesticSuffixes = io.nekohasekai.sagernet.route.SmartRouteRules.domesticCoreDomainSuffixes(DataStore.smartRouteCountry)
                if (domesticSuffixes.isNotEmpty()) {
                    route.rules.add(Rule_DefaultOptions().apply {
                        domain_suffix = domesticSuffixes
                        outbound = TAG_DIRECT
                    })
                    userDNSRuleList += DNSRule_DefaultOptions().apply {
                        domain_suffix = domesticSuffixes
                        server = "dns-direct"
                    }
                }
                if (DataStore.blockQuic && !forTest) {
                    route.rules.add(smartQuicReject(Rule_DefaultOptions().apply {
                        network = listOf("udp")
                        port = listOf(443)
                        action = "reject"
                    }))
                }
            }
        }

        // 对 rule_set tag 去重
        if (route.rule_set != null) {
            route.rule_set = route.rule_set.distinctBy { it.tag }
        }

        for (freedom in arrayOf(TAG_DIRECT, TAG_BYPASS)) {
            outbounds.add(Outbound().apply {
                tag = freedom
                type = "direct"
                // Ensure both direct and bypass outbounds bind to Android default physical network interface
                _hack_config_map["network_strategy"] = "default"
                if (ipv6Mode == IPv6Mode.DISABLE) {
                    _hack_config_map["domain_strategy"] = "ipv4_only"
                } else if (ipv6Mode == IPv6Mode.ONLY) {
                    _hack_config_map["domain_strategy"] = "ipv6_only"
                } else {
                    val directFamily = SingBoxOptionsUtil.domainStrategy("dns-direct")
                    if (directFamily == "ipv4_only" || directFamily == "ipv6_only") {
                        _hack_config_map["domain_strategy"] = directFamily
                    } else if (ipv6Mode == IPv6Mode.PREFER) {
                        _hack_config_map["domain_strategy"] = "prefer_ipv6"
                    }
                }
            })
        }

        fun isExclusiveCustomHost(host: String): Boolean {
            return hostResolvers[host]?.size == 1 && !nonCustomFinalHosts.contains(host)
        }

        // Bypass Lookup for the first profile
        bypassDNSBeans.forEach {
            var serverAddr = it.serverAddress

            if (it is ConfigBean) {
                var config = mutableMapOf<String, Any>()
                config = gson.fromJson(it.config, config.javaClass)
                config["server"]?.apply {
                    serverAddr = toString()
                }
            }

            if (!serverAddr.isIpAddress()) {
                if (!isExclusiveCustomHost(serverAddr)) {
                    domainListDNSDirectForce.add("full:${serverAddr}")
                }
            }
        }

        remoteDns.forEach {
            var address = it
            if (address.contains("://")) {
                address = address.substringAfter("://")
            }
            "https://$address".toHttpUrlOrNull()?.apply {
                if (!host.isIpAddress()) {
                    domainListDNSDirectForce.add("full:$host")
                }
            }
        }

        dns.servers.add(DNSServerOptions().apply {
            type = "local"
            tag = "dns-local"
            detour = TAG_DIRECT
        })

        val directAddress = directDNS.firstOrNull()?.takeIf { it.isNotBlank() } ?: "https://223.5.5.5/dns-query"
        val normalizedDirect = normalizeDnsAddress(directAddress)
        dns.servers.add(
            buildDnsServer(
                address = normalizedDirect,
                tag = "dns-direct",
                detour = TAG_DIRECT,
                domainResolver = "dns-local",
                domainStrategy = autoDnsDomainStrategy(SingBoxOptionsUtil.domainStrategy("dns-direct"))
            )
        )

        val remoteAddress = remoteDns.firstOrNull()?.takeIf { it.isNotBlank() } ?: "https://dns.google/dns-query"
        val normalizedRemote = normalizeRemoteDnsAddress(remoteAddress)
        dns.servers.add(
            buildDnsServer(
                address = normalizedRemote,
                tag = "dns-remote",
                detour = mainProxyTag,
                domainResolver = "dns-direct",
                domainStrategy = autoDnsDomainStrategy(SingBoxOptionsUtil.domainStrategy("dns-remote"), isProxied = true)
            )
        )
        if (dnsHosts.isNotEmpty()) {
            dns.servers.add(DNSServerOptions().apply {
                type = "hosts"
                tag = TAG_DNS_HOSTS
                _hack_config_map["predefined"] = dnsHosts
            })
        }

        dns.final_ = "dns-remote"
        if (ipv6Mode == IPv6Mode.DISABLE) {
            dns.strategy = "ipv4_only"
        } else if (ipv6Mode == IPv6Mode.ONLY) {
            dns.strategy = "ipv6_only"
        } else if (ipv6Mode == IPv6Mode.PREFER) {
            dns.strategy = "prefer_ipv6"
        }

        // dns object user rules
        if (enableDnsRouting) {
            userDNSRuleList.forEach {
                if (it.server == "dns-block") {
                    it.server = null
                    it.action = "reject"
                }
                if (!it.checkEmpty()) dns.rules.add(AppRouteIdentity.dns(it))
            }
        }

        if (forTest) {
            val testRules = mutableListOf<DNSRule_DefaultOptions>()
            if (ipv6Mode == IPv6Mode.DISABLE) {
                testRules.add(DNSRule_DefaultOptions().apply {
                    query_type = listOf("AAAA")
                    action = "reject"
                })
            } else if (ipv6Mode == IPv6Mode.ONLY) {
                testRules.add(DNSRule_DefaultOptions().apply {
                    query_type = listOf("A")
                    action = "reject"
                })
            }
            // avoid loopback: outbound server domains must resolve directly
            testRules.add(DNSRule_DefaultOptions().apply {
                outbound = mutableListOf("any")
                server = "dns-direct"
            })
            dns.rules = testRules
        } else {
            // built-in DNS rules
            if (ipv6Mode == IPv6Mode.DISABLE) {
                dns.rules.add(0, DNSRule_DefaultOptions().apply {
                    query_type = listOf("AAAA")
                    action = "reject"
                })
            } else if (ipv6Mode == IPv6Mode.ONLY) {
                dns.rules.add(0, DNSRule_DefaultOptions().apply {
                    query_type = listOf("A")
                    action = "reject"
                })
            }

            // 提取 directDNS 与 remoteDns 的域名及 IP/CIDR 目标
            val (rawDirectDomains, directIps) = extractDnsTargets(directDNS, false)
            val (rawRemoteDomains, remoteIps) = extractDnsTargets(remoteDns, true)
            val directDomains = rawDirectDomains - rawRemoteDomains
            val remoteDomains = rawRemoteDomains

            // 构建最优先前置路由规则（须位于所有用户规则之前）
            val topRouteRules = mutableListOf<Rule>()

            // 1. sing-box 1.13：sniff（须位于规则最前）
            if (needSniff) {
                topRouteRules.add(Rule_DefaultOptions().apply {
                    action = "sniff"
                })
            }

            // A1: subscription fetches via the dedicated loopback inbound.
            //  - the preflight sentinel (a dead loopback destination) is answered
            //    locally, so the identity probe never touches the proxy;
            //  - real fetches from the manager's own UID are pinned to the
            //    selected proxy ahead of every user/direct rule;
            //  - anything else on that inbound is rejected. A Root module that
            //    cannot resolve the caller's UID therefore fails closed.
            if (!forExport) {
                val managerUid = SagerNet.application.applicationInfo.uid
                topRouteRules.add(Rule_DefaultOptions().apply {
                    inbound = listOf(TAG_SUB_FETCH)
                    user_id = listOf(managerUid)
                    ip_cidr = listOf("127.0.0.1/32")
                    outbound = TAG_DIRECT
                })
                topRouteRules.add(Rule_DefaultOptions().apply {
                    inbound = listOf(TAG_SUB_FETCH)
                    user_id = listOf(managerUid)
                    outbound = mainProxyTag
                })
                topRouteRules.add(Rule_DefaultOptions().apply {
                    inbound = listOf(TAG_SUB_FETCH)
                    action = "reject"
                })
            }

            // @author 雾晚: sniff must run before Root's configured probe/domain routes.
            // This keeps local CONNECT measurements on the same selected proxy as core tests.
            if (isRootTun) {
                val probeHost = runCatching { java.net.URI(DataStore.connectionTestURL).host }.getOrNull()
                // Exit diagnostics must measure the selected outbound even when a
                // destination rule (or Clash direct mode) would otherwise bypass it.
                // Only loopback callers on mixed-in qualify; LAN clients keep their routes.
                if (!DataStore.mixedInboundDisabled) topRouteRules.add(Rule_DefaultOptions().apply {
                    inbound = listOf(TAG_MIXED)
                    source_ip_cidr = listOf("127.0.0.1/32")
                    domain = listOf("ipwho.is", "api.ip.sb", "cloudflare.com", "api.ipify.org",
                        "scamalytics.com", "my.ippure.com", "proxycheck.io")
                    outbound = mainProxyTag
                })
                if (!probeHost.isNullOrBlank()) topRouteRules.add(Rule_DefaultOptions().apply {
                    inbound = listOf(TAG_MIXED)
                    domain = listOf(probeHost)
                    outbound = mainProxyTag
                })
            }

            // 2. resolve 动作：强制单栈解析杜绝远端 VPS 双栈泄露；用户显式开启 resolveDestination 时按策略传出
            // @author 雾晚: outbound strategy already handles address families.
            // Do not force remote DNS before every HTTP CONNECT / TLS handshake.
            if (DataStore.resolveDestination) {
                topRouteRules.add(Rule_DefaultOptions().apply {
                    action = "resolve"
                    strategy = genDomainStrategy(true)
                })
            }

            // 3. hijack-dns 拦截入站 DNS 流量进入内置 DNS 引擎
            topRouteRules.add(Rule_DefaultOptions().apply {
                port = listOf(53)
                action = "hijack-dns"
            })
            topRouteRules.add(Rule_DefaultOptions().apply {
                protocol = listOf("dns")
                action = "hijack-dns"
            })

            // 4. IP 版本禁用规则
            if (ipv6Mode == IPv6Mode.DISABLE) {
                topRouteRules.add(Rule_DefaultOptions().apply {
                    ip_version = 6
                    action = "reject"
                })
            } else if (ipv6Mode == IPv6Mode.ONLY) {
                topRouteRules.add(Rule_DefaultOptions().apply {
                    ip_version = 4
                    action = "reject"
                })
            }

            // 5. 直连 DNS 硬隔离规则（锁定 direct，绝不走代理）
            if (directDomains.isNotEmpty()) {
                topRouteRules.add(Rule_DefaultOptions().apply {
                    domain = directDomains.toList()
                    outbound = TAG_DIRECT
                })
            }
            if (directIps.isNotEmpty()) {
                topRouteRules.add(Rule_DefaultOptions().apply {
                    ip_cidr = directIps.toList()
                    outbound = TAG_DIRECT
                })
            }

            // 6. 远程 DNS 硬隔离规则（强制锁定 mainProxyTag，绝不回退或走国内直连）
            if (remoteDomains.isNotEmpty()) {
                topRouteRules.add(Rule_DefaultOptions().apply {
                    domain = remoteDomains.toList()
                    outbound = mainProxyTag
                })
            }
            if (remoteIps.isNotEmpty()) {
                topRouteRules.add(Rule_DefaultOptions().apply {
                    ip_cidr = remoteIps.toList()
                    outbound = mainProxyTag
                })
            }

            route.rules.addAll(0, topRouteRules)
            // block mcast
            route.rules.add(Rule_DefaultOptions().apply {
                ip_cidr = listOf("224.0.0.0/3", "ff00::/8")
                action = "reject"
            })
            // FakeDNS obj (sing-box 1.14: fakeip configured as a server in dns.servers)
            if (useFakeDns) {
                // @author 雾晚: sing-box expresses Fake-IP exceptions as DNS rules.
                dns.rules.add(0, DNSRule_DefaultOptions().apply {
                    domain = listOf("localhost", "pool.ntp.org")
                    domain_suffix = listOf(".lan", ".local", ".localhost", ".pool.ntp.org")
                    domain_regex = listOf("(?i)^(ntp|time)([0-9]+)?[.]")
                    server = "dns-direct"
                })
                dns.servers.add(DNSServerOptions().apply {
                    type = "fakeip"
                    tag = "dns-fake"
                    inet4_range = "198.18.0.0/15"
                    if (ipv6Mode != IPv6Mode.DISABLE) {
                        inet6_range = "fc00::/18"
                    }
                })
                dns.rules.add(DNSRule_DefaultOptions().apply {
                    inbound = listOf("tun-in")
                    server = "dns-fake"
                    disable_cache = true
                    query_type = when (ipv6Mode) {
                        IPv6Mode.DISABLE -> listOf("A")
                        IPv6Mode.ONLY -> listOf("AAAA")
                        else -> listOf("A", "AAAA")
                    }
                })
            }
            if (dnsHosts.isNotEmpty()) {
                dns.rules.add(0, DNSRule_DefaultOptions().apply {
                    server = TAG_DNS_HOSTS
                    _hack_config_map["ip_accept_any"] = true
                })
            }
            // avoid loopback
            dns.rules.add(0, DNSRule_DefaultOptions().apply {
                outbound = mutableListOf("any")
                server = "dns-direct"
            })
            // force bypass (always top DNS rule)
            if (domainListDNSDirectForce.isNotEmpty()) {
                dns.rules.add(0, DNSRule_DefaultOptions().apply {
                    makeSingBoxRule(domainListDNSDirectForce.toHashSet().toList())
                    server = "dns-direct"
                })
            }
            perGroupResolver.forEach { (gid, resolver) ->
                val hosts = perGroupServerHosts[gid]
                    ?.filter { it.isNotBlank() && isExclusiveCustomHost(it) }
                    ?.map { "full:$it" }
                if (hosts.isNullOrEmpty()) return@forEach

                val serverTag = "dns-sub-$gid"
                val address = normalizeDnsAddress(resolver)
                dns.servers.add(
                    buildDnsServer(
                        address = address,
                        tag = serverTag,
                        detour = TAG_DIRECT,
                        domainResolver = "dns-direct",
                        domainStrategy = autoDnsDomainStrategy(SingBoxOptionsUtil.domainStrategy("server"))
                    )
                )
                dns.rules.add(0, DNSRule_DefaultOptions().apply {
                    makeSingBoxRule(hosts)
                    server = serverTag
                })
            }
        }

        if (!forTest && ipv6Mode == IPv6Mode.DISABLE) {
            dns.rules.add(0, DNSRule_DefaultOptions().apply {
                query_type = listOf("AAAA")
                action = "reject"
            })
        } else if (!forTest && ipv6Mode == IPv6Mode.ONLY) {
            dns.rules.add(0, DNSRule_DefaultOptions().apply {
                query_type = listOf("A")
                action = "reject"
            })
        }

        // Synchronize route.rules and route.final_ against available outbound tags to avoid "tag not found"
        val availableOutboundTags = outbounds.mapNotNull { it.asMap()["tag"]?.toString() }.toSet()
        route.rules.filterIsInstance<Rule_DefaultOptions>().forEach { r ->
            val out = r.outbound
            if (!out.isNullOrBlank() && out !in availableOutboundTags) {
                if (out == TAG_PROXY && availableOutboundTags.contains(groupTag)) {
                    r.outbound = groupTag
                } else if (out == groupTag && availableOutboundTags.contains(TAG_PROXY)) {
                    r.outbound = TAG_PROXY
                } else if (group?.name?.isNotBlank() == true && out == group.name && availableOutboundTags.contains(groupTag)) {
                    r.outbound = groupTag
                } else {
                    Logs.w("ConfigBuilder: rule outbound tag '$out' not found in outbounds, fallback to '$mainProxyTag'")
                    r.outbound = mainProxyTag
                }
            }
        }
        // @author 雾晚: transform only after existing outbound validation/fallback.
        route.rules = route.rules.map { AppRouteIdentity.route(it) }.toMutableList()
        if (!route.final_.isNullOrBlank() && route.final_ !in availableOutboundTags) {
            route.final_ = mainProxyTag
        }

        // Legacy outbounds implicitly used their first item as the default route. Endpoints are
        // partitioned out of that list, so an unset final would silently fall back to direct.
        route.ensureMainRouteFinal(mainProxyTag)
        val routeFinalState = when (route.final_) {
            null, "" -> "unset"
            mainProxyTag -> "main"
            else -> "other"
        }
        Logs.i(
            "RouteFinalTrace profileId=${proxy.id} forTest=$forTest " +
                "legacyExportGlobalMode=${!forTest && forExport && DataStore.globalMode} selector=$buildSelector " +
                "finalState=$routeFinalState ruleCount=${route.rules.size}"
        )

    }.let { options ->
        val configMap = finalizeRootConfig(
            options,
            globalCustomConfig = if (forTest) "" else DataStore.globalCustomConfig,
            profileCustomConfig = proxy.requireBean().customConfigJson,
        )
        val endpointTags = (configMap["endpoints"] as? List<*>)
            .orEmpty()
            .mapNotNull { (it as? Map<*, *>)?.get("tag")?.toString() }
        val outboundNodes = (configMap["outbounds"] as? List<*>)
            .orEmpty()
            .mapNotNull { it as? Map<*, *> }
        val outboundTags = outboundNodes.mapNotNull { it["tag"]?.toString() }
        val availableTags = (endpointTags + outboundTags).toSet()
        val references = buildList {
            val endpointNodes = (configMap["endpoints"] as? List<*>)
                .orEmpty()
                .mapNotNull { it as? Map<*, *> }
            (endpointNodes + outboundNodes).forEach { node ->
                val source = node["tag"]?.toString() ?: "<untagged>"
                node["detour"]?.toString()?.takeIf { it.isNotBlank() }?.let {
                    add("$source->$it")
                }
                if (node["type"] == "selector") {
                    (node["outbounds"] as? List<*>)?.forEach { target ->
                        target?.toString()?.takeIf { it.isNotBlank() }?.let {
                            add("$source=>$it")
                        }
                    }
                }
            }
            val route = configMap["route"] as? Map<*, *>
            route?.get("final")?.toString()?.takeIf { it.isNotBlank() }?.let {
                add("route.final->$it")
            }
        }
        val unresolvedTargets = references.mapNotNull { reference ->
            reference.substringAfterLast("->", reference.substringAfterLast("=>"))
                .takeUnless { it in availableTags }
        }.distinct()
        Logs.i(
            "ChainTopologyTrace profileId=${proxy.id} forTest=$forTest " +
                "endpoints=$endpointTags outbounds=$outboundTags " +
                "references=$references unresolved=$unresolvedTargets"
        )
        var editorConfig = com.google.gson.JsonParser.parseString(gson.toJson(configMap)).asJsonObject
        editorDrafts.values.forEach { draft ->
            editorConfig = io.nekohasekai.sagernet.group.editor.GroupEditor.patchOutbounds(
                editorConfig, draft.copy(parameters = draft.parameters.copy(
                    url = DataStore.resolvedGroupUrlTestUrl(draft.id))),
                if (draft.id == proxy.groupId) TAG_PROXY else draft.name,
                tagMap, DataStore.connectionTestURL,
                defaultTag = if (draft.id == proxy.groupId) tagMap[proxy.id] else null,
            )
        }
        ConfigBuildResult(
            gson.toJson(editorConfig),
            externalIndexMap,
            proxy.id,
            trafficMap,
            tagMap,
            if (buildSelector || useAutoSelect || useLoadBalance) group?.id ?: 0L else -1L,
            balancerMemberMap,
            balancerTagMap,
            tagMap.entries.associate { it.value to it.key },
            activeStrategyTag = mainProxyWiring.activeStrategyTag,
            activeStrategyKind = if (proxy.type == ProxyEntity.TYPE_BALANCER && balancerTagMap.containsKey(proxy.id)) "balancer" else "",
            activeStrategyId = if (proxy.type == ProxyEntity.TYPE_BALANCER) proxy.id else 0L
        )
    }

}
