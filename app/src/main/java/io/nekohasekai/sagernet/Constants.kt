// @author 雾晚
package io.nekohasekai.sagernet
object Key {
    const val DB_PUBLIC = "configuration.db"
    const val DB_PROFILE = "sager_net.db"
    const val PERSIST_ACROSS_REBOOT = "isAutoConnect"
    const val CLEAR_CACHE = "clearCache"
    const val APP_EXPERT = "isExpert"
    const val APP_THEME = "appTheme"
    const val USE_SYSTEM_THEME = "useSystemTheme"
    const val NIGHT_THEME = "nightTheme"
    const val APP_LANGUAGE = "appLanguage"
    const val SERVICE_MODE = "serviceMode"
    const val MODE_ROOT = "root"
    const val SMART_AUTO_STOP_ENABLED = "smartAutoStopEnabled"
    const val SMART_AUTO_STOP_RULES = "smartAutoStopRules"
    // B6（N3）：统一按网络规则表 JSON（见 bg.NetworkRules；开关复用 SMART_AUTO_STOP_ENABLED）。
    const val NETWORK_RULES = "networkRules"
    // B6（N4）：共享接管开关与配置 JSON（见 bg.SharedInterception）。
    const val SHARED_INTERCEPTION_ENABLED = "sharedInterceptionEnabled"
    const val SHARED_INTERCEPTION_CONFIG = "sharedInterceptionConfig"
    const val SHARED_INTERCEPTION_DEFAULT_INTERFACE = "sharedInterceptionDefaultInterface"
    // B6（N5）：分应用名单新键（<userId>:<package> 行）与无法反查的旧行（只读保留）。
    const val INDIVIDUAL_PER_USER = "individualPerUser"
    const val INDIVIDUAL_UNRESOLVED = "individualUnresolved"
    const val GLOBAL_CUSTOM_CONFIG = "globalCustomConfig"
    const val REMOTE_DNS = "remoteDns"
    const val DIRECT_DNS = "directDns"
    const val ENABLE_DNS_ROUTING = "enableDnsRouting"
    const val ENABLE_FAKEDNS = "enableFakeDns"
    const val IPV6_MODE = "ipv6Mode"
    const val PROXY_APPS = "proxyApps"
    const val BYPASS_MODE = "bypassMode"
    const val DASHBOARD_MODE = "dashboardMode"
    const val INDIVIDUAL = "individual"
    const val METERED_NETWORK = "meteredNetwork"
    const val TRAFFIC_SNIFFING = "trafficSniffing"
    const val BLOCK_QUIC = "blockQuic"
    const val RESOLVE_DESTINATION = "resolveDestination"
    const val BYPASS_LAN = "bypassLan"
    const val BYPASS_LAN_IN_CORE = "bypassLanInCore"
    const val CONCURRENT_DIAL = "concurrentDial" // 留作未来补回并发拨号功能
    const val DUAL_NETWORK_ACCELERATION = "dualNetworkAcceleration"
    const val AUTO_SELECT_LOWEST_LATENCY = "autoSelectLowestLatency"
    const val MIXED_PORT = "mixedPort"
    const val DISABLE_MIXED_INBOUND = "disableMixedInbound"
    const val MIXED_USERNAME = "mixedUsername" // 混合入站认证用户名；留空即不启用认证
    const val MIXED_PASSWORD = "mixedPassword" // 混合入站认证密码
    const val MIXED_AUTH_CONFIG = "mixedAuthConfig" // 设置页「配置身份验证」入口，仅 UI 查找用
    const val ALLOW_ACCESS = "allowAccess"
    const val SPEED_INTERVAL = "speedInterval"
    const val SHOW_DIRECT_SPEED = "showDirectSpeed"
    const val SHOW_LANDING_IP = "showLandingIp"
    const val HTTP_PROXY_BYPASS = "httpProxyBypass"
    const val DNS_HOSTS = "dnsHosts"
    const val STRICT_ROUTE = "strictRoute"
    const val CONNECTION_TEST_URL = "connectionTestURL"
    const val UDP_PROBE_SERVER = "udpProbeServer"
    const val CONNECTION_TEST_CONCURRENT = "connectionTestConcurrent"
    const val CONNECTION_TEST_TIMEOUT = "connectionTestTimeout"
    const val SPEED_TEST_MODE = "speedTestMode"
    const val SPEED_TEST_TIMEOUT_MS = "speedTestTimeoutMs"
    const val SPEED_TEST_SERVER_LIST_URL = "speedTestServerListURL"
    const val SPEED_TEST_FALLBACK_SERVER_LIST_URL = "speedTestFallbackServerListURL"
    const val SIMPLE_DOWNLOAD_URL = "simpleDownloadURL"
    const val NETWORK_CHANGE_RESET_CONNECTIONS = "networkChangeResetConnections"
    const val WAKE_RESET_CONNECTIONS = "wakeResetConnections"
    // preview.17: Wi-Fi 自动策略（参考 NetProxy v8.5.0）
    const val WIFI_POLICY_MODE = "wifiPolicyMode" // 0=关闭, 1=黑名单(WiFi直连), 2=白名单(仅WiFi代理)
    const val WIFI_POLICY_LIST = "wifiPolicyList" // SSID 列表，逗号分隔
    const val MOBILE_DATA_POLICY = "mobileDataPolicy" // 0=跟随全局, 1=强制代理, 2=强制直连
    // preview.17: Root 进程 (UID 0) 独立策略
    const val ROOT_UID_POLICY = "rootUidPolicy" // 0=默认(跟随分应用), 1=接管(代理), 2=绕过(直连)
    // @author 雾晚: explicit keyboard-network compatibility, independent of app allow/bypass lists.
    const val INPUT_METHOD_DIRECT = "inputMethodDirect"
    const val RULES_PROVIDER = "rulesProvider"
    const val LOG_LEVEL = "logLevel"
    const val LOG_BUF_SIZE = "logBufSize"
    const val MTU = "mtu"
    const val ALWAYS_SHOW_ADDRESS = "alwaysShowAddress"
    const val RULES_GEOSITE_URL = "rulesGeositeUrl"
    const val RULES_GEOIP_URL = "rulesGeoipUrl"
    const val RULES_UPDATE_INTERVAL = "rulesUpdateInterval"
    // Protocol Settings
    const val GLOBAL_ALLOW_INSECURE = "globalAllowInsecure"
    const val ACQUIRE_WAKE_LOCK = "acquireWakeLock"
    const val HIDE_FROM_RECENT_APPS = "hideFromRecentApps"
    const val PREVIEW_HINT_DISMISSED_VERSION = "previewHintDismissedVersion"
    const val SHOW_BOTTOM_BAR = "showBottomBar"
    const val CONFIRM_PROFILE_DELETE = "confirmProfileDelete"
    const val GROUP_LAYOUT_MODE = "groupLayoutMode"
    const val NODE_COLUMN_COUNT = "nodeColumnCount"
    const val NODE_NAME_TEXT_SIZE = "nodeNameTextSize"
    const val NODE_CARD_SPACING = "nodeCardSpacing"
    const val NODE_CARD_DENSITY = "nodeCardDensity"
    const val PROFILE_CARD_STYLE = "profileCardStyle"
    const val SHOW_SUBSCRIPTION_INFO_CARD = "show_subscription_info_card"
    const val HAPTIC_FEEDBACK = "hapticFeedback"
    const val SHOW_ALL_GROUPS_TAB = "showAllGroupsTab"
    const val ALL_GROUPS_ORDER = "allGroupsOrder"
    const val ALLOW_INSECURE_ON_REQUEST = "allowInsecureOnRequest"
    // Memory & performance mode: false = extreme low memory (default); true = high perf / high RAM
    const val TUN_IMPLEMENTATION = "tunImplementation"
    const val PROFILE_TRAFFIC_STATISTICS = "profileTrafficStatistics"
    const val PROFILE_DIRTY = "profileDirty"
    const val PROFILE_ID = "profileId"
    const val PROFILE_NAME = "profileName"
    const val PROFILE_GROUP = "profileGroup"
    const val PROFILE_CURRENT = "profileCurrent"
    const val SERVER_ADDRESS = "serverAddress"
    const val SERVER_PORT = "serverPort"
    const val SERVER_USERNAME = "serverUsername"
    const val SERVER_PASSWORD = "serverPassword"
    const val SERVER_METHOD = "serverMethod"
    const val SERVER_PASSWORD1 = "serverPassword1"
    const val PROTOCOL_VERSION = "protocolVersion"
    const val SERVER_PROTOCOL = "serverProtocol"
    const val SERVER_OBFS = "serverObfs"
    const val SERVER_PROTOCOL_PARAM = "serverProtocolParam"
    const val SERVER_OBFS_PARAM = "serverObfsParam"
    const val SERVER_NETWORK = "serverNetwork"
    const val SERVER_HOST = "serverHost"
    const val SERVER_PATH = "serverPath"
    const val SERVER_SNI = "serverSNI"
    const val SERVER_ENCRYPTION = "serverEncryption"
    const val SERVER_ALPN = "serverALPN"
    const val SERVER_CERTIFICATES = "serverCertificates"
    const val SERVER_HYSTERIA_PIN_SHA256 = "serverHysteriaPinSha256"
    const val SERVER_MTU = "serverMTU"
    const val SERVER_CONFIG = "serverConfig"
    const val SERVER_CUSTOM = "serverCustom"
    const val SERVER_CUSTOM_OUTBOUND = "serverCustomOutbound"
    const val SERVER_SECURITY_CATEGORY = "serverSecurityCategory"
    const val SERVER_TLS_CAMOUFLAGE_CATEGORY = "serverTlsCamouflageCategory"
    const val SERVER_ECH_CATEORY = "serverECHCategory"
    const val SERVER_WS_CATEGORY = "serverWsCategory"
    const val SERVER_SS_CATEGORY = "serverSsCategory"
    const val SERVER_HEADERS = "serverHeaders"
    const val SERVER_ALLOW_INSECURE = "serverAllowInsecure"
    const val SERVER_AUTH_TYPE = "serverAuthType"
    const val SERVER_UPLOAD_SPEED = "serverUploadSpeed"
    const val SERVER_DOWNLOAD_SPEED = "serverDownloadSpeed"
    const val SERVER_STREAM_RECEIVE_WINDOW = "serverStreamReceiveWindow"
    const val SERVER_CONNECTION_RECEIVE_WINDOW = "serverConnectionReceiveWindow"
    const val SERVER_DISABLE_MTU_DISCOVERY = "serverDisableMtuDiscovery"
    const val SERVER_HOP_INTERVAL = "hopInterval"
    const val SERVER_PRIVATE_KEY = "serverPrivateKey"
    const val SERVER_INSECURE_CONCURRENCY = "serverInsecureConcurrency"
    const val SERVER_UDP_RELAY_MODE = "serverUDPRelayMode"
    const val SERVER_CONGESTION_CONTROLLER = "serverCongestionController"
    const val SERVER_DISABLE_SNI = "serverDisableSNI"
    const val SERVER_REDUCE_RTT = "serverReduceRTT"
    const val SERVER_USER_ID = "serverUserId"
    const val SERVER_PINNED_CERT_CHAIN_SHA256 = "serverPinnedCertChainSha256"
    const val ROUTE_NAME = "routeName"
    const val ROUTE_DOMAIN = "routeDomain"
    const val ROUTE_IP = "routeIP"
    const val ROUTE_PORT = "routePort"
    const val ROUTE_SOURCE_PORT = "routeSourcePort"
    const val ROUTE_NETWORK = "routeNetwork"
    const val ROUTE_SOURCE = "routeSource"
    const val ROUTE_PROTOCOL = "routeProtocol"
    const val ROUTE_RULESET = "routeRuleset"
    const val ROUTE_OUTBOUND = "routeOutbound"
    const val ROUTE_POLICY_GROUP = "routePolicyGroup"
    const val ROUTE_PACKAGES = "routePackages"
    const val GROUP_NAME = "groupName"
    const val GROUP_TYPE = "groupType"
    const val GROUP_ORDER = "groupOrder"
    const val GROUP_IS_SELECTOR = "groupIsSelector"
    const val GROUP_FRONT_PROXY = "groupFrontProxy"
    const val GROUP_LANDING_PROXY = "groupLandingProxy"
    const val GROUP_SUBSCRIPTION = "groupSubscription"
    const val SUBSCRIPTION_LINK = "subscriptionLink"
    const val SUBSCRIPTION_FORCE_RESOLVE = "subscriptionForceResolve"
    const val SUBSCRIPTION_DEDUPLICATION = "subscriptionDeduplication"
    const val SUBSCRIPTION_UPDATE = "subscriptionUpdate"
    const val SUBSCRIPTION_UPDATE_WHEN_CONNECTED_ONLY = "subscriptionUpdateWhenConnectedOnly"
    const val SUBSCRIPTION_USER_AGENT = "subscriptionUserAgent"
    const val SUBSCRIPTION_LOCK_USER_AGENT = "subscriptionLockUserAgent"
    const val SUBSCRIPTION_CONNECTION_POLICY = "subscriptionConnectionPolicy"
    const val DEFAULT_SUBSCRIPTION_USER_AGENT = "defaultSubscriptionUserAgent"
    const val SUBSCRIPTION_AUTO_UPDATE = "subscriptionAutoUpdate"
    const val SUBSCRIPTION_AUTO_UPDATE_DELAY = "subscriptionAutoUpdateDelay"
    const val SUBSCRIPTION_FILTER_MODE = "subscriptionFilterMode"
    const val SUBSCRIPTION_FILTER_REGEX = "subscriptionFilterRegex"
    const val SUBSCRIPTION_SERVER_DNS = "subscriptionServerDns"
    const val HIDE_UNAVAILABLE_PROFILES = "hideUnavailableProfiles"
    //
    const val APP_TLS_VERSION = "appTLSVersion"
    const val ENABLE_CLASH_API = "enableClashAPI"
    const val ENABLE_TLS_FRAGMENT = "enableTLSFragment"
    const val FRAGMENT_LENGTH = "fragmentLength"
    const val FRAGMENT_INTERVAL = "fragmentInterval"
    const val WEBDAV_SERVER = "webdavServer"
    const val WEBDAV_USERNAME = "webdavUsername"
    const val WEBDAV_PASSWORD = "webdavPassword"
    const val WEBDAV_PATH = "webdavPath"
    const val GLOBAL_MODE = "globalMode"
    const val SMART_MODE = "smartMode"
    const val SMART_ROUTE_COUNTRY = "smartRouteCountry"
    const val ENABLE_CONNECTIONS_MONITOR = "enableConnectionsMonitor"
}
object TunImplementation {
    // preview.17: 仅保留 Sing-Tun 官方原生 TUN，移除 gVisor/System/Mixed 兼容模式
    // 旧值 0/1/2 在 DataStore 读取时自动迁移为 SING_TUN
    const val SING_TUN = 3
    @Deprecated("旧 TUN 模式已移除，仅保留 SING_TUN", ReplaceWith("SING_TUN"))
    const val GVISOR = 0
    @Deprecated("旧 TUN 模式已移除，仅保留 SING_TUN", ReplaceWith("SING_TUN"))
    const val SYSTEM = 1
    @Deprecated("旧 TUN 模式已移除，仅保留 SING_TUN", ReplaceWith("SING_TUN"))
    const val MIXED = 2
}
object IPv6Mode {
    const val DISABLE = 0
    const val ENABLE = 1
    const val PREFER = 2
    const val ONLY = 3
}
object GroupType {
    const val BASIC = 0
    const val SUBSCRIPTION = 1
}
object GroupOrder {
    const val ORIGIN = 0
    const val BY_NAME = 1
    const val BY_DELAY = 2
}
object SubscriptionFilterMode {
    const val DISABLED = 0
    const val INCLUDE = 1
    const val EXCLUDE = 2
}
object Action {
    const val SERVICE = "io.nekohasekai.sagernet.SERVICE"
    const val CLOSE = "io.nekohasekai.sagernet.CLOSE"
    const val RELOAD = "io.nekohasekai.sagernet.RELOAD"
    const val RESTART = "io.nekohasekai.sagernet.RESTART"
    // const val SWITCH_WAKE_LOCK = "io.nekohasekai.sagernet.SWITCH_WAKELOCK"
    val RESET_UPSTREAM_CONNECTIONS = "${BuildConfig.APPLICATION_ID}.RESET_UPSTREAM_CONNECTIONS"
    // @author 雾晚: package-scoped preferences refresh, not a service restart.
    val REFRESH_NOTIFICATION = "${BuildConfig.APPLICATION_ID}.REFRESH_NOTIFICATION"
    val SERVICE_MODE_CHANGED = "${BuildConfig.APPLICATION_ID}.SERVICE_MODE_CHANGED"
}
