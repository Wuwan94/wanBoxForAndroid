// @author 雾晚
package io.nekohasekai.sagernet.ui

import io.nekohasekai.sagernet.R

/**
 * Phase 3 §P3.2：设置页本地搜索索引。
 *
 * 纯 Kotlin，不碰 Android 资源解析：标题 / 摘要 / 分组标题只存资源 id，
 * 文本由调用方注入的 [resolve] 提供（运行时 = Context.getString，单测 = strings.xml 解析结果）。
 *
 * 覆盖：设置首页 16 个入口行 + global_preferences.xml 65 个叶子 key + core 页 6 个动态动作。
 * 偏好项的 section / 分组标题由 SettingsSections 单一归属表推导，标题 / 摘要与 XML 一致
 * （`SettingsSearchIndexTest` 逐条比对 XML，漂移即失败）。
 */
internal object SettingsSearchIndex {

    enum class Kind { HOME_ROW, PREFERENCE, CORE_ACTION }

    /** 首页行的点击目标；SECTION 走 `SettingsFragment.forSection(section, scrollToKey)`。 */
    enum class HomeTarget { SECTION, ROUTE, TOOLS, DOCS, TRAFFIC, LOGS, ABOUT, APPS }

    const val PATH_SEPARATOR = " › "

    data class Entry(
        val id: String,
        val kind: Kind,
        val section: String?,
        val titleRes: Int,
        val summaryRes: Int? = null,
        val groupTitleRes: Int? = null,
        val homeTarget: HomeTarget? = null,
        val homeViewId: Int? = null,
        val keywords: List<String> = emptyList(),
    ) {
        fun title(resolve: (Int) -> String): String = resolve(titleRes)

        fun summary(resolve: (Int) -> String): String? = summaryRes?.let(resolve)

        /** 面包屑：section 标题 › 分组标题（首页行只有分组标题）。 */
        fun path(resolve: (Int) -> String): String {
            val parts = ArrayList<String>(2)
            section?.let { SettingsSearchIndex.sectionTitleRes[it] }?.let { parts.add(resolve(it)) }
            groupTitleRes?.let { parts.add(resolve(it)) }
            return parts.joinToString(PATH_SEPARATOR)
        }

        internal fun matches(needle: String, resolve: (Int) -> String): Boolean {
            val haystack = buildList {
                // 首页行不拿 view id 参与匹配，避免搜 "settings" 命中全部 16 行。
                if (kind != Kind.HOME_ROW) add(id)
                addAll(keywords)
                add(resolve(titleRes))
                summaryRes?.let { add(resolve(it)) }
                groupTitleRes?.let { add(resolve(it)) }
            }
            return haystack.any { it.lowercase().contains(needle) }
        }
    }

    /** 子页标题（与 SettingsFragment 的 when(page) 一致）。 */
    val sectionTitleRes = mapOf(
        "connection" to R.string.minimal_connection,
        "core" to R.string.minimal_core,
        "dns" to R.string.minimal_dns,
        "network" to R.string.minimal_network,
        "security" to R.string.minimal_security,
        "testing" to R.string.minimal_testing,
        "appearance" to R.string.minimal_appearance,
        "maintenance" to R.string.minimal_maintenance,
        "backup" to R.string.minimal_backup,
    )

    /** 中英别名：让用户在任意界面语言下都能用习惯说法搜到（与标题/摘要互补）。
     *  必须声明在三个条目列表之前：列表初始化时就会调用 kw()。 */
    private val KEYWORDS: Map<String, List<String>> = mapOf(
        "home:settings_root" to listOf("连接 代理 connection proxy"),
        "home:settings_apps" to listOf("分应用 应用代理 per-app"),
        "home:settings_route" to listOf("路由 规则 route rules"),
        "home:settings_core" to listOf("核心 模块 core module"),
        "home:settings_dns" to listOf("域名解析 dns"),
        "home:settings_network" to listOf("网络 探测 加速 network"),
        "home:settings_security" to listOf("安全 规则集 订阅 security"),
        "home:settings_testing" to listOf("测速 测试 speedtest"),
        "home:settings_appearance" to listOf("外观 主题 语言 appearance theme"),
        "home:settings_backup" to listOf("备份 恢复 backup restore webdav"),
        "home:settings_tools" to listOf("工具 tools"),
        "home:settings_docs" to listOf("文档 教程 docs documentation"),
        "home:settings_traffic" to listOf("流量 统计 traffic chart"),
        "home:settings_logs" to listOf("日志 日志诊断 logcat"),
        "home:settings_maintenance" to listOf("维护 高级 重置 maintenance reset"),
        "home:settings_about" to listOf("关于 版本 about"),
        "disableMixedInbound" to listOf("混合入站 inbound 关闭"),
        "mixedPort" to listOf("port 端口 混合端口 http socks"),
        "mixedAuthConfig" to listOf("认证 auth 用户名 密码"),
        "lanSharing" to listOf("局域网 共享 lan sharing"),
        "bypassLan" to listOf("绕过局域网 入口旁路 bypass lan entry"),
        "bypassLanInCore" to listOf("内核路由直连 核心内绕过局域网 bypass lan core"),
        "strictRoute" to listOf("严格路由 strict route 分流"),
        "ipv6Mode" to listOf("ipv6"),
        "mtu" to listOf("mtu"),
        "isAutoConnect" to listOf("开机自启 autostart boot 启动"),
        "remoteDns" to listOf("远程 dns upstream"),
        "directDns" to listOf("直连 dns"),
        "domain_strategy_for_remote" to listOf("域名策略 domain strategy"),
        "domain_strategy_for_direct" to listOf("域名策略 domain strategy 直连"),
        "domain_strategy_for_server" to listOf("域名策略 domain strategy 服务器"),
        "enableDnsRouting" to listOf("dns 路由 分流"),
        "enableFakeDns" to listOf("fakedns fake dns"),
        "dnsHosts" to listOf("hosts 域名映射"),
        "trafficSniffing" to listOf("嗅探 sniff"),
        "blockQuic" to listOf("quic"),
        "resolveDestination" to listOf("解析目标 resolve destination"),
        "dualNetworkAcceleration" to listOf("双网加速 dual network"),
        "concurrentDial" to listOf("并发拨号 concurrent dial"),
        "smartAutoStopEnabled" to listOf("智能停止 smart auto stop"),
        "networkRules" to listOf("按网络规则 network rules wifi"),
        "smartAutoStopPermission" to listOf("通知权限 notification permission"),
        "enableTLSFragment" to listOf("tls 分片 fragment"),
        "fragmentLength" to listOf("分片长度 fragment length"),
        "fragmentInterval" to listOf("分片间隔 fragment interval"),
        "sharedInterceptionEnabled" to listOf("共享接管 ebpf shared interception"),
        "sharedInterceptionInterfaces" to listOf("共享接管 网卡 interface"),
        "sharedInterceptionDataPlane" to listOf("共享接管 数据面 data plane"),
        "sharedInterceptionDefaultInterface" to listOf("共享接管 默认网卡"),
        "sharedInterceptionUdpTimeout" to listOf("共享接管 udp 超时 timeout"),
        "sharedInterceptionIncludeCidr" to listOf("共享接管 cidr 包含"),
        "sharedInterceptionExcludeCidr" to listOf("共享接管 cidr 排除"),
        "sharedInterceptionIncludeMac" to listOf("共享接管 mac 包含"),
        "sharedInterceptionExcludeMac" to listOf("共享接管 mac 排除"),
        "rulesProvider" to listOf("规则集 provider geosite geoip"),
        "rulesGeositeUrl" to listOf("geosite 规则集 url"),
        "rulesGeoipUrl" to listOf("geoip 规则集 url"),
        "rulesUpdateInterval" to listOf("规则集 更新间隔 update interval"),
        "subscriptionConnectionPolicy" to listOf("订阅 连接策略 subscription policy"),
        "defaultSubscriptionUserAgent" to listOf("user agent ua 订阅"),
        "globalAllowInsecure" to listOf("tls 不安全 insecure 证书"),
        "allowInsecureOnRequest" to listOf("按请求允许不安全 insecure"),
        "appTLSVersion" to listOf("tls 版本 version"),
        "connectionTestURL" to listOf("连接测试 url test"),
        "udpProbeServer" to listOf("udp 回显 probe echo"),
        "speedTestMode" to listOf("测速 speedtest speed test"),
        "speedTestTimeoutMs" to listOf("测速 超时 timeout"),
        "simpleDownloadURL" to listOf("测速 下载地址 download"),
        "nightTheme" to listOf("夜间 主题 night dark"),
        "appLanguage" to listOf("语言 language"),
        "profileCardStyle" to listOf("卡片样式 card style"),
        "profileTrafficStatistics" to listOf("流量统计 traffic statistics"),
        "showLandingIp" to listOf("落地 ip landing"),
        "alwaysShowAddress" to listOf("显示地址 address"),
        "show_subscription_info_card" to listOf("订阅信息卡 subscription card"),
        "hapticFeedback" to listOf("震动 触感 haptic vibrate"),
        "confirmProfileDelete" to listOf("删除确认 confirm delete"),
        "logLevel" to listOf("日志 logcat level"),
        "globalCustomConfig" to listOf("自定义配置 custom config json"),
        "clearCache" to listOf("清理缓存 clear cache"),
        "resetSettings" to listOf("重置 恢复默认 reset"),
        "hotUpdateModuleStatus" to listOf("模块状态 module status 版本"),
        "healthCheckMode" to listOf("健康检查 health check"),
        "healthCheckFailoverNow" to listOf("故障转移 failover"),
        "moduleRestartCore" to listOf("重启核心 restart core"),
        "moduleConfigRollback" to listOf("配置回滚 config rollback"),
        "exportDiagnostics" to listOf("导出诊断 诊断包 diagnostics"),
    )

    /** 声明顺序在三个列表之后，用 lazy 规避 object 属性初始化顺序。 */
    val entries: List<Entry> by lazy { homeRows + preferenceEntries + coreActions }

    /** 空查询返回空列表；标题命中优先，其余保持索引顺序（首页行 -> 偏好项 -> 核心动作）。 */
    fun search(query: String, resolve: (Int) -> String): List<Entry> {
        val needle = query.trim().lowercase()
        if (needle.isEmpty()) return emptyList()
        val matched = entries.filter { it.matches(needle, resolve) }
        return matched.sortedBy { if (it.title(resolve).lowercase().contains(needle)) 0 else 1 }
    }

    private fun kw(id: String): List<String> = KEYWORDS[id].orEmpty()

    private val homeRows = listOf(
        Entry(id = "home:settings_root", kind = Kind.HOME_ROW, section = "connection",
            titleRes = R.string.minimal_connection, summaryRes = R.string.settings_row_connection_summary,
            groupTitleRes = R.string.settings_group_connection, homeTarget = HomeTarget.SECTION,
            homeViewId = R.id.settings_root, keywords = kw("home:settings_root")),
        Entry(id = "home:settings_apps", kind = Kind.HOME_ROW, section = null,
            titleRes = R.string.per_app_proxy, summaryRes = R.string.per_app_proxy_summary,
            groupTitleRes = R.string.settings_group_connection, homeTarget = HomeTarget.APPS,
            homeViewId = R.id.settings_apps, keywords = kw("home:settings_apps")),
        Entry(id = "home:settings_route", kind = Kind.HOME_ROW, section = null,
            titleRes = R.string.menu_route, summaryRes = R.string.settings_row_route_summary,
            groupTitleRes = R.string.settings_group_connection, homeTarget = HomeTarget.ROUTE,
            homeViewId = R.id.settings_route, keywords = kw("home:settings_route")),
        Entry(id = "home:settings_core", kind = Kind.HOME_ROW, section = "core",
            titleRes = R.string.minimal_core, summaryRes = R.string.settings_row_core_summary,
            groupTitleRes = R.string.settings_group_connection, homeTarget = HomeTarget.SECTION,
            homeViewId = R.id.settings_core, keywords = kw("home:settings_core")),
        Entry(id = "home:settings_dns", kind = Kind.HOME_ROW, section = "dns",
            titleRes = R.string.minimal_dns, summaryRes = R.string.settings_row_dns_summary,
            groupTitleRes = R.string.settings_group_network, homeTarget = HomeTarget.SECTION,
            homeViewId = R.id.settings_dns, keywords = kw("home:settings_dns")),
        Entry(id = "home:settings_network", kind = Kind.HOME_ROW, section = "network",
            titleRes = R.string.minimal_network, summaryRes = R.string.settings_row_network_summary,
            groupTitleRes = R.string.settings_group_network, homeTarget = HomeTarget.SECTION,
            homeViewId = R.id.settings_network, keywords = kw("home:settings_network")),
        Entry(id = "home:settings_security", kind = Kind.HOME_ROW, section = "security",
            titleRes = R.string.minimal_security, summaryRes = R.string.settings_row_security_summary,
            groupTitleRes = R.string.settings_group_network, homeTarget = HomeTarget.SECTION,
            homeViewId = R.id.settings_security, keywords = kw("home:settings_security")),
        Entry(id = "home:settings_testing", kind = Kind.HOME_ROW, section = "testing",
            titleRes = R.string.minimal_testing, summaryRes = R.string.settings_row_testing_summary,
            groupTitleRes = R.string.settings_group_network, homeTarget = HomeTarget.SECTION,
            homeViewId = R.id.settings_testing, keywords = kw("home:settings_testing")),
        Entry(id = "home:settings_appearance", kind = Kind.HOME_ROW, section = "appearance",
            titleRes = R.string.minimal_appearance, summaryRes = R.string.settings_row_appearance_summary,
            groupTitleRes = R.string.settings_group_appearance, homeTarget = HomeTarget.SECTION,
            homeViewId = R.id.settings_appearance, keywords = kw("home:settings_appearance")),
        Entry(id = "home:settings_backup", kind = Kind.HOME_ROW, section = "backup",
            titleRes = R.string.minimal_backup, summaryRes = R.string.settings_row_backup_summary,
            groupTitleRes = R.string.settings_group_system, homeTarget = HomeTarget.SECTION,
            homeViewId = R.id.settings_backup, keywords = kw("home:settings_backup")),
        Entry(id = "home:settings_tools", kind = Kind.HOME_ROW, section = null,
            titleRes = R.string.menu_tools, summaryRes = R.string.settings_row_tools_summary,
            groupTitleRes = R.string.settings_group_system, homeTarget = HomeTarget.TOOLS,
            homeViewId = R.id.settings_tools, keywords = kw("home:settings_tools")),
        Entry(id = "home:settings_docs", kind = Kind.HOME_ROW, section = null,
            titleRes = R.string.menu_documentation, summaryRes = R.string.settings_row_docs_summary,
            groupTitleRes = R.string.settings_group_system, homeTarget = HomeTarget.DOCS,
            homeViewId = R.id.settings_docs, keywords = kw("home:settings_docs")),
        Entry(id = "home:settings_traffic", kind = Kind.HOME_ROW, section = null,
            titleRes = R.string.settings_row_traffic_title, summaryRes = R.string.settings_row_traffic_summary,
            groupTitleRes = R.string.settings_group_system, homeTarget = HomeTarget.TRAFFIC,
            homeViewId = R.id.settings_traffic, keywords = kw("home:settings_traffic")),
        Entry(id = "home:settings_logs", kind = Kind.HOME_ROW, section = null,
            titleRes = R.string.minimal_logs, summaryRes = R.string.settings_row_logs_summary,
            groupTitleRes = R.string.settings_group_system, homeTarget = HomeTarget.LOGS,
            homeViewId = R.id.settings_logs, keywords = kw("home:settings_logs")),
        Entry(id = "home:settings_maintenance", kind = Kind.HOME_ROW, section = "maintenance",
            titleRes = R.string.minimal_maintenance, summaryRes = R.string.settings_row_maintenance_summary,
            groupTitleRes = R.string.settings_group_system, homeTarget = HomeTarget.SECTION,
            homeViewId = R.id.settings_maintenance, keywords = kw("home:settings_maintenance")),
        Entry(id = "home:settings_about", kind = Kind.HOME_ROW, section = null,
            titleRes = R.string.minimal_about, summaryRes = R.string.settings_row_about_summary,
            groupTitleRes = R.string.settings_group_system, homeTarget = HomeTarget.ABOUT,
            homeViewId = R.id.settings_about, keywords = kw("home:settings_about")),
    )

    private val preferenceEntries = listOf(
        Entry(id = "disableMixedInbound", kind = Kind.PREFERENCE, section = "connection", titleRes = R.string.disable_mixed_inbound, summaryRes = R.string.disable_mixed_inbound_sum, groupTitleRes = R.string.settings_section_proxy_inbound, keywords = kw("disableMixedInbound")),
        Entry(id = "mixedPort", kind = Kind.PREFERENCE, section = "connection", titleRes = R.string.port_proxy, summaryRes = null, groupTitleRes = R.string.settings_section_proxy_inbound, keywords = kw("mixedPort")),
        Entry(id = "mixedAuthConfig", kind = Kind.PREFERENCE, section = "connection", titleRes = R.string.mixed_auth_config, summaryRes = null, groupTitleRes = R.string.settings_section_proxy_inbound, keywords = kw("mixedAuthConfig")),
        Entry(id = "lanSharing", kind = Kind.PREFERENCE, section = "connection", titleRes = R.string.lan_sharing, summaryRes = null, groupTitleRes = R.string.settings_section_lan_sharing, keywords = kw("lanSharing")),
        Entry(id = "bypassLan", kind = Kind.PREFERENCE, section = "connection", titleRes = R.string.route_opt_bypass_lan, summaryRes = R.string.bypass_lan_summary, groupTitleRes = R.string.settings_section_lan_sharing, keywords = kw("bypassLan")),
        Entry(id = "bypassLanInCore", kind = Kind.PREFERENCE, section = "connection", titleRes = R.string.bypass_lan_in_core, summaryRes = R.string.bypass_lan_in_core_summary, groupTitleRes = R.string.settings_section_lan_sharing, keywords = kw("bypassLanInCore")),
        Entry(id = "strictRoute", kind = Kind.PREFERENCE, section = "connection", titleRes = R.string.strict_route, summaryRes = R.string.strict_route_sum, groupTitleRes = R.string.settings_section_route_network, keywords = kw("strictRoute")),
        Entry(id = "ipv6Mode", kind = Kind.PREFERENCE, section = "connection", titleRes = R.string.ipv6, summaryRes = null, groupTitleRes = R.string.settings_section_route_network, keywords = kw("ipv6Mode")),
        Entry(id = "mtu", kind = Kind.PREFERENCE, section = "connection", titleRes = R.string.mtu, summaryRes = null, groupTitleRes = R.string.settings_section_route_network, keywords = kw("mtu")),
        Entry(id = "isAutoConnect", kind = Kind.PREFERENCE, section = "connection", titleRes = R.string.auto_connect, summaryRes = R.string.auto_connect_summary, groupTitleRes = R.string.settings_section_startup, keywords = kw("isAutoConnect")),
        Entry(id = "remoteDns", kind = Kind.PREFERENCE, section = "dns", titleRes = R.string.remote_dns, summaryRes = null, groupTitleRes = R.string.settings_section_dns_upstream, keywords = kw("remoteDns")),
        Entry(id = "directDns", kind = Kind.PREFERENCE, section = "dns", titleRes = R.string.direct_dns, summaryRes = null, groupTitleRes = R.string.settings_section_dns_upstream, keywords = kw("directDns")),
        Entry(id = "domain_strategy_for_remote", kind = Kind.PREFERENCE, section = "dns", titleRes = R.string.domain_strategy_for_remote, summaryRes = null, groupTitleRes = R.string.settings_section_dns_policy, keywords = kw("domain_strategy_for_remote")),
        Entry(id = "domain_strategy_for_direct", kind = Kind.PREFERENCE, section = "dns", titleRes = R.string.domain_strategy_for_direct, summaryRes = null, groupTitleRes = R.string.settings_section_dns_policy, keywords = kw("domain_strategy_for_direct")),
        Entry(id = "domain_strategy_for_server", kind = Kind.PREFERENCE, section = "dns", titleRes = R.string.domain_strategy_for_server, summaryRes = null, groupTitleRes = R.string.settings_section_dns_policy, keywords = kw("domain_strategy_for_server")),
        Entry(id = "enableDnsRouting", kind = Kind.PREFERENCE, section = "dns", titleRes = R.string.enable_dns_routing, summaryRes = R.string.dns_routing_message, groupTitleRes = R.string.settings_section_dns_resolution, keywords = kw("enableDnsRouting")),
        Entry(id = "enableFakeDns", kind = Kind.PREFERENCE, section = "dns", titleRes = R.string.enable_fakedns, summaryRes = R.string.fakedns_message, groupTitleRes = R.string.settings_section_dns_resolution, keywords = kw("enableFakeDns")),
        Entry(id = "dnsHosts", kind = Kind.PREFERENCE, section = "dns", titleRes = R.string.dns_hosts, summaryRes = null, groupTitleRes = R.string.settings_section_dns_resolution, keywords = kw("dnsHosts")),
        Entry(id = "trafficSniffing", kind = Kind.PREFERENCE, section = "network", titleRes = R.string.traffic_sniffing, summaryRes = null, groupTitleRes = R.string.settings_section_probe_acceleration, keywords = kw("trafficSniffing")),
        Entry(id = "blockQuic", kind = Kind.PREFERENCE, section = "network", titleRes = R.string.core_block_quic_title, summaryRes = R.string.core_block_quic_summary, groupTitleRes = R.string.settings_section_probe_acceleration, keywords = kw("blockQuic")),
        Entry(id = "resolveDestination", kind = Kind.PREFERENCE, section = "network", titleRes = R.string.resolve_destination, summaryRes = R.string.resolve_destination_summary, groupTitleRes = R.string.settings_section_probe_acceleration, keywords = kw("resolveDestination")),
        Entry(id = "dualNetworkAcceleration", kind = Kind.PREFERENCE, section = "network", titleRes = R.string.dual_network_acceleration, summaryRes = R.string.dual_network_acceleration_summary, groupTitleRes = R.string.settings_section_probe_acceleration, keywords = kw("dualNetworkAcceleration")),
        Entry(id = "concurrentDial", kind = Kind.PREFERENCE, section = "network", titleRes = R.string.concurrent_dial, summaryRes = R.string.concurrent_dial_summary, groupTitleRes = R.string.settings_section_probe_acceleration, keywords = kw("concurrentDial")),
        Entry(id = "smartAutoStopEnabled", kind = Kind.PREFERENCE, section = "network", titleRes = R.string.smart_auto_stop_enabled_title, summaryRes = R.string.network_rules_toggle_summary, groupTitleRes = R.string.settings_section_network_rules, keywords = kw("smartAutoStopEnabled")),
        Entry(id = "networkRules", kind = Kind.PREFERENCE, section = "network", titleRes = R.string.network_rules_configure_title, summaryRes = R.string.network_rules_summary, groupTitleRes = R.string.settings_section_network_rules, keywords = kw("networkRules")),
        Entry(id = "smartAutoStopPermission", kind = Kind.PREFERENCE, section = "network", titleRes = R.string.smart_auto_stop_permission_title, summaryRes = R.string.smart_auto_stop_permission, groupTitleRes = R.string.settings_section_network_rules, keywords = kw("smartAutoStopPermission")),
        Entry(id = "enableTLSFragment", kind = Kind.PREFERENCE, section = "network", titleRes = R.string.enable_tls_fragment, summaryRes = null, groupTitleRes = R.string.fragment_settings, keywords = kw("enableTLSFragment")),
        Entry(id = "fragmentLength", kind = Kind.PREFERENCE, section = "network", titleRes = R.string.fragment_length, summaryRes = null, groupTitleRes = R.string.fragment_settings, keywords = kw("fragmentLength")),
        Entry(id = "fragmentInterval", kind = Kind.PREFERENCE, section = "network", titleRes = R.string.fragment_interval, summaryRes = null, groupTitleRes = R.string.fragment_settings, keywords = kw("fragmentInterval")),
        Entry(id = "sharedInterceptionEnabled", kind = Kind.PREFERENCE, section = "network", titleRes = R.string.shared_interception_title, summaryRes = R.string.shared_interception_summary, groupTitleRes = R.string.settings_section_shared_interception, keywords = kw("sharedInterceptionEnabled")),
        Entry(id = "sharedInterceptionInterfaces", kind = Kind.PREFERENCE, section = "network", titleRes = R.string.shared_interception_interfaces, summaryRes = R.string.shared_interception_interfaces_summary, groupTitleRes = R.string.settings_section_shared_interception, keywords = kw("sharedInterceptionInterfaces")),
        Entry(id = "sharedInterceptionDataPlane", kind = Kind.PREFERENCE, section = "network", titleRes = R.string.shared_interception_data_plane, summaryRes = null, groupTitleRes = R.string.settings_section_shared_interception, keywords = kw("sharedInterceptionDataPlane")),
        Entry(id = "sharedInterceptionDefaultInterface", kind = Kind.PREFERENCE, section = "network", titleRes = R.string.shared_interception_default_interface, summaryRes = R.string.shared_interception_default_interface_summary, groupTitleRes = R.string.settings_section_shared_interception, keywords = kw("sharedInterceptionDefaultInterface")),
        Entry(id = "sharedInterceptionUdpTimeout", kind = Kind.PREFERENCE, section = "network", titleRes = R.string.shared_interception_udp_timeout, summaryRes = null, groupTitleRes = R.string.settings_section_shared_interception, keywords = kw("sharedInterceptionUdpTimeout")),
        Entry(id = "sharedInterceptionIncludeCidr", kind = Kind.PREFERENCE, section = "network", titleRes = R.string.shared_interception_include_cidr, summaryRes = R.string.shared_interception_filter_hint, groupTitleRes = R.string.settings_section_shared_interception, keywords = kw("sharedInterceptionIncludeCidr")),
        Entry(id = "sharedInterceptionExcludeCidr", kind = Kind.PREFERENCE, section = "network", titleRes = R.string.shared_interception_exclude_cidr, summaryRes = R.string.shared_interception_filter_hint, groupTitleRes = R.string.settings_section_shared_interception, keywords = kw("sharedInterceptionExcludeCidr")),
        Entry(id = "sharedInterceptionIncludeMac", kind = Kind.PREFERENCE, section = "network", titleRes = R.string.shared_interception_include_mac, summaryRes = R.string.shared_interception_filter_hint, groupTitleRes = R.string.settings_section_shared_interception, keywords = kw("sharedInterceptionIncludeMac")),
        Entry(id = "sharedInterceptionExcludeMac", kind = Kind.PREFERENCE, section = "network", titleRes = R.string.shared_interception_exclude_mac, summaryRes = R.string.shared_interception_filter_hint, groupTitleRes = R.string.settings_section_shared_interception, keywords = kw("sharedInterceptionExcludeMac")),
        Entry(id = "rulesProvider", kind = Kind.PREFERENCE, section = "security", titleRes = R.string.route_rules_provider, summaryRes = null, groupTitleRes = R.string.settings_section_rule_sets, keywords = kw("rulesProvider")),
        Entry(id = "rulesGeositeUrl", kind = Kind.PREFERENCE, section = "security", titleRes = R.string.rules_geosite_url, summaryRes = null, groupTitleRes = R.string.settings_section_rule_sets, keywords = kw("rulesGeositeUrl")),
        Entry(id = "rulesGeoipUrl", kind = Kind.PREFERENCE, section = "security", titleRes = R.string.rules_geoip_url, summaryRes = null, groupTitleRes = R.string.settings_section_rule_sets, keywords = kw("rulesGeoipUrl")),
        Entry(id = "rulesUpdateInterval", kind = Kind.PREFERENCE, section = "security", titleRes = R.string.ruleset_update_interval, summaryRes = R.string.ruleset_update_interval_summary, groupTitleRes = R.string.settings_section_rule_sets, keywords = kw("rulesUpdateInterval")),
        Entry(id = "subscriptionConnectionPolicy", kind = Kind.PREFERENCE, section = "security", titleRes = R.string.subscription_connection_policy, summaryRes = null, groupTitleRes = R.string.settings_section_subscription, keywords = kw("subscriptionConnectionPolicy")),
        Entry(id = "defaultSubscriptionUserAgent", kind = Kind.PREFERENCE, section = "security", titleRes = R.string.default_subscription_user_agent, summaryRes = null, groupTitleRes = R.string.settings_section_subscription, keywords = kw("defaultSubscriptionUserAgent")),
        Entry(id = "globalAllowInsecure", kind = Kind.PREFERENCE, section = "security", titleRes = R.string.global_allow_insecure, summaryRes = R.string.security_allow_insecure_warning, groupTitleRes = R.string.settings_section_tls_security, keywords = kw("globalAllowInsecure")),
        Entry(id = "allowInsecureOnRequest", kind = Kind.PREFERENCE, section = "security", titleRes = R.string.allow_insecure_on_request_sum, summaryRes = null, groupTitleRes = R.string.settings_section_tls_security, keywords = kw("allowInsecureOnRequest")),
        Entry(id = "appTLSVersion", kind = Kind.PREFERENCE, section = "security", titleRes = R.string.app_tls_version, summaryRes = null, groupTitleRes = R.string.settings_section_tls_security, keywords = kw("appTLSVersion")),
        Entry(id = "connectionTestURL", kind = Kind.PREFERENCE, section = "testing", titleRes = R.string.connection_test_url, summaryRes = null, groupTitleRes = R.string.settings_section_testing_endpoints, keywords = kw("connectionTestURL")),
        Entry(id = "udpProbeServer", kind = Kind.PREFERENCE, section = "testing", titleRes = R.string.udp_probe_server_title, summaryRes = R.string.udp_probe_server_summary, groupTitleRes = R.string.settings_section_testing_endpoints, keywords = kw("udpProbeServer")),
        Entry(id = "speedTestMode", kind = Kind.PREFERENCE, section = "testing", titleRes = R.string.speed_test_mode, summaryRes = null, groupTitleRes = R.string.settings_section_speed_test, keywords = kw("speedTestMode")),
        Entry(id = "speedTestTimeoutMs", kind = Kind.PREFERENCE, section = "testing", titleRes = R.string.speed_test_timeout_ms, summaryRes = null, groupTitleRes = R.string.settings_section_speed_test, keywords = kw("speedTestTimeoutMs")),
        Entry(id = "simpleDownloadURL", kind = Kind.PREFERENCE, section = "testing", titleRes = R.string.simple_download_url, summaryRes = null, groupTitleRes = R.string.settings_section_speed_test, keywords = kw("simpleDownloadURL")),
        Entry(id = "nightTheme", kind = Kind.PREFERENCE, section = "appearance", titleRes = R.string.night_mode, summaryRes = null, groupTitleRes = R.string.settings_section_appearance_base, keywords = kw("nightTheme")),
        Entry(id = "appLanguage", kind = Kind.PREFERENCE, section = "appearance", titleRes = R.string.language, summaryRes = null, groupTitleRes = R.string.settings_section_appearance_base, keywords = kw("appLanguage")),
        Entry(id = "profileCardStyle", kind = Kind.PREFERENCE, section = "appearance", titleRes = R.string.card_style, summaryRes = null, groupTitleRes = R.string.settings_section_appearance_cards, keywords = kw("profileCardStyle")),
        Entry(id = "profileTrafficStatistics", kind = Kind.PREFERENCE, section = "appearance", titleRes = R.string.profile_traffic_statistics, summaryRes = R.string.profile_traffic_statistics_summary, groupTitleRes = R.string.settings_section_appearance_cards, keywords = kw("profileTrafficStatistics")),
        Entry(id = "showLandingIp", kind = Kind.PREFERENCE, section = "appearance", titleRes = R.string.show_landing_ip, summaryRes = R.string.show_landing_ip_sum, groupTitleRes = R.string.settings_section_appearance_cards, keywords = kw("showLandingIp")),
        Entry(id = "alwaysShowAddress", kind = Kind.PREFERENCE, section = "appearance", titleRes = R.string.always_show_address, summaryRes = R.string.always_show_address_sum, groupTitleRes = R.string.settings_section_appearance_cards, keywords = kw("alwaysShowAddress")),
        Entry(id = "show_subscription_info_card", kind = Kind.PREFERENCE, section = "appearance", titleRes = R.string.show_subscription_info_card, summaryRes = R.string.show_subscription_info_card_summary, groupTitleRes = R.string.settings_section_appearance_cards, keywords = kw("show_subscription_info_card")),
        Entry(id = "hapticFeedback", kind = Kind.PREFERENCE, section = "appearance", titleRes = R.string.haptic_feedback, summaryRes = R.string.haptic_feedback_summary, groupTitleRes = R.string.settings_section_appearance_interaction, keywords = kw("hapticFeedback")),
        Entry(id = "confirmProfileDelete", kind = Kind.PREFERENCE, section = "appearance", titleRes = R.string.confirm_profile_delete, summaryRes = null, groupTitleRes = R.string.settings_section_appearance_interaction, keywords = kw("confirmProfileDelete")),
        Entry(id = "logLevel", kind = Kind.PREFERENCE, section = "maintenance", titleRes = R.string.log_level, summaryRes = null, groupTitleRes = R.string.settings_section_logging, keywords = kw("logLevel")),
        Entry(id = "globalCustomConfig", kind = Kind.PREFERENCE, section = "maintenance", titleRes = R.string.custom_config, summaryRes = R.string.advanced_json_warning, groupTitleRes = R.string.settings_section_advanced_config, keywords = kw("globalCustomConfig")),
        Entry(id = "clearCache", kind = Kind.PREFERENCE, section = "maintenance", titleRes = R.string.clear_cache, summaryRes = R.string.clear_cache_summary, groupTitleRes = R.string.settings_section_storage_reset, keywords = kw("clearCache")),
        Entry(id = "resetSettings", kind = Kind.PREFERENCE, section = "maintenance", titleRes = R.string.reset_settings, summaryRes = R.string.reset_settings_warning, groupTitleRes = R.string.settings_section_storage_reset, keywords = kw("resetSettings")),
    )

    private val coreActions = listOf(
        Entry(id = "hotUpdateModuleStatus", kind = Kind.CORE_ACTION, section = "core",
            titleRes = R.string.core_module_status, groupTitleRes = R.string.core_module_status,
            keywords = kw("hotUpdateModuleStatus")),
        Entry(id = "healthCheckMode", kind = Kind.CORE_ACTION, section = "core",
            titleRes = R.string.health_check_title, groupTitleRes = R.string.health_check_title,
            keywords = kw("healthCheckMode")),
        Entry(id = "healthCheckFailoverNow", kind = Kind.CORE_ACTION, section = "core",
            titleRes = R.string.home_failover, groupTitleRes = R.string.health_check_title,
            keywords = kw("healthCheckFailoverNow")),
        Entry(id = "moduleRestartCore", kind = Kind.CORE_ACTION, section = "core",
            titleRes = R.string.restart_core_title, groupTitleRes = R.string.core_module_actions,
            keywords = kw("moduleRestartCore")),
        Entry(id = "moduleConfigRollback", kind = Kind.CORE_ACTION, section = "core",
            titleRes = R.string.config_rollback_title, groupTitleRes = R.string.core_module_actions,
            keywords = kw("moduleConfigRollback")),
        Entry(id = "exportDiagnostics", kind = Kind.CORE_ACTION, section = "core",
            titleRes = R.string.export_diagnostics, groupTitleRes = R.string.core_module_actions,
            keywords = kw("exportDiagnostics")),
    )
}
