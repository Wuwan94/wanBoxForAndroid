package io.nekohasekai.sagernet.ui

import androidx.annotation.StringRes
import io.nekohasekai.sagernet.R

/** Each XML leaf has exactly one owner. Group and key order are display order. */
internal object SettingsSections {
    data class Group(
        val keys: List<String>,
        @StringRes val title: Int? = null,
        val requiresCore: Boolean = false,
        /** true -> 运行时用 ExpandablePreferenceCategory（默认收起，展开状态由其静态 map 记住）。 */
        val collapsedByDefault: Boolean = false,
        /** 折叠组/分组稳定 key；缺省用 section + groupIndex 生成。 */
        val categoryKey: String? = null,
    )

    val sectionKeys = mapOf(
        "connection" to listOf(
            Group(
                listOf("disableMixedInbound", "mixedPort", "mixedAuthConfig"),
                R.string.settings_section_proxy_inbound,
            ),
            Group(
                listOf("lanSharing", "bypassLan", "bypassLanInCore"),
                R.string.settings_section_lan_sharing,
            ),
            Group(
                listOf("strictRoute", "ipv6Mode", "mtu"),
                R.string.settings_section_route_network,
            ),
            Group(listOf("isAutoConnect"), R.string.settings_section_startup),
        ),
        // 核心与模块页没有 XML 静态 key，三组动态行由 addCoreSection() 挂载。
        "core" to emptyList<Group>(),
        "dns" to listOf(
            Group(listOf("remoteDns", "directDns"), R.string.settings_section_dns_upstream),
            Group(
                listOf(
                    "domain_strategy_for_remote", "domain_strategy_for_direct",
                    "domain_strategy_for_server",
                ),
                R.string.settings_section_dns_policy,
            ),
            Group(
                listOf("enableDnsRouting", "enableFakeDns", "dnsHosts"),
                R.string.settings_section_dns_resolution,
            ),
        ),
        "network" to listOf(
            Group(
                listOf(
                    "trafficSniffing", "blockQuic", "resolveDestination",
                    "dualNetworkAcceleration", "concurrentDial",
                ),
                R.string.settings_section_probe_acceleration,
            ),
            Group(
                listOf("smartAutoStopEnabled", "networkRules", "smartAutoStopPermission"),
                R.string.settings_section_network_rules,
            ),
            Group(
                listOf("enableTLSFragment", "fragmentLength", "fragmentInterval"),
                R.string.fragment_settings,
                collapsedByDefault = true,
                categoryKey = "categoryFragment",
            ),
            Group(
                listOf(
                    "sharedInterceptionEnabled", "sharedInterceptionInterfaces",
                    "sharedInterceptionDataPlane", "sharedInterceptionDefaultInterface",
                    "sharedInterceptionUdpTimeout", "sharedInterceptionIncludeCidr",
                    "sharedInterceptionExcludeCidr", "sharedInterceptionIncludeMac",
                    "sharedInterceptionExcludeMac",
                ),
                R.string.settings_section_shared_interception,
                collapsedByDefault = true,
                categoryKey = "categorySharedInterception",
            ),
        ),
        "security" to listOf(
            Group(
                listOf("rulesProvider", "rulesGeositeUrl", "rulesGeoipUrl", "rulesUpdateInterval"),
                R.string.settings_section_rule_sets,
            ),
            Group(
                listOf("subscriptionConnectionPolicy", "defaultSubscriptionUserAgent"),
                R.string.settings_section_subscription,
            ),
            Group(
                listOf("globalAllowInsecure", "allowInsecureOnRequest", "appTLSVersion"),
                R.string.settings_section_tls_security,
                collapsedByDefault = true,
                categoryKey = "categoryTlsSecurity",
            ),
        ),
        "testing" to listOf(
            Group(
                listOf("connectionTestURL", "udpProbeServer"),
                R.string.settings_section_testing_endpoints,
            ),
            // 瘦管理器与完整版都显示：测速改走 Root 短生命周期测试会话，不再依赖内嵌核心。
            Group(
                listOf("speedTestMode", "speedTestTimeoutMs", "simpleDownloadURL"),
                R.string.settings_section_speed_test,
            ),
        ),
        "appearance" to listOf(
            // 组内第一项是代码插入的 minimalThemePicker（order = -1）。
            Group(listOf("nightTheme", "appLanguage"), R.string.settings_section_appearance_base),
            Group(
                listOf(
                    "profileCardStyle", "profileTrafficStatistics", "showLandingIp",
                    "alwaysShowAddress", "show_subscription_info_card",
                ),
                R.string.settings_section_appearance_cards,
            ),
            Group(
                listOf("hapticFeedback", "confirmProfileDelete"),
                R.string.settings_section_appearance_interaction,
            ),
        ),
        "maintenance" to listOf(
            Group(listOf("logLevel"), R.string.settings_section_logging),
            Group(
                listOf("globalCustomConfig"),
                R.string.settings_section_advanced_config,
                collapsedByDefault = true,
                categoryKey = "categoryAdvancedConfig",
            ),
            Group(listOf("clearCache", "resetSettings"), R.string.settings_section_storage_reset),
        ),
    )

    // Old restored navigation (root / advanced 与未知 section) lands on Connection & proxy.
    fun resolve(section: String?): String = sectionKeys.keys.firstOrNull { it == section } ?: "connection"
}
