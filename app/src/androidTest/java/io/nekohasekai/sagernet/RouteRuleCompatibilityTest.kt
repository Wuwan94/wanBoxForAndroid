// @author 雾晚
package io.nekohasekai.sagernet

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.platform.app.InstrumentationRegistry
import io.nekohasekai.sagernet.database.*
import io.nekohasekai.sagernet.route.RouteRuleEditor
import libcore.Libcore
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class RouteRuleCompatibilityTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    @get:Rule val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(),
        SagerDatabase::class.java.canonicalName!!, FrameworkSQLiteOpenHelperFactory())
    @Test fun oldRulesSurviveHistoricalMigrationWithEveryColumn() {
        val name = "route-rule-v9-upgrade"
        helper.createDatabase(name, 9).apply {
            execSQL("INSERT INTO rules (id,name,config,userOrder,enabled,domains,ip,port,sourcePort,network,source,protocol,ruleset,outbound,packages) VALUES (81,'old','{\"future_match\":7}',37,1,'domain:example.com','192.0.2.0/24','443','1000:2000','tcp','10.0.0.0/8','tls','',-1,'com.example.app')")
            close()
        }
        // N6 / UI 重设计：测试侧 builder 也要带上 MIGRATION_10_11、MIGRATION_11_12，否则 9→12 的链在 10/11 处断开。
        val db = Room.databaseBuilder(context, SagerDatabase::class.java, name).addMigrations(SagerDatabase.MIGRATION_9_10, SagerDatabase.MIGRATION_10_11, SagerDatabase.MIGRATION_11_12).build()
        try {
            val rule = db.rulesDao().getById(81)!!
            assertEquals(12, db.openHelper.writableDatabase.version)
            assertEquals(81L, rule.id); assertEquals(37L, rule.userOrder); assertTrue(rule.enabled)
            assertEquals(-1L, rule.outbound); assertEquals("domain:example.com", rule.domains)
            assertEquals("192.0.2.0/24", rule.ip); assertEquals("443", rule.port)
            assertEquals("1000:2000", rule.sourcePort); assertEquals("tcp", rule.network)
            assertEquals("10.0.0.0/8", rule.source); assertEquals("tls", rule.protocol)
            assertEquals(setOf("com.example.app"), rule.packages); assertEquals("{\"future_match\":7}", rule.config)
            // N6 迁移只给 rules 表加可空列，旧行升级后 policyGroupId 应为 NULL（不指向任何策略组）。
            assertNull(rule.policyGroupId)
        } finally { db.close() }
    }
    @Test fun legacyParcelAndNewAdvancedBackupRoundTripWithoutChangingFormat() {
        for (config in listOf("", "{\"domain_regex\":[\"a{1,3}\\\\.example\"],\"invert\":true,\"future_match\":7}")) {
            val old = RuleEntity(id = 82, userOrder = 9, enabled = true, outbound = -1,
                packages = setOf("com.example.app"), config = config, name = "kept")
            val parcel = android.os.Parcel.obtain()
            val encoded = try { old.writeToParcel(parcel, 0); android.util.Base64.encodeToString(parcel.marshall(), android.util.Base64.NO_WRAP) }
                finally { parcel.recycle() }
            val parsed = BackupRestore.parse(JSONObject().put("version", 1).put("rules", JSONArray().put(encoded))).rules!!.single()
            assertEquals(old, parsed)
        }
    }
    @Test fun realPinnedCoreChecksActionsAndRejectsRe2AndSchemaErrorsWithoutStartingService() {
        // The shipping manager has no JNI; this test runs in the explicit diagnostic CI lane.
        org.junit.Assume.assumeTrue("pinned JNI core is tested separately", BuildConfig.WITH_CORE)
        for (config in listOf("", "{\"action\":\"reject\",\"method\":\"reply\",\"no_drop\":true}",
            "{\"action\":\"sniff\",\"sniffer\":[\"tls\",\"http\"]}", "{\"action\":\"resolve\",\"strategy\":\"ipv4_only\"}",
            "{\"action\":\"route-options\",\"override_port\":443}", "{\"action\":\"hijack-dns\"}",
            "{\"action\":\"route\",\"outbound\":{\"tag\":\"proxy\"}}",
            "{\"domain_regex\":[\"a{1,3}\\\\.example\"]}", "{\"ip_version\":6,\"source_ip_is_private\":true}")) {
            val box = Libcore.newTestSingBoxInstance(RouteRuleEditor.validationConfig(RuleEntity(domains = "example.com", config = config)), null)
            box.close()
        }
        for (config in listOf("{\"domain_regex\":[\"(?<=a)b\"]}", "{\"action\":\"reject\",\"method\":\"drop\",\"no_drop\":true}",
            "{\"action\":\"sniff\",\"override_destination\":true}", "{\"unknown_match_field\":true}",
            "{\"action\":\"route\",\"outbound\":{}}")) {
            try {
                Libcore.newTestSingBoxInstance(RouteRuleEditor.validationConfig(RuleEntity(domains = "example.com", config = config)), null).close()
                fail("Core accepted $config")
            } catch (_: Exception) {}
        }
    }
    @Test fun realGeneratorKeepsOrderTargetsAndFieldsInVpnAndRootTun() {
        val previousRules = SagerDatabase.rulesDao.allRules()
        val previousSettings = io.nekohasekai.sagernet.database.preference.PublicDatabase.kvPairDao.all()
        val previousMode = DataStore.serviceMode
        val previousGlobal = DataStore.globalMode
        val previousDashboardMode = DataStore.dashboardMode
        val bean = io.nekohasekai.sagernet.fmt.socks.SOCKSBean().apply {
            initializeDefaultValues(); serverAddress = "192.0.2.1"; serverPort = 1080
        }
        val proxy = ProxyEntity(id = 99001, groupId = 99002).putBean(bean)
        var selectedTargetId = 0L
        var rules = listOf(
            RuleEntity(id = 901, userOrder = 1, enabled = true, domains = "full:first.route.invalid", outbound = -1),
            RuleEntity(id = 902, userOrder = 2, enabled = true, domains = "full:second.route.invalid", config = "{\"action\":\"sniff\",\"sniffer\":[\"tls\"]}"),
            RuleEntity(id = 903, userOrder = 3, enabled = true, ip = "192.0.2.0/24", config = "{\"action\":\"reject\",\"method\":\"reply\"}"),
            RuleEntity(id = 904, userOrder = 4, enabled = true, packages = setOf(context.packageName), outbound = -1),
            RuleEntity(id = 905, userOrder = 5, enabled = true, ruleset = "rssite:https://example.com/rules.srs"),
            RuleEntity(id = 906, userOrder = 6, enabled = true, domains = "full:disabled.route.invalid", outbound = -1).apply { enabled = false },
        )
        try {
            val targetBean = io.nekohasekai.sagernet.fmt.socks.SOCKSBean().apply {
                initializeDefaultValues(); serverAddress = "192.0.2.2"; serverPort = 1081
            }
            selectedTargetId = SagerDatabase.proxyDao.addProxy(ProxyEntity(groupId = 99002).putBean(targetBean))
            rules = rules + RuleEntity(id = 907, userOrder = 7, enabled = true,
                packages = setOf(InstrumentationRegistry.getInstrumentation().context.packageName), outbound = selectedTargetId)
            BackupRestore.apply(BackupRestore.Plan(null, null, rules, null), false, true, false)
            DataStore.globalMode = false
            for (mode in listOf("vpn", Key.MODE_ROOT)) for (fakeDns in listOf(false, true)) {
                DataStore.enableFakeDns = fakeDns
                DataStore.serviceMode = mode
                val root = JSONObject(io.nekohasekai.sagernet.fmt.buildConfig(proxy).config)
                // @author 雾晚: inspect real generator output in both TUN modes, never a hand-built template.
                val inbounds = root.getJSONArray("inbounds")
                val tun = (0 until inbounds.length()).map { inbounds.getJSONObject(it) }
                    .single { it.optString("type") == "tun" }
                assertFalse("Deprecated GSO generated in $mode", tun.has("gso"))
                assertFalse("Deprecated stack generated in $mode", tun.has("stack"))
                assertEquals(DataStore.mtu, tun.getInt("mtu"))
                assertTrue(tun.getJSONArray("address").length() > 0)
                assertEquals("tun-in", tun.getString("tag"))
                val generated = root.getJSONObject("route").getJSONArray("rules")
                val list = (0 until generated.length()).map { generated.getJSONObject(it) }
                val first = list.indexOfFirst { it.optJSONArray("domain")?.toString()?.contains("first.route.invalid") == true }
                val second = list.indexOfFirst { it.optJSONArray("domain")?.toString()?.contains("second.route.invalid") == true }
                assertTrue(first >= 0); assertTrue(second > first)
                assertEquals("bypass", list[first].getString("outbound"))
                assertEquals("sniff", list[second].getString("action")); assertFalse(list[second].has("outbound"))
                val rejected = list.first { it.optString("method") == "reply" }
                assertEquals("reject", rejected.getString("action")); assertFalse(rejected.has("outbound"))
                // PR-3 按上游 OwnBox 六分拆生成：uid 与 package 各成一条扁平子规则，
                // 路由规则列表本身即 OR，不再由 AppRouteIdentity 包成单条 logical OR；
                // 两条子规则仍须同目标、且 uid 子规则在 package 子规则之前（上游顺序）。
                fun stringValues(obj: JSONObject, field: String): List<String> {
                    val arr = obj.optJSONArray(field) ?: return emptyList()
                    return (0 until arr.length()).map { arr.optString(it) }
                }
                val appUidRule = list.first {
                    (it.optJSONArray("user_id")?.length() ?: 0) > 0 && !it.has("package_name") &&
                        !it.has("inbound") && it.optString("outbound") == "bypass"
                }
                val appPackageRule = list.first {
                    stringValues(it, "package_name").contains(context.packageName)
                }
                assertTrue(list.indexOf(appUidRule) < list.indexOf(appPackageRule))
                assertEquals("bypass", appPackageRule.getString("outbound"))
                assertFalse(appPackageRule.has("user_id"))
                val selectedRule = list.first {
                    stringValues(it, "package_name").contains(
                        InstrumentationRegistry.getInstrumentation().context.packageName)
                }
                val chosenTag = selectedRule.getString("outbound")
                val generatedOutbounds = root.getJSONArray("outbounds")
                val chosen = (0 until generatedOutbounds.length()).map { generatedOutbounds.getJSONObject(it) }
                    .first { it.optString("tag") == chosenTag }
                assertEquals("192.0.2.2", chosen.getString("server"))
                assertEquals(1081, chosen.getInt("server_port"))
                val dnsRules = root.getJSONObject("dns").getJSONArray("rules")
                // DNS 侧同理分拆：package 子规则与 uid 子规则各自扁平生成、只带同一 server。
                val expectedDnsServer = if (fakeDns) "dns-fake" else "dns-remote"
                val dnsRuleList = (0 until dnsRules.length()).map { dnsRules.getJSONObject(it) }
                val selectedDns = dnsRuleList.first {
                    stringValues(it, "package_name").contains(
                        InstrumentationRegistry.getInstrumentation().context.packageName)
                }
                assertEquals(expectedDnsServer, selectedDns.getString("server"))
                assertTrue(dnsRuleList.any {
                    (it.optJSONArray("user_id")?.length() ?: 0) > 0 && !it.has("package_name") &&
                        it.optString("server") == expectedDnsServer
                })
                assertTrue(list.none { it.toString().contains("disabled.route.invalid") })
                // @author 雾晚: compare decoded URL values; Android JSONObject escapes slashes.
                val generatedSets = root.getJSONObject("route").getJSONArray("rule_set")
                assertTrue("Remote rule-set URL missing in $mode", (0 until generatedSets.length()).any {
                    generatedSets.getJSONObject(it).optString("url") == "https://example.com/rules.srs"
                })
                assertTrue(list.none { it.has("override_destination") || it.has("reject_method") })
                assertEquals(rules, SagerDatabase.rulesDao.allRules())
            }
            // @author 雾晚: 运行时 (!forExport) 无论 legacy globalMode 为何值，
            // 均保留完整用户规则，并按安全规则 -> clash_mode 动态条件 -> 用户规则的优先级组织；
            // 仅在明确导出 (forExport=true) 且 legacy globalMode=true 时执行旧版硬截断契约。
            DataStore.globalMode = true
            for (dMode in listOf(0, 1, 2)) {
                DataStore.dashboardMode = dMode
                val runtimeRoot = JSONObject(io.nekohasekai.sagernet.fmt.buildConfig(proxy, forTest = false, forExport = false).config)
                val exp = runtimeRoot.optJSONObject("experimental")?.optJSONObject("clash_api")
                val expectedDefaultMode = when (dMode) {
                    1 -> "global"
                    2 -> "direct"
                    else -> "rule"
                }
                assertEquals("Runtime default_mode must map to dashboardMode", expectedDefaultMode, exp?.optString("default_mode"))

                val runtimeRules = runtimeRoot.getJSONObject("route").getJSONArray("rules")
                val ruleList = (0 until runtimeRules.length()).map { runtimeRules.getJSONObject(it) }
                val firstUserIdx = ruleList.indexOfFirst { it.optJSONArray("domain")?.toString()?.contains("first.route.invalid") == true }
                val secondUserIdx = ruleList.indexOfFirst { it.optJSONArray("domain")?.toString()?.contains("second.route.invalid") == true }
                val globalModeIdx = ruleList.indexOfFirst { it.optString("clash_mode") == "global" }
                val directModeIdx = ruleList.indexOfFirst { it.optString("clash_mode") == "direct" }

                assertTrue("Runtime must retain first user rule when globalMode is set", firstUserIdx >= 0)
                assertTrue("Runtime must retain second user rule when globalMode is set", secondUserIdx >= 0)
                assertTrue("Runtime must contain clash_mode=global rule", globalModeIdx >= 0)
                assertTrue("Runtime must contain clash_mode=direct rule", directModeIdx >= 0)
                assertEquals("proxy", ruleList[globalModeIdx].getString("outbound"))
                assertEquals("direct", ruleList[directModeIdx].getString("outbound"))

                // 优先级断言：clash_mode 条件必须位于显式用户规则之前
                assertTrue("clash_mode=global must precede first user rule", globalModeIdx < firstUserIdx)
                assertTrue("clash_mode=direct must precede first user rule", directModeIdx < firstUserIdx)
                assertTrue("clash_mode=global must precede second user rule", globalModeIdx < secondUserIdx)
                assertTrue("clash_mode=direct must precede second user rule", directModeIdx < secondUserIdx)
            }

            // 验证 forExport 契约：legacy globalMode=true 维持历史硬截断；globalMode=false 完整保留
            val exportGlobalConfig = io.nekohasekai.sagernet.fmt.buildConfig(proxy, forTest = false, forExport = true).config
            assertFalse("Legacy export globalMode must exclude first user rule", exportGlobalConfig.contains("first.route.invalid"))
            assertFalse("Legacy export globalMode must exclude second user rule", exportGlobalConfig.contains("second.route.invalid"))

            DataStore.globalMode = false
            val exportNormalConfig = io.nekohasekai.sagernet.fmt.buildConfig(proxy, forTest = false, forExport = true).config
            assertTrue("Export with globalMode=false must keep first user rule", exportNormalConfig.contains("first.route.invalid"))
            assertTrue("Export with globalMode=false must keep second user rule", exportNormalConfig.contains("second.route.invalid"))
        } finally {
            if (selectedTargetId > 0) SagerDatabase.proxyDao.deleteById(selectedTargetId)
            DataStore.serviceMode = previousMode; DataStore.globalMode = previousGlobal
            DataStore.dashboardMode = previousDashboardMode
            BackupRestore.apply(BackupRestore.Plan(null, null, previousRules, previousSettings), false, true, true)
        }
    }
}
