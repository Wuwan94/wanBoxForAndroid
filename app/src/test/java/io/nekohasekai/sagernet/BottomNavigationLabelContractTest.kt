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
    fun bottomNavigationHidesVisibleLabelsAndRetainsMenuTitlesAndIcons() {
        val expectedTabs = listOf(
            ExpectedTab("nav_dashboard", "tab_dashboard", "仪表盘", "ic_minimal_home"),
            ExpectedTab("nav_nodes", "tab_nodes", "节点", "ic_minimal_layers"),
            ExpectedTab("nav_subscriptions", "tab_subscriptions", "订阅", "ic_minimal_subscription"),
            ExpectedTab("nav_settings", "tab_settings", "设置", "ic_minimal_settings"),
        )

        val layout = parseXml("src/main/res/layout/layout_main.xml")
        val bottomNavigationViews = layout.getElementsByTagName(
            "com.google.android.material.bottomnavigation.BottomNavigationView"
        )
        assertEquals(1, bottomNavigationViews.length)
        val bottomNavigationView = bottomNavigationViews.item(0) as Element
        assertEquals("unlabeled", bottomNavigationView.getAttributeNS(APP_NAMESPACE, "labelVisibilityMode"))
        // unlabeled 下不再渲染可见文字，文字外观与文字颜色属性均为死配置，不得留在布局里。
        listOf("itemTextAppearanceActive", "itemTextAppearanceInactive", "itemTextColor").forEach { attribute ->
            assertFalse(
                "Dead label attribute app:$attribute must not be set while labels are hidden",
                bottomNavigationView.hasAttributeNS(APP_NAMESPACE, attribute),
            )
        }

        val menu = parseXml("src/main/res/menu/bottom_nav_menu.xml")
        val menuItems = menu.getElementsByTagName("item")
        val menuItemEntries = (0 until menuItems.length).map { index ->
            val item = menuItems.item(index) as Element
            item.getAttributeNS(ANDROID_NAMESPACE, "id").substringAfterLast('/') to item
        }
        assertEquals(expectedTabs.map { it.itemId }, menuItemEntries.map { it.first })
        val menuItemsById = menuItemEntries.toMap()

        val stringResources = parseXml("src/main/res/values/strings.xml")
            .getElementsByTagName("string")
        val stringsByName = (0 until stringResources.length).associate { index ->
            val string = stringResources.item(index) as Element
            string.getAttribute("name") to string.textContent.trim()
        }

        expectedTabs.forEach { tab ->
            val menuItem = menuItemsById[tab.itemId]
            assertNotNull("Missing menu item ${tab.itemId}", menuItem)
            assertEquals("@string/${tab.titleResource}", menuItem!!.getAttributeNS(ANDROID_NAMESPACE, "title"))
            assertEquals("@drawable/${tab.iconResource}", menuItem.getAttributeNS(ANDROID_NAMESPACE, "icon"))
            assertEquals(tab.title, stringsByName[tab.titleResource])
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
        val iconResource: String,
    )

    private companion object {
        const val ANDROID_NAMESPACE = "http://schemas.android.com/apk/res/android"
        const val APP_NAMESPACE = "http://schemas.android.com/apk/res-auto"
    }
}
