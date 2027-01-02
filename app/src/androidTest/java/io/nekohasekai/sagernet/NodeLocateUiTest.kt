// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Rect
import android.view.View
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.test.platform.app.InstrumentationRegistry
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.database.GroupManager
import io.nekohasekai.sagernet.database.ProfileManager
import io.nekohasekai.sagernet.database.ProxyGroup
import io.nekohasekai.sagernet.database.SagerDatabase
import io.nekohasekai.sagernet.fmt.shadowsocks.ShadowsocksBean
import io.nekohasekai.sagernet.ui.ConfigurationFragment
import io.nekohasekai.sagernet.ui.MainActivity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * 批 A-1：节点很多时滑到列表末尾，点「定位当前节点」后选中节点所在行回到列表可视区。
 * 合成节点（保留的 .invalid 主机），不联网、不启动服务。截图 minimal-ui/node-locate-selected.webp。
 */
class NodeLocateUiTest {
    @Test fun locateSelectedBringsSelectedRowBackOnScreen() {
        assumeTrue("node locate UI check runs in the debug lane only", BuildConfig.DEBUG)
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val oldSelected = DataStore.selectedProxy
        val oldGroup = DataStore.selectedGroup
        val oldColumns = DataStore.nodeColumnCount
        var groupId = 0L
        var selectedId = 0L
        var activity: MainActivity? = null
        val total = 40
        try {
            runBlocking {
                groupId = SagerDatabase.groupDao.createGroup(ProxyGroup(name = "定位测试", type = GroupType.BASIC, userOrder = 9100L))
                repeat(total) { index ->
                    val bean = ShadowsocksBean().apply {
                        initializeDefaultValues(); name = "定位 %02d".format(index + 1)
                        serverAddress = "node.invalid"; serverPort = 443
                        method = "aes-128-gcm"; password = "public-ui-fixture"
                    }
                    val profile = ProfileManager.createProfile(groupId, bean)
                    if (index == 0) selectedId = profile.id
                }
            }
            DataStore.selectedProxy = selectedId
            DataStore.selectedGroup = groupId
            DataStore.nodeColumnCount = 1
            activity = instrumentation.startActivitySync(
                Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
            val host = activity!!
            fun fragment() = host.supportFragmentManager.findFragmentById(R.id.fragment_holder) as? ConfigurationFragment
            fun await(step: String, predicate: () -> Boolean) {
                repeat(150) {
                    var ready = false
                    instrumentation.runOnMainSync { ready = runCatching(predicate).getOrDefault(false) }
                    if (ready) return
                    Thread.sleep(100)
                }
                fail("Timed out at step: $step")
            }
            fun selectedRowOnScreen(): Boolean {
                val list = fragment()?.getCurrentGroupFragment()?.configurationListView ?: return false
                val index = fragment()?.getCurrentGroupFragment()?.adapter?.configurationIdList?.indexOf(selectedId) ?: -1
                val row = list.findViewHolderForAdapterPosition(index)?.itemView ?: return false
                if (!row.isShown) return false
                val listRect = Rect().also { list.getGlobalVisibleRect(it) }
                val rowRect = Rect().also { row.getGlobalVisibleRect(it) }
                return rowRect.height() > 0 && listRect.contains(rowRect.centerX(), rowRect.centerY())
            }

            instrumentation.runOnMainSync { host.binding.bottomNav.selectedItemId = R.id.nav_nodes }
            // 节点页首次加载固定落在「全部」页签；等分组列表就绪后切到夹具分组（首轮重载可能把页签拨回 0，故在等待中重复切换）。
            await("nodes-loaded") {
                val f = fragment()
                if (f?.isToolbarInitialized != true) return@await false
                val fixture = f.adapter.groupList.indexOfFirst { it.id == groupId }
                if (fixture < 0) return@await false
                if (f.groupPager.currentItem != fixture) {
                    f.groupPager.setCurrentItem(fixture, false)
                    return@await false
                }
                f.getCurrentGroupFragment()?.proxyGroup?.id == groupId &&
                    f.getCurrentGroupFragment()?.adapter?.itemCount == total
            }
            instrumentation.runOnMainSync {
                val list = fragment()!!.getCurrentGroupFragment()!!.configurationListView
                list.scrollToPosition(total - 1)
            }
            await("scrolled-away") {
                val list = fragment()!!.getCurrentGroupFragment()!!.configurationListView
                (list.layoutManager as LinearLayoutManager).findFirstVisibleItemPosition() > 0 && !selectedRowOnScreen()
            }
            instrumentation.runOnMainSync {
                val f = fragment()!!
                val item = f.toolbar.menu.findItem(R.id.action_locate_selected)
                assertTrue("Locate menu item must be visible on the nodes page", item != null && item.isVisible)
                f.onMenuItemClick(item)
            }
            await("selected-row-on-screen") { selectedRowOnScreen() }

            instrumentation.waitForIdleSync()
            val output = File(
                InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")?.let(::File)
                    ?: context.getExternalFilesDir(null) ?: context.filesDir,
                "minimal-ui",
            ).apply { mkdirs() }
            val bitmap = checkNotNull(instrumentation.uiAutomation.takeScreenshot())
            try {
                File(output, "node-locate-selected.webp").outputStream().use {
                    assertTrue(bitmap.compress(Bitmap.CompressFormat.WEBP_LOSSLESS, 100, it))
                }
            } finally {
                bitmap.recycle()
            }
        } finally {
            activity?.let { host ->
                instrumentation.runOnMainSync { host.finish() }
                // 等 Activity 真正销毁（监听已解除）再删夹具分组，避免删组触发的分组重载撞上正在销毁的页面。
                var destroyed = false
                for (attempt in 0 until 100) {
                    instrumentation.runOnMainSync { destroyed = host.isDestroyed }
                    if (destroyed) break
                    Thread.sleep(50)
                }
            }
            if (groupId > 0) runBlocking { GroupManager.deleteGroup(groupId) }
            DataStore.selectedProxy = oldSelected; DataStore.selectedGroup = oldGroup
            DataStore.nodeColumnCount = oldColumns
        }
    }
}
