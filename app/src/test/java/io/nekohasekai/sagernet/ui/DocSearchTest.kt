// @author 雾晚
package io.nekohasekai.sagernet.ui

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/** @author 雾晚 */
class DocSearchTest {
    @Test fun addedTopicsAreLocalizedUniqueAndLinkedToCards() {
        val files = listOf("values", "values-zh-rCN").map { locale ->
            sequenceOf(File("src/main/res/$locale/strings.xml"), File("app/src/main/res/$locale/strings.xml"))
                .first { it.isFile }
        }
        val catalogs = files.map { file ->
            val nodes = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).getElementsByTagName("string")
            (0 until nodes.length).map { nodes.item(it) }.filter {
                it.attributes.getNamedItem("name").nodeValue.startsWith("docs_")
            }.associate { it.attributes.getNamedItem("name").nodeValue to it.textContent }
        }
        assertEquals(catalogs[0].keys, catalogs[1].keys)
        for (catalog in catalogs) {
            val titles = catalog.filterKeys { it.endsWith("_title") }.values
            // Phase 2 §4.7：docs_dashboard_local_* 已随内置 YACD / Clash API 仪表盘文案一并删除（8 -> 7）。
            assertEquals(7, titles.size)
            assertEquals(titles.size, titles.toSet().size)
            assertTrue(catalog.values.all { it.isNotBlank() })
        }
        val source = sequenceOf(File("src/main/java/io/nekohasekai/sagernet/ui/DocsFragment.kt"),
            File("app/src/main/java/io/nekohasekai/sagernet/ui/DocsFragment.kt")).first { it.isFile }.readText()
        catalogs[0].keys.filter { it.endsWith("_title") }.forEach { assertTrue(source.contains("R.string.$it")) }
        assertTrue(source.contains("currentHeader")) // Search preserves category association.
    }
    @Test fun localizedTopicsAndTechnicalAliasesRemainSearchable() {
        assertTrue(DocSearch.matches("  re2 ", "多行规则", "Go RE2 不支持前后查找"))
        assertTrue(DocSearch.matches("跨手机", "跨手机备份与 WebDAV"))
        assertTrue(DocSearch.matches("yacd", "Clash API", "YACD 9090"))
        assertTrue(DocSearch.matches("", "anything"))
        assertFalse(DocSearch.matches("ICMP", "HTTP handshake"))
    }

    /** Phase 2 §4.7：yacd 网页面板已整体移除，文档与资源不得再出现内置 YACD / Clash API 仪表盘文案。 */
    @Test fun obsoleteDashboardTopicsAreRemoved() {
        val source = sequenceOf(File("src/main/java/io/nekohasekai/sagernet/ui/DocsFragment.kt"),
            File("app/src/main/java/io/nekohasekai/sagernet/ui/DocsFragment.kt")).first { it.isFile }.readText()
        listOf("内置 YACD", "built-in YACD", "docs_dashboard_local", "侧边栏 Sing-box 仪表盘").forEach {
            assertFalse("DocsFragment.kt must not mention $it", source.contains(it))
        }
        listOf("values", "values-zh-rCN").forEach { locale ->
            val file = sequenceOf(File("src/main/res/$locale/strings.xml"),
                File("app/src/main/res/$locale/strings.xml")).first { it.isFile }
            val text = file.readText()
            listOf("内置 YACD", "built-in YACD", "docs_dashboard_local", "dashboard_preset_yacd",
                "enable_clash_api_summary", "dashboard_port_connected", "dashboard_port_disconnected").forEach {
                assertFalse("$locale/strings.xml must not contain $it", text.contains(it))
            }
        }
    }
}
