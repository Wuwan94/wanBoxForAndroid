package io.nekohasekai.sagernet

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class BottomNavigationLabelContractTest {
    @Test
    fun navigationShowsShortLabelsKeepsFullSpokenNamesAndSharesOneMenu() {
        // UI 全面重设计（2026-12-31）：五栏带文字标签（规则升为一级）；底栏与 ≥600dp 导航轨共用同一菜单。
        val expectedTabs = listOf(
            ExpectedTab("nav_dashboard", "tab_dashboard", "Overview", "概览", "ic_minimal_home"),
            ExpectedTab("nav_nodes", "tab_nodes", "Nodes", "节点", "ic_minimal_layers"),
            ExpectedTab("nav_subscriptions", "tab_subscriptions_short", "Subs", "订阅", "ic_minimal_subscription",
                spokenResource = "tab_subscriptions", spoken = "Subscriptions", chineseSpoken = "订阅"),
            ExpectedTab("nav_rules", "tab_rules", "Rules", "规则", "ic_minimal_rules"),
            ExpectedTab("nav_settings", "tab_settings", "Settings", "设置", "ic_minimal_settings"),
        )

        val layout = parseXml("src/main/res/layout/layout_main.xml")
        val bottomNavigationViews = layout.getElementsByTagName(
            "com.google.android.material.bottomnavigation.BottomNavigationView"
        )
        assertEquals(1, bottomNavigationViews.length)
        val rails = layout.getElementsByTagName("com.google.android.material.navigationrail.NavigationRailView")
        assertEquals(1, rails.length)
        listOf(bottomNavigationViews.item(0) as Element, rails.item(0) as Element).forEach { bar ->
            assertEquals("labeled", bar.getAttributeNS(APP_NAMESPACE, "labelVisibilityMode"))
            assertEquals("@menu/bottom_nav_menu", bar.getAttributeNS(APP_NAMESPACE, "menu"))
            // 选中态 = 颜色 + 字重，不只靠颜色。
            assertEquals("@style/TextAppearance.WanBox.NavLabel.Active", bar.getAttributeNS(APP_NAMESPACE, "itemTextAppearanceActive"))
            assertEquals("@style/TextAppearance.WanBox.NavLabel", bar.getAttributeNS(APP_NAMESPACE, "itemTextAppearanceInactive"))
            assertFalse("itemBackground would paint over the M3 active indicator", bar.hasAttributeNS(APP_NAMESPACE, "itemBackground"))
        }

        val menu = parseXml("src/main/res/menu/bottom_nav_menu.xml")
        val menuItems = menu.getElementsByTagName("item")
        val menuItemEntries = (0 until menuItems.length).map { index ->
            val item = menuItems.item(index) as Element
            item.getAttributeNS(ANDROID_NAMESPACE, "id").substringAfterLast('/') to item
        }
        assertEquals(expectedTabs.map { it.itemId }, menuItemEntries.map { it.first })
        val menuItemsById = menuItemEntries.toMap()

        // Phase 3 §P3.3：默认目录改为英文，中文只在 values-zh-rCN。
        val stringsByName = stringMap("src/main/res/values/strings.xml")
        val chineseStringsByName = stringMap("src/main/res/values-zh-rCN/strings.xml")

        expectedTabs.forEach { tab ->
            val menuItem = menuItemsById[tab.itemId]
            assertNotNull("Missing menu item ${tab.itemId}", menuItem)
            assertEquals("@string/${tab.titleResource}", menuItem!!.getAttributeNS(ANDROID_NAMESPACE, "title"))
            assertEquals("@drawable/${tab.iconResource}", menuItem.getAttributeNS(ANDROID_NAMESPACE, "icon"))
            assertEquals(tab.title, stringsByName[tab.titleResource])
            assertEquals(tab.chineseTitle, chineseStringsByName[tab.titleResource])
            if (tab.spokenResource != null) {
                // 标签被缩短时，读屏仍念完整名称。
                assertEquals("@string/${tab.spokenResource}", menuItem.getAttributeNS(ANDROID_NAMESPACE, "contentDescription"))
                assertEquals(tab.spoken, stringsByName[tab.spokenResource])
                assertEquals(tab.chineseSpoken, chineseStringsByName[tab.spokenResource])
            } else {
                assertFalse(menuItem.hasAttributeNS(ANDROID_NAMESPACE, "contentDescription"))
            }
        }
    }

    private fun stringMap(path: String): Map<String, String> {
        val stringResources = parseXml(path).getElementsByTagName("string")
        return (0 until stringResources.length).associate { index ->
            val string = stringResources.item(index) as Element
            string.getAttribute("name") to string.textContent.trim()
        }
    }

    private fun parseXml(path: String) = DocumentBuilderFactory.newInstance().apply {
        isNamespaceAware = true
        setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
    }.newDocumentBuilder().parse(File(path))

    private data class ExpectedTab(
        val itemId: String,
        val titleResource: String,
        val title: String,
        val chineseTitle: String,
        val iconResource: String,
        val spokenResource: String? = null,
        val spoken: String? = null,
        val chineseSpoken: String? = null,
    )

    private companion object {
        const val ANDROID_NAMESPACE = "http://schemas.android.com/apk/res/android"
        const val APP_NAMESPACE = "http://schemas.android.com/apk/res-auto"
    }
}
