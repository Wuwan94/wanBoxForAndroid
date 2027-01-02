// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet

import android.content.Intent
import android.graphics.Bitmap
import android.view.Menu
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.database.GroupManager
import io.nekohasekai.sagernet.database.ProfileManager
import io.nekohasekai.sagernet.database.ProxyGroup
import io.nekohasekai.sagernet.database.SagerDatabase
import io.nekohasekai.sagernet.fmt.shadowsocks.ShadowsocksBean
import io.nekohasekai.sagernet.ui.ConfigurationFragment
import io.nekohasekai.sagernet.ui.MainActivity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * 批 B-1（模拟器、非 Root、不联网）：节点页「⋮ → 多选」进入批量模式，批量条替换 nodes_summary，
 * 点行只勾选不切换节点，全选只作用于当前可见列表，切到另一分组后计数显示「含其他分组」，
 * 「退出」/返回键恢复顶栏菜单（id 与可见性逐项一致）、标题与 nodes_summary。
 * 截图 minimal-ui/node-batch-mode.webp（整屏）。
 */
class NodeBatchModeUiTest {
    @Test fun batchModeSelectsWithoutSwitchingAndRestoresToolbar() {
        assumeTrue("node batch mode UI check runs in the debug lane only", BuildConfig.DEBUG)
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val oldSelected = DataStore.selectedProxy
        val oldGroup = DataStore.selectedGroup
        val oldColumns = DataStore.nodeColumnCount
        var groupId = 0L
        var otherGroupId = 0L
        val ids = ArrayList<Long>()
        val otherIds = ArrayList<Long>()
        var activity: MainActivity? = null
        val total = 5
        val output = File(
            InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")?.let(::File)
                ?: context.getExternalFilesDir(null) ?: context.filesDir,
            "minimal-ui",
        ).apply { mkdirs() }
        try {
            runBlocking {
                fun bean(name: String) = ShadowsocksBean().apply {
                    initializeDefaultValues(); this.name = name
                    serverAddress = "node.invalid"; serverPort = 443
                    method = "aes-128-gcm"; password = "public-ui-fixture"
                }
                groupId = SagerDatabase.groupDao.createGroup(ProxyGroup(name = "多选批量", type = GroupType.BASIC, userOrder = 9300L))
                otherGroupId = SagerDatabase.groupDao.createGroup(ProxyGroup(name = "多选其他", type = GroupType.BASIC, userOrder = 9301L))
                repeat(total) { ids.add(ProfileManager.createProfile(groupId, bean("批量 %02d".format(it + 1))).id) }
                repeat(2) { otherIds.add(ProfileManager.createProfile(otherGroupId, bean("其他 %02d".format(it + 1))).id) }
            }
            DataStore.selectedProxy = ids.last()
            DataStore.selectedGroup = groupId
            DataStore.nodeColumnCount = 1
            activity = instrumentation.startActivitySync(
                Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
            // 查找只在主线程（runOnMainSync / await 的谓词里）调用，谓词里不再嵌套 runOnMainSync。
            val host: MainActivity = activity!!
            fun fragment() = host.supportFragmentManager.findFragmentById(R.id.fragment_holder) as? ConfigurationFragment
            fun diagnostics(): String {
                val f = fragment()
                return buildString {
                    append("destroyed=").append(host.isDestroyed)
                    append(" fragment=").append(f?.javaClass?.simpleName)
                    append(" toolbar=").append(f?.isToolbarInitialized)
                    if (f != null && f.isToolbarInitialized) {
                        val current = runCatching { f.getCurrentGroupFragment() }.getOrNull()
                        append(" groups=").append(runCatching { f.adapter.groupList.map { it.id } }.getOrNull())
                        append(" fixture=").append(groupId).append('/').append(otherGroupId)
                        append(" page=").append(runCatching { f.groupPager.currentItem }.getOrNull())
                        append(" currentGroup=").append(current?.proxyGroup?.id)
                        append(" nodes=").append(current?.adapter?.itemCount)
                        append(" batch=").append(f.isNodeBatchMode).append('/').append(f.nodeBatch.size)
                        append(" title=").append(f.toolbar.title)
                        append(" count=").append(f.view?.findViewById<TextView>(R.id.node_batch_count)?.text)
                    }
                    append(" selectedProxy=").append(DataStore.selectedProxy)
                }
            }
            fun await(step: String, predicate: () -> Boolean) {
                var lastError: Throwable? = null
                repeat(150) {
                    var ready = false
                    instrumentation.runOnMainSync {
                        ready = runCatching(predicate).onFailure { lastError = it }.getOrDefault(false)
                    }
                    if (ready) return
                    Thread.sleep(100)
                }
                var state = ""
                instrumentation.runOnMainSync { state = runCatching { diagnostics() }.getOrElse { "diagnostics failed: $it" } }
                fail("Timed out at step: $step ($state; lastError=${lastError?.let { "${it.javaClass.simpleName}: ${it.message}" }})")
            }
            fun menuState(menu: Menu): List<Pair<Int, Boolean>> = buildList {
                for (i in 0 until menu.size()) {
                    val item = menu.getItem(i)
                    add(item.itemId to item.isVisible)
                    item.subMenu?.let { addAll(menuState(it)) }
                }
            }
            fun showPage(target: Long, count: Int): Boolean {
                val f = fragment()
                if (f?.isToolbarInitialized != true) return false
                val index = f.adapter.groupList.indexOfFirst { it.id == target }
                if (index < 0) return false
                if (f.groupPager.currentItem != index) {
                    f.groupPager.setCurrentItem(index, false)
                    return false
                }
                val current = f.getCurrentGroupFragment()
                return current?.proxyGroup?.id == target && current.adapter?.itemCount == count
            }
            fun bar(): View = fragment()!!.view!!.findViewById(R.id.node_batch_bar)
            fun summary(): View = fragment()!!.view!!.findViewById(R.id.nodes_summary)
            fun title() = fragment()!!.toolbar.title?.toString().orEmpty()
            fun firstRow(): View? {
                val list = fragment()?.getCurrentGroupFragment()?.configurationListView ?: return null
                return list.findViewHolderForAdapterPosition(0)?.itemView
            }
            fun screenshot(name: String) {
                instrumentation.waitForIdleSync()
                val bitmap = checkNotNull(instrumentation.uiAutomation.takeScreenshot())
                try {
                    File(output, "$name.webp").outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.WEBP_LOSSLESS, 100, it)) }
                } finally {
                    bitmap.recycle()
                }
            }

            instrumentation.runOnMainSync { host.binding.bottomNav.selectedItemId = R.id.nav_nodes }
            // 节点页首次加载固定落在「全部」页签；等分组列表就绪后切到夹具分组。
            await("nodes-loaded") { showPage(groupId, total) && firstRow() != null }

            var beforeMenu: List<Pair<Int, Boolean>> = emptyList()
            var beforeTitle = ""
            // onMenuItemClick 对这类菜单项与既有分支一样落到末尾的 return false，只看效果不看返回值。
            instrumentation.runOnMainSync {
                val f = fragment()!!
                beforeMenu = menuState(f.toolbar.menu)
                beforeTitle = title()
                assertEquals(View.GONE, bar().visibility)
                assertEquals(View.VISIBLE, summary().visibility)
                val entry = f.toolbar.menu.findItem(R.id.action_batch_multiselect)
                assertTrue("「多选」在节点页「更多」里可见", entry != null && entry.isVisible)
                f.onMenuItemClick(entry)
            }
            await("batch-entered") {
                bar().visibility == View.VISIBLE && summary().visibility == View.GONE &&
                    title() == context.getString(R.string.node_batch_selected_title, 0)
            }
            instrumentation.runOnMainSync {
                val menu = fragment()!!.toolbar.menu
                assertFalse(menu.findItem(R.id.action_misc).isVisible)
                assertTrue(menu.findItem(R.id.action_batch_exit).isVisible)
                for (id in listOf(R.id.action_batch_export, R.id.action_batch_export_clipboard, R.id.action_batch_export_file,
                    R.id.action_batch_export_qr, R.id.action_batch_url_test, R.id.action_batch_clear_test_results,
                    R.id.action_batch_clear_traffic, R.id.action_batch_delete)) {
                    assertTrue("batch action $id", menu.findItem(id)?.isVisible == true)
                }
            }

            // 点第一行：只勾选，不切换节点。
            instrumentation.runOnMainSync { firstRow()!!.performClick() }
            await("row-toggled") {
                title() == context.getString(R.string.node_batch_selected_title, 1) &&
                    firstRow()?.findViewById<ImageView>(R.id.profile_check)?.visibility == View.VISIBLE &&
                    firstRow()?.isSelected == true
            }
            assertEquals("多选点行不切换节点", ids.last(), DataStore.selectedProxy)

            // 全选 = 当前可见节点数。
            instrumentation.runOnMainSync { fragment()!!.view!!.findViewById<View>(R.id.node_batch_select_all).performClick() }
            await("select-all") {
                val f = fragment()!!
                f.nodeBatch.size == f.getCurrentGroupFragment()!!.adapter!!.itemCount &&
                    title() == context.getString(R.string.node_batch_selected_title, total)
            }
            screenshot("node-batch-mode")

            // 切到另一分组：已选保留，计数显示「含其他分组 5」；反选只翻转当前可见的 2 个。
            await("other-page") {
                showPage(otherGroupId, otherIds.size) && fragment()!!.view!!.findViewById<TextView>(R.id.node_batch_count).text.toString() ==
                    context.getString(R.string.node_batch_count_others, total, total)
            }
            instrumentation.runOnMainSync { fragment()!!.view!!.findViewById<View>(R.id.node_batch_invert).performClick() }
            await("invert-visible") {
                val f = fragment()!!
                f.nodeBatch.ids() == (ids + otherIds).toSet() &&
                    f.view!!.findViewById<TextView>(R.id.node_batch_count).text.toString() ==
                    context.getString(R.string.node_batch_count_others, total + otherIds.size, total)
            }
            instrumentation.runOnMainSync { fragment()!!.view!!.findViewById<View>(R.id.node_batch_clear_visible).performClick() }
            await("clear-visible") { fragment()!!.nodeBatch.ids() == ids.toSet() }

            // 退出：顶栏菜单 id 与可见性、标题、nodes_summary 完全恢复。
            instrumentation.runOnMainSync { fragment()!!.view!!.findViewById<View>(R.id.node_batch_exit).performClick() }
            await("batch-exited") { bar().visibility == View.GONE && summary().visibility == View.VISIBLE && !fragment()!!.isNodeBatchMode }
            instrumentation.runOnMainSync {
                val f = fragment()!!
                assertEquals(beforeMenu, menuState(f.toolbar.menu))
                assertEquals(beforeTitle, title())
                assertEquals(0, f.nodeBatch.size)
            }

            // 返回键先退出多选。
            instrumentation.runOnMainSync {
                val f = fragment()!!
                f.onMenuItemClick(f.toolbar.menu.findItem(R.id.action_batch_multiselect))
                assertTrue(f.isNodeBatchMode)
                assertTrue("返回键先退出多选", f.onBackPressed())
                assertFalse(f.isNodeBatchMode)
                assertEquals(beforeMenu, menuState(f.toolbar.menu))
                assertEquals(beforeTitle, title())
                assertEquals(View.VISIBLE, summary().visibility)
            }

            // 删除所选：DangerConfirm 取消不删；确认后删除所选并退出多选。
            await("back-to-fixture") { showPage(groupId, total) && firstRow() != null }
            instrumentation.runOnMainSync {
                val f = fragment()!!
                f.onMenuItemClick(f.toolbar.menu.findItem(R.id.action_batch_multiselect))
                firstRow()!!.performClick()
            }
            await("one-selected") { fragment()!!.nodeBatch.size == 1 }
            var doomed = 0L
            instrumentation.runOnMainSync {
                val f = fragment()!!
                doomed = f.nodeBatch.ids().single()
                val dialog = checkNotNull(f.confirmNodeBatchDelete())
                assertEquals(context.getString(R.string.delete), dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE).text.toString())
                dialog.getButton(android.content.DialogInterface.BUTTON_NEGATIVE).performClick()
            }
            instrumentation.waitForIdleSync()
            assertTrue("取消不删除", runBlocking { SagerDatabase.proxyDao.getById(doomed) } != null)
            instrumentation.runOnMainSync {
                val f = fragment()!!
                assertTrue(f.isNodeBatchMode)
                checkNotNull(f.confirmNodeBatchDelete()).getButton(android.content.DialogInterface.BUTTON_POSITIVE).performClick()
            }
            await("deleted") {
                !fragment()!!.isNodeBatchMode && bar().visibility == View.GONE &&
                    fragment()!!.getCurrentGroupFragment()?.adapter?.itemCount == total - 1
            }
            assertTrue("确认后删除", runBlocking { SagerDatabase.proxyDao.getById(doomed) } == null)
            assertEquals(total - 1, runBlocking { SagerDatabase.proxyDao.getByGroup(groupId).size })
        } finally {
            activity?.let { first ->
                instrumentation.runOnMainSync {
                    val live = (ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                        .filterIsInstance<MainActivity>() + first).distinct().filterNot { it.isDestroyed }
                    live.forEach { it.finish() }
                }
            }
            // 等所有 MainActivity 真正销毁再删夹具分组，避免删组触发的分组重载撞上正在销毁的页面。
            for (attempt in 0 until 100) {
                var alive = false
                instrumentation.runOnMainSync {
                    alive = ActivityLifecycleMonitorRegistry.getInstance().let { monitor ->
                        listOf(Stage.PRE_ON_CREATE, Stage.CREATED, Stage.STARTED, Stage.RESUMED, Stage.PAUSED, Stage.STOPPED, Stage.RESTARTED)
                            .any { stage -> monitor.getActivitiesInStage(stage).any { it is MainActivity } }
                    }
                }
                if (!alive) break
                Thread.sleep(50)
            }
            runBlocking {
                if (groupId > 0) GroupManager.deleteGroup(groupId)
                if (otherGroupId > 0) GroupManager.deleteGroup(otherGroupId)
            }
            DataStore.selectedProxy = oldSelected; DataStore.selectedGroup = oldGroup
            DataStore.nodeColumnCount = oldColumns
        }
    }
}
