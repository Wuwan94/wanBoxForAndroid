// @author 雾晚
package io.nekohasekai.sagernet.ui

import io.nekohasekai.sagernet.R
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Phase 3 §P3.2：设置搜索索引的 JVM 契约。
 *
 * 文本通过注入的 resolve 提供：这里用 R 反射 + values 与 values-zh-rCN 目录下的 strings 解析结果构造中英两个解析器，
 * 因此「中文查得到 / 英文查得到 / 大小写不敏感 / 别名 / 无结果 / 路径」都能在本地跑。
 */
class SettingsSearchIndexTest {

    private val stringIds: Map<String, Int> =
        R.string::class.java.fields.associate { it.name to it.getInt(null) }
    private val idIds: Map<String, Int> =
        R.id::class.java.fields.associate { it.name to it.getInt(null) }

    private fun nameOf(id: Int): String? = stringIds.entries.firstOrNull { it.value == id }?.key

    private fun idOfString(name: String): Int =
        stringIds[name] ?: error("missing R.string.$name")

    private fun stringsOf(dir: String): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        val folder = File("src/main/res/$dir")
        folder.listFiles { f: File -> f.isFile && f.name.endsWith(".xml") }?.forEach { file ->
            Regex("""<string name="([\w.]+)"[^>]*>(.*?)</string>""", RegexOption.DOT_MATCHES_ALL)
                .findAll(file.readText()).forEach { m ->
                    out[m.groupValues[1]] = m.groupValues[2]
                        .replace("&lt;", "<").replace("&gt;", ">")
                        .replace("&quot;", "\"").replace("&apos;", "'")
                        .replace("&amp;", "&")
                }
        }
        return out
    }

    private val english = stringsOf("values")
    private val chinese = stringsOf("values-zh-rCN")

    private val en: (Int) -> String = { id ->
        val name = nameOf(id)
        if (name == null) "" else (english[name] ?: "")
    }
    private val zh: (Int) -> String = { id ->
        val name = nameOf(id)
        if (name == null) "" else (chinese[name] ?: english[name] ?: "")
    }

    private fun ids(query: String, resolve: (Int) -> String) =
        SettingsSearchIndex.search(query, resolve).map { it.id }

    @Test fun indexCoversHomeRowsPreferenceKeysAndCoreActions() {
        val entries = SettingsSearchIndex.entries
        assertEquals(16, entries.count { it.kind == SettingsSearchIndex.Kind.HOME_ROW })
        assertEquals(65, entries.count { it.kind == SettingsSearchIndex.Kind.PREFERENCE })
        assertEquals(6, entries.count { it.kind == SettingsSearchIndex.Kind.CORE_ACTION })
        // id 唯一：同一条设置不能被索引两次。
        assertEquals(entries.size, entries.map { it.id }.toSet().size)
        // 每个 section 标题资源都存在。
        SettingsSearchIndex.sectionTitleRes.forEach { (section, res) ->
            assertTrue("missing title for $section", en(res).isNotBlank())
        }
    }

    @Test fun preferenceEntriesMirrorGlobalPreferencesXml() {
        val xml = File("src/main/res/xml/global_preferences.xml").readText()
        val tagRx = Regex("""(?s)<([A-Za-z_][\w.]*)((?:[^>"']|"[^"]*"|'[^']*')*?)(/?)>""")
        val leaves = LinkedHashMap<String, Pair<String?, String?>>()
        for (m in tagRx.findAll(xml)) {
            val tag = m.groupValues[1]
            val attrs = m.groupValues[2]
            val key = Regex("""app:key="([^"]+)"""").find(attrs)?.groupValues?.get(1) ?: continue
            if (tag.contains("Category") || tag == "PreferenceScreen") continue
            val title = Regex("""(?:app|android):title="@string/([\w.]+)"""").find(attrs)?.groupValues?.get(1)
            val summary = Regex("""(?:app|android):summary="@string/([\w.]+)"""").find(attrs)?.groupValues?.get(1)
            leaves[key] = title to summary
        }
        assertEquals(65, leaves.size)

        val prefs = SettingsSearchIndex.entries.filter { it.kind == SettingsSearchIndex.Kind.PREFERENCE }
        assertEquals(leaves.keys, prefs.map { it.id }.toSet())
        prefs.forEach { entry ->
            val (title, summary) = leaves.getValue(entry.id)
            assertEquals("title drift for ${entry.id}", idOfString(title!!), entry.titleRes)
            assertEquals("summary drift for ${entry.id}", summary?.let { idOfString(it) }, entry.summaryRes)
            // 归属必须与 SettingsSections 的单一 owner 表一致。
            val group = SettingsSections.sectionKeys.getValue(entry.section!!).first { entry.id in it.keys }
            assertEquals("group drift for ${entry.id}", group.title, entry.groupTitleRes)
        }
    }

    @Test fun homeRowsMirrorSettingsHomeLayout() {
        val layout = File("src/main/res/layout/layout_settings_home.xml").readText()
        val layoutIds = Regex("""@\+id/(settings_\w+)""").findAll(layout).map { it.groupValues[1] }.toSet()
        val expected = layoutIds - "settings_version"
        val rows = SettingsSearchIndex.entries.filter { it.kind == SettingsSearchIndex.Kind.HOME_ROW }
        val actual = rows.mapNotNull { it.homeViewId }.map { id ->
            idIds.entries.firstOrNull { it.value == id }?.key ?: error("unknown R.id $id")
        }.toSet()
        assertEquals(16, rows.size)
        assertEquals(expected, actual)
        rows.forEach { row ->
            assertTrue("${row.id} must carry a click target", row.homeTarget != null)
            if (row.homeTarget == SettingsSearchIndex.HomeTarget.SECTION) {
                assertTrue("${row.id} section must exist", row.section in SettingsSearchIndex.sectionTitleRes)
            }
        }
    }

    @Test fun chineseAndEnglishQueriesBothHit() {
        assertTrue("speedTestMode" in ids("测速", zh))
        assertTrue("speedTestMode" in ids("speed test", en))
        assertTrue("speedTestMode" in ids("Speed Test", en))
        // 摘要/分组标题同样参与匹配。
        assertTrue(ids("测速", zh).isNotEmpty())
        assertTrue(ids("分片", zh).contains("enableTLSFragment"))
        assertTrue(ids("fragment", en).contains("enableTLSFragment"))
    }

    @Test fun keySearchIsCaseInsensitive() {
        assertTrue("speedTestMode" in ids("speedTestMode", en))
        assertTrue("speedTestMode" in ids("SPEEDTESTMODE", en))
        assertTrue("speedTestMode" in ids("speedtestmode", zh))
        assertTrue("bypassLan" in ids("BYPASSLAN", en))
    }

    @Test fun aliasesFindSettings() {
        assertTrue("mixedPort" in ids("port 端口", zh))
        assertTrue("mixedPort" in ids("port", en))
        assertTrue("enableFakeDns" in ids("fakedns", en))
        assertTrue("blockQuic" in ids("quic", en))
        assertTrue("udpProbeServer" in ids("udp 回显", zh))
        assertTrue("sharedInterceptionEnabled" in ids("ebpf", en))
        assertTrue("networkRules" in ids("按网络规则", zh))
        assertTrue("logLevel" in ids("logcat", en))
        assertTrue("isAutoConnect" in ids("开机自启", zh))
        assertTrue("moduleRestartCore" in ids("重启核心", zh))
        assertTrue("home:settings_traffic" in ids("流量", zh))
    }

    @Test fun emptyAndUnknownQueriesReturnNothing() {
        assertTrue(SettingsSearchIndex.search("", en).isEmpty())
        assertTrue(SettingsSearchIndex.search("   ", zh).isEmpty())
        assertTrue(SettingsSearchIndex.search("zzz-not-a-setting", en).isEmpty())
        // 首页行不拿 view id 参与匹配，避免搜 "settings" 命中全部 16 行。
        assertTrue(SettingsSearchIndex.search("settings_", en).none { it.kind == SettingsSearchIndex.Kind.HOME_ROW })
    }

    @Test fun pathsShowSectionAndGroup() {
        val entry = SettingsSearchIndex.entries.first { it.id == "strictRoute" }
        val expected = zh(idOfString("minimal_connection")) +
            SettingsSearchIndex.PATH_SEPARATOR + zh(idOfString("settings_section_route_network"))
        assertEquals(expected, entry.path(zh))
        assertTrue(entry.path(en).contains(SettingsSearchIndex.PATH_SEPARATOR))

        val home = SettingsSearchIndex.entries.first { it.id == "home:settings_logs" }
        assertEquals(zh(idOfString("settings_group_system")), home.path(zh))
        assertFalse(home.path(zh).contains(SettingsSearchIndex.PATH_SEPARATOR))

        val core = SettingsSearchIndex.entries.first { it.id == "exportDiagnostics" }
        assertEquals(
            zh(idOfString("minimal_core")) + SettingsSearchIndex.PATH_SEPARATOR +
                zh(idOfString("core_module_actions")),
            core.path(zh),
        )
    }

    @Test fun titleHitsRankBeforeKeywordOnlyHits() {
        val hits = SettingsSearchIndex.search("测速", zh)
        assertTrue(hits.isNotEmpty())
        val firstKeywordOnly = hits.indexOfFirst { !it.title(zh).lowercase().contains("测速") }
        val lastTitleHit = hits.indexOfLast { it.title(zh).lowercase().contains("测速") }
        if (firstKeywordOnly >= 0 && lastTitleHit >= 0) {
            assertTrue("title hits must come first", lastTitleHit < firstKeywordOnly)
        }
    }
}
