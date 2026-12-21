// @author 雾晚
package io.nekohasekai.sagernet

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Phase 2 §4.6：按网络规则页此前既没注册到 Manifest（点击直接 ActivityNotFoundException），
 * 又依赖 NoActionBar 主题下恒为 null 的 supportActionBar（标题、返回与「添加规则」全部不可见）。
 */
class NetworkRulesActivityContractTest {
    private fun source(path: String) = File("src/main/$path").readText()

    @Test fun activityIsRegisteredInManifest() {
        val manifest = source("AndroidManifest.xml")
        assertTrue(
            "NetworkRulesActivity must be declared in AndroidManifest.xml",
            manifest.contains("io.nekohasekai.sagernet.ui.NetworkRulesActivity"),
        )
    }

    @Test fun activityUsesItsOwnToolbarInsteadOfSupportActionBar() {
        val activity = source("java/io/nekohasekai/sagernet/ui/NetworkRulesActivity.kt")
        assertTrue(activity.contains("setContentView(R.layout.layout_network_rules)"))
        assertTrue(activity.contains("findViewById<MaterialToolbar>(R.id.toolbar)"))
        assertTrue(activity.contains("setNavigationOnClickListener { finish() }"))
        assertTrue(activity.contains("toolbar.menu.add("))
        assertTrue(activity.contains("toolbar.setOnMenuItemClickListener"))
        // 顶栏只能来自布局里的 toolbar：不得再走 supportActionBar / Activity 菜单回调（注释里的说明不算）。
        val code = activity.lineSequence().filterNot { it.trimStart().startsWith("//") }.joinToString("\n")
        assertFalse(code.contains("supportActionBar"))
        assertFalse(code.contains("onCreateOptionsMenu"))
        assertFalse(code.contains("onOptionsItemSelected"))
        // 业务逻辑保持不变：迁移、解析、校验、上限、落库与重载。
        assertTrue(activity.contains("NetworkRules.migrateIfNeeded()"))
        assertTrue(activity.contains("NetworkRules.parse(DataStore.networkRulesJson)"))
        assertTrue(activity.contains("NetworkRules.validateRule(rule)"))
        assertTrue(activity.contains("NetworkRules.MAX_RULES"))
        assertTrue(activity.contains("SagerNet.reloadService"))
    }

    @Test fun layoutProvidesToolbarEmptyStateAndList() {
        val layout = source("res/layout/layout_network_rules.xml")
        assertTrue(layout.contains("@+id/toolbar"))
        assertTrue(layout.contains("@+id/network_rules_empty"))
        assertTrue(layout.contains("@+id/network_rules_list"))
        val item = source("res/layout/layout_network_rules_item.xml")
        assertTrue(item.contains("@+id/rule_title"))
        assertTrue(item.contains("@+id/rule_summary"))
    }
}
