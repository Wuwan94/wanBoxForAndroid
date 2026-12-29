package io.nekohasekai.sagernet

import io.nekohasekai.sagernet.database.BackupRestore
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.database.ProxyEntity
import io.nekohasekai.sagernet.database.SagerDatabase
import io.nekohasekai.sagernet.database.preference.PublicDatabase
import io.nekohasekai.sagernet.fmt.buildConfig
import io.nekohasekai.sagernet.fmt.socks.SOCKSBean
import org.json.JSONObject
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** 复审 P2-1：旧存量带端口明文 HTTP DNS 不得生成含 scheme 的非法 udp server，按角色回退默认 DoH。 */
class DnsPlainHttpLegacyConfigTest {
    @Test fun legacyPlainHttpDnsNeverBecomesInvalidUdpServer() {
        val settings = PublicDatabase.kvPairDao.all()
        val rules = SagerDatabase.rulesDao.allRules()
        val bean = SOCKSBean().apply {
            initializeDefaultValues()
            name = "dns-fixture"
            serverAddress = "192.0.2.9"
            serverPort = 1080
        }
        val proxy = ProxyEntity(id = 98001, groupId = 98002).putBean(bean)
        try {
            BackupRestore.apply(BackupRestore.Plan(null, null, emptyList(), emptyList()), false, true, true)
            DataStore.serviceMode = Key.MODE_ROOT
            DataStore.directDns = "http://127.0.0.1:8053/dns-query"
            DataStore.remoteDns = "http://[::1]:8053/dns-query"
            val config = JSONObject(buildConfig(proxy, forExport = true).config)
            val servers = config.getJSONObject("dns").getJSONArray("servers")
            var direct = ""
            var remote = ""
            for (i in 0 until servers.length()) {
                val server = servers.getJSONObject(i)
                if (server.has("server")) {
                    assertFalse("DNS server must not contain a scheme: $server", server.getString("server").contains("://"))
                }
                when (server.optString("tag")) {
                    "dns-direct" -> direct = server.toString()
                    "dns-remote" -> remote = server.toString()
                }
            }
            assertTrue(direct, direct.contains("\"type\":\"https\"") && direct.contains("223.5.5.5"))
            assertTrue(remote, remote.contains("\"type\":\"https\"") && remote.contains("8.8.8.8"))
        } finally {
            BackupRestore.apply(BackupRestore.Plan(null, null, rules, settings), false, true, true)
        }
    }

    /**
     * 复审 P2（端到端）：存量带凭据的 direct / remote DNS 让真实 buildConfig 失败关闭，
     * 异常消息只含脱敏地址；不生成丢失认证的 DoH，也不回退 8.8.8.8 / 223.5.5.5 / local。凭据为合成值。
     */
    @Test fun credentialedLegacyDnsFailsClosedWithARedactedMessage() {
        val settings = PublicDatabase.kvPairDao.all()
        val rules = SagerDatabase.rulesDao.allRules()
        val bean = SOCKSBean().apply {
            initializeDefaultValues()
            name = "dns-cred-fixture"
            serverAddress = "192.0.2.9"
            serverPort = 1080
        }
        val proxy = ProxyEntity(id = 98003, groupId = 98004).putBean(bean)
        val secrets = listOf("synthUser", "synthPass7Q", "synthQueryTok")
        try {
            BackupRestore.apply(BackupRestore.Plan(null, null, emptyList(), emptyList()), false, true, true)
            DataStore.serviceMode = Key.MODE_ROOT
            listOf(
                Triple("http://synthUser:synthPass7Q@dns.example/dns-query", "https://223.5.5.5/dns-query", "remote DNS"),
                Triple("https://223.5.5.5/dns-query", "http://synthUser:synthPass7Q@[2001:db8::53]/dns-query?t=synthQueryTok", "remote DNS"),
                Triple("http://synthUser:synthPass7Q@127.0.0.1:8053/dns-query", "https://dns.google/dns-query", "direct DNS"),
            ).forEach { (direct, remote, label) ->
                DataStore.directDns = direct
                DataStore.remoteDns = remote
                val message = try {
                    val config = buildConfig(proxy, forExport = true).config
                    fail("buildConfig must refuse credentialed DNS ($label) instead of producing: $config")
                    return
                } catch (e: IllegalArgumentException) {
                    // UnsupportedDnsCredentialsException 是 internal 类；release 插桩跨 APK 运行时
                    // 可能被 R8 改名，故按其公开父类捕获并用消息内容识别。
                    e.message.orEmpty()
                }
                val expectedLabel = if (direct.contains("@")) "direct DNS" else "remote DNS"
                assertTrue(message, message.contains("username or password"))
                assertTrue(message, message.contains(expectedLabel))
                secrets.forEach { assertFalse("'$it' leaked: $message", message.contains(it)) }
            }
        } finally {
            BackupRestore.apply(BackupRestore.Plan(null, null, rules, settings), false, true, true)
        }
    }
}
