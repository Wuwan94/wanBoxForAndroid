// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * UI 重设计（批次 7）：危险操作确认说明对象与后果，确认按钮是具体动词，取消用系统「取消」。
 * 回归：「重置规则」此前误用「确定要清空该分组吗」（clear_profiles_message）。
 */
class DangerConfirmContractTest {
    private fun src(path: String) = File("src/main/java/io/nekohasekai/sagernet/ui/$path").readText()
    private fun res(dir: String) = File("src/main/res/$dir/strings.xml").readText()

    private fun block(source: String, start: String, end: String): String {
        val i = source.indexOf(start)
        assertTrue("missing $start", i >= 0)
        val j = source.indexOf(end, i + start.length)
        assertTrue("missing $end after $start", j > i)
        return source.substring(i, j)
    }

    @Test fun resetRoutesDescribesRulesNotGroups() {
        val reset = block(src("RouteFragment.kt"), "R.id.action_reset_route ->", "R.id.action_manage_assets ->")
        assertFalse(reset.contains("clear_profiles_message"))
        assertTrue(reset.contains("DangerConfirm.show("))
        assertTrue(reset.contains("R.string.danger_reset_routes_title"))
        assertTrue(reset.contains("R.string.danger_reset_routes_message, ruleAdapter.ruleList.size"))
        assertTrue(reset.contains("R.string.route_reset"))
        // 行为不变：删除全部规则 → 下次加载恢复默认 → 服务运行中重载。
        assertTrue(reset.contains("SagerDatabase.rulesDao.reset()"))
        assertTrue(reset.contains("DataStore.rulesFirstCreate = false"))
        assertTrue(reset.contains("autoReloadServiceIfStarted()"))
    }

    @Test fun destructiveSitesUseObjectAndConsequenceCopy() {
        val group = src("GroupFragment.kt")
        assertTrue(block(group, "R.id.action_clear ->", "R.id.action_delete_group ->").contains("R.string.danger_clear_group_title, proxyGroup.displayName()"))
        assertTrue(group.contains("R.string.danger_delete_group_title, proxyGroup.displayName()"))
        val nodes = src("ConfigurationFragment.kt")
        assertTrue(nodes.contains("R.string.danger_delete_unavailable_title, toClear.size"))
        assertTrue(nodes.contains("R.string.danger_delete_node_title, proxyEntity.displayName()"))
        assertTrue(src("RouteSettingsActivity.kt").contains("R.string.danger_delete_rule_title"))
        assertTrue(src("GroupSettingsActivity.kt").contains("R.string.danger_delete_this_group_title"))
        assertTrue(src("profile/ProfileSettingsActivity.kt").contains("R.string.danger_delete_this_node_title"))
        // 节点删除确认仍受「删除前确认」开关控制，原确认语义不变。
        assertTrue(nodes.contains("if (DataStore.confirmProfileDelete) {"))
        val helper = src("DangerConfirm.kt")
        assertTrue(helper.contains("setNegativeButton(android.R.string.cancel, null)"))
        assertFalse(helper.contains("R.string.yes"))
    }

    @Test fun vagueOldPromptsAreGone() {
        val all = listOf("RouteFragment.kt", "GroupFragment.kt", "ConfigurationFragment.kt", "RouteSettingsActivity.kt",
            "GroupSettingsActivity.kt", "profile/ProfileSettingsActivity.kt").joinToString("\n") { src(it) }
        for (old in listOf("clear_profiles_message", "delete_confirm_prompt", "group_delete_confirm_prompt",
            "delete_group_prompt", "delete_route_prompt")) {
            assertFalse(old, all.contains("R.string.$old"))
            assertFalse(old, res("values").contains("name=\"$old\""))
            assertFalse(old, res("values-zh-rCN").contains("name=\"$old\""))
        }
    }

    // preview.6 复审 P3-4：「清理重复节点」改走 DangerConfirm（标题写对象、正文写后果、按钮用「删除」），
    // 只约束去重分支本身，不误伤其他合法的通用确认框。
    @Test fun removeDuplicatesUsesDangerConfirm() {
        val nodes = src("ConfigurationFragment.kt")
        val dedupe = block(nodes, "R.id.action_remove_duplicate ->", "R.id.action_export_clipboard ->")
        assertTrue(dedupe.contains("DangerConfirm.show("))
        assertTrue(dedupe.contains("R.string.danger_dedupe_title, toClear.size"))
        assertTrue(dedupe.contains("R.string.danger_dedupe_message, toClear.size"))
        assertTrue(dedupe.contains("R.string.delete"))
        assertFalse(dedupe.contains(".setPositiveButton(R.string.yes)"))
        assertFalse(dedupe.contains("setTitle(R.string.confirm)"))
        assertFalse(dedupe.contains("config_dedupe_confirm_header"))
        // 删除逻辑原样保留：选中项迁移、删库、编辑器成员清理、重排与重载。
        assertTrue(dedupe.contains("keptMapping[currentSelected]"))
        assertTrue(dedupe.contains("SagerDatabase.proxyDao.deleteProxy(toClear)"))
        assertTrue(dedupe.contains("GroupEditorStore.removeDeletedMembers(toClear.map { it.id }.toSet())"))
        assertTrue(dedupe.contains("R.string.duplicate_profiles_removed, count"))
        assertFalse(res("values").contains("name=\"config_dedupe_confirm_header\""))
        assertFalse(res("values-zh-rCN").contains("name=\"config_dedupe_confirm_header\""))
    }

    // 批 B-1：「删除所选」走 DangerConfirm（标题写数量、正文写不可撤销、按钮用「删除」），不用通用「是」。
    @Test fun batchDeleteUsesDangerConfirm() {
        val nodes = src("ConfigurationFragment.kt")
        val batch = block(nodes, "internal fun confirmNodeBatchDelete(", "private fun deleteNodeBatch(")
        assertTrue(batch.contains("DangerConfirm.show("))
        assertTrue(batch.contains("R.string.danger_delete_selected_title, count"))
        assertTrue(batch.contains("R.string.danger_delete_selected_message, count"))
        assertTrue(batch.contains("R.string.delete"))
        assertFalse(batch.contains("R.string.yes"))
        // 正在使用的节点按现有规则不可删除。
        assertTrue(batch.contains("R.string.node_batch_delete_blocked_in_use"))
    }

    // 批 B-2：链式任务执行到「删除失效节点」前弹 DangerConfirm；取消（含关闭对话框）只跳过删除。
    @Test fun subscriptionChainDeleteUsesDangerConfirm() {
        val chain = block(src("SubscriptionUpdateChainRunner.kt"), "private suspend fun confirmDelete(", "private suspend fun report(")
        assertTrue(chain.contains("DangerConfirm.show("))
        assertTrue(chain.contains("R.string.danger_delete_unavailable_title, count"))
        assertTrue(chain.contains("R.string.danger_delete_unavailable_message, scopeLabel"))
        assertTrue(chain.contains("R.string.delete"))
        assertTrue(chain.contains("setOnDismissListener { if (cont.isActive) cont.resume(false) }"))
        assertFalse(chain.contains("R.string.yes"))
    }

    @Test fun everyDangerStringIsTranslatedWithMatchingPlaceholders() {
        fun strings(dir: String) = Regex("""<string name="(danger_[a-z_]+)">(.*?)</string>""")
            .findAll(res(dir)).associate { it.groupValues[1] to it.groupValues[2] }
        val en = strings("values")
        val zh = strings("values-zh-rCN")
        assertTrue(en.size >= 18)
        assertEquals(en.keys, zh.keys)
        val placeholder = Regex("""%\d\$[sd]""")
        for ((key, value) in en) {
            assertEquals(key, placeholder.findAll(value).map { it.value }.toSet(), placeholder.findAll(zh.getValue(key)).map { it.value }.toSet())
        }
    }
}
