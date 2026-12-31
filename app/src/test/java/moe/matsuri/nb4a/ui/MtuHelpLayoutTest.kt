// @author 雾晚
package moe.matsuri.nb4a.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * MTU 帮助对话框正文是普通 TextView：居中显示 @string/mtu_help，不依赖 Compose。
 * 用户 2026-12-31 确认移除 Compose 试点，回退到试点前的 View 实现。
 */
class MtuHelpLayoutTest {
    private val androidNs = "http://schemas.android.com/apk/res/android"
    private val layout = File("src/main/res/layout/layout_mtu_help.xml")

    @Test
    fun mtuHelpLayoutIsACenteredTextViewShowingMtuHelp() {
        val factory = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        val root = factory.newDocumentBuilder().parse(layout).documentElement
        assertEquals("TextView", root.tagName)
        assertEquals("@string/mtu_help", root.getAttributeNS(androidNs, "text"))
        assertEquals("center", root.getAttributeNS(androidNs, "textAlignment"))
        assertEquals("match_parent", root.getAttributeNS(androidNs, "layout_width"))
        assertEquals(0, root.childNodes.let { nodes ->
            (0 until nodes.length).count { nodes.item(it).nodeType == org.w3c.dom.Node.ELEMENT_NODE }
        })
    }

    @Test
    fun mtuPreferenceStillUsesTheHelpLayoutWithoutCompose() {
        assertFalse(layout.readText().contains("ComposeView"))
        val preference = File("src/main/java/moe/matsuri/nb4a/ui/MTUPreference.kt").readText()
        assertTrue(preference.contains("dialogLayoutResource = R.layout.layout_mtu_help"))
    }
}
