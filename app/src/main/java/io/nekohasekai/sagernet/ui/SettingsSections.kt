package io.nekohasekai.sagernet.ui

import androidx.annotation.StringRes
import io.nekohasekai.sagernet.R

/** Each XML leaf has exactly one owner. Group and key order are display order. */
internal object SettingsSections {
    data class Group(
        val keys: List<String>,
        @StringRes val title: Int? = null,
        val requiresCore: Boolean = false,
    )

    val sectionKeys = mapOf(
        "root" to listOf(
            Group(listOf(
                "connectionTestURL", "udpProbeServer", "ipv6Mode", "isAutoConnect",
                "strictRoute", "mtu", "disableMixedInbound", "mixedPort", "mixedAuthConfig", "lanSharing",
                // Keep both original controls independent until review decides their future UI.
                "bypassLan", "bypassLanInCore",
            )),
            Group(listOf("logLevel", "globalCustomConfig", "clearCache", "resetSettings"), R.string.settings_section_maintenance),
        ),
        "dns" to listOf(Group(listOf(
            "remoteDns", "domain_strategy_for_remote", "directDns", "domain_strategy_for_direct",
            "domain_strategy_for_server", "enableDnsRouting", "enableFakeDns", "dnsHosts",
        ))),
        "network" to listOf(
            Group(listOf(
                "trafficSniffing", "blockQuic", "resolveDestination", "dualNetworkAcceleration", "concurrentDial",
                "enableTLSFragment", "fragmentInterval", "fragmentLength",
            ), R.string.minimal_network),
            Group(listOf("smartAutoStopEnabled", "networkRules", "smartAutoStopPermission"), R.string.settings_section_network_rules),
            Group(listOf(
                "sharedInterceptionEnabled", "sharedInterceptionInterfaces", "sharedInterceptionDataPlane",
                "sharedInterceptionDefaultInterface", "sharedInterceptionUdpTimeout", "sharedInterceptionIncludeCidr",
                "sharedInterceptionExcludeCidr", "sharedInterceptionIncludeMac", "sharedInterceptionExcludeMac",
            ), R.string.settings_section_shared_interception),
            Group(listOf("rulesProvider", "rulesGeositeUrl", "rulesGeoipUrl", "rulesUpdateInterval"), R.string.settings_section_rule_sets),
            Group(listOf(
                "defaultSubscriptionUserAgent", "subscriptionConnectionPolicy", "appTLSVersion", "globalAllowInsecure",
                "allowInsecureOnRequest",
            ), R.string.settings_section_security_subscription),
            Group(listOf("speedTestMode", "speedTestTimeoutMs", "simpleDownloadURL"), requiresCore = true),
        ),
        "appearance" to listOf(Group(listOf(
            "nightTheme", "appLanguage", "profileCardStyle", "profileTrafficStatistics",
            "showLandingIp", "alwaysShowAddress", "show_subscription_info_card", "hapticFeedback", "confirmProfileDelete",
        ))),
    )

    // Old restored navigation (including the removed page) lands on Connection & Core.
    fun resolve(section: String?): String = sectionKeys.keys.firstOrNull { it == section } ?: "root"
}
