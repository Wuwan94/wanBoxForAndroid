// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet

import android.content.Intent
import android.graphics.Bitmap
import android.view.View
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
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.io.IOException

/**
 * 批 A-2 端到端（模拟器、非 Root、不联网）：用仅测试可见的假探测函数跑一轮批量测速，
 * 验证底部面板出现、最小化成一行条、「查看测速进度」重开、Activity 重建（旋转）不取消、
 * 停止后 runningTest 复位且能立即再测、完成摘要数字相加等于总数。
 * 截图 minimal-ui/node-test-panel-running.webp、node-test-panel-done.webp（整屏）。
 */
class NodeTestPanelUiTest {
    @Test fun batchTestPanelSurvivesRecreateMinimizesReopensAndStops() {
        assumeTrue("node test panel UI check runs in the debug lane only", BuildConfig.DEBUG)
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val oldSelected = DataStore.selectedProxy
        val oldGroup = DataStore.selectedGroup
        val oldColumns = DataStore.nodeColumnCount
        var groupId = 0L
        val ids = ArrayList<Long>()
        var activity: MainActivity? = null
        val total = 6
        val output = File(
            InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")?.let(::File)
                ?: context.getExternalFilesDir(null) ?: context.filesDir,
            "minimal-ui",
        ).apply { mkdirs() }
        try {
            runBlocking {
                groupId = SagerDatabase.groupDao.createGroup(ProxyGroup(name = "测速面板", type = GroupType.BASIC, userOrder = 9200L))
                repeat(total) { index ->
                    val bean = ShadowsocksBean().apply {
                        initializeDefaultValues(); name = "面板 %02d".format(index + 1)
                        serverAddress = "node.invalid"; serverPort = 443
                        method = "aes-128-gcm"; password = "public-ui-fixture"
                    }
                    ids.add(ProfileManager.createProfile(groupId, bean).id)
                }
            }
            DataStore.selectedProxy = ids.first()
            DataStore.selectedGroup = groupId
            DataStore.nodeColumnCount = 1
            DataStore.runningTest = false
            activity = instrumentation.startActivitySync(
                Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
            // 页面就绪前一直用启动时拿到的 Activity；只在 recreate 之后换成新实例。
            // 以下查找只在主线程（runOnMainSync / await 的谓词里）调用：主线程上再嵌套 runOnMainSync 会直接抛异常，
            // 被 runCatching 吞掉后谓词永远为 false——这正是此前「nodes-loaded」超时的原因。
            var host: MainActivity = activity!!
            fun resumedOnMain(): MainActivity? = ActivityLifecycleMonitorRegistry.getInstance()
                .getActivitiesInStage(Stage.RESUMED).filterIsInstance<MainActivity>().firstOrNull()
            fun fragment() = host.supportFragmentManager.findFragmentById(R.id.fragment_holder) as? ConfigurationFragment
            fun diagnostics(): String {
                val f = fragment()
                return buildString {
                    append("host=").append(Integer.toHexString(System.identityHashCode(host)))
                    append(" destroyed=").append(host.isDestroyed)
                    append(" resumed=").append(resumedOnMain()?.let { Integer.toHexString(System.identityHashCode(it)) })
                    append(" fragment=").append(f?.javaClass?.simpleName)
                    append(" toolbar=").append(f?.isToolbarInitialized)
                    if (f != null && f.isToolbarInitialized) {
                        val current = runCatching { f.getCurrentGroupFragment() }.getOrNull()
                        append(" groups=").append(runCatching { f.adapter.groupList.map { it.id } }.getOrNull())
                        append(" fixture=").append(groupId)
                        append(" page=").append(runCatching { f.groupPager.currentItem }.getOrNull())
                        append(" currentGroup=").append(current?.proxyGroup?.id)
                        append(" nodes=").append(current?.adapter?.itemCount)
                    }
                    append(" selectedGroup=").append(DataStore.selectedGroup)
                    append(" columns=").append(DataStore.nodeColumnCount)
                    append(" runningTest=").append(DataStore.runningTest)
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
            fun panel(): View? = fragment()?.view?.findViewById(R.id.node_test_panel)
            fun details(): View? = fragment()?.view?.findViewById(R.id.test_panel_details)
            fun progressItemVisible() = fragment()?.toolbar?.menu?.findItem(R.id.action_test_progress)?.isVisible == true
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
                assertFalse("Test progress entry is hidden without a batch", progressItemVisible())
                assertEquals(View.GONE, panel()!!.visibility)
            }

            // 1) 开始一轮：探测函数在闸门处挂起，面板停在运行中。
            val gate = CompletableDeferred<Unit>()
            val probe: suspend (io.nekohasekai.sagernet.database.ProxyEntity) -> Int = { profile ->
                gate.await()
                val index = ids.indexOf(profile.id)
                if (index % 3 == 2) throw IOException("connect: connection refused") else 20 + index * 15
            }
            instrumentation.runOnMainSync { assertTrue(fragment()!!.nodeTests.startForTest("测速面板", ids, probe)) }
            await("panel-running") {
                panel()?.visibility == View.VISIBLE && details()?.visibility == View.VISIBLE &&
                    fragment()!!.nodeTests.snapshot()?.total == total
            }
            assertTrue(DataStore.runningTest)
            // 菜单标题随面板节流刷新（≤500ms）。
            await("progress-menu") {
                progressItemVisible() && fragment()!!.toolbar.menu.findItem(R.id.action_test_progress).title.toString() ==
                    context.getString(R.string.test_panel_menu_progress, 0, total)
            }
            screenshot("node-test-panel-running")

            // 2) 最小化：折叠成一行条，面板仍在。
            instrumentation.runOnMainSync { fragment()!!.view!!.findViewById<View>(R.id.test_panel_minimize).performClick() }
            await("minimized") { panel()?.visibility == View.VISIBLE && details()?.visibility == View.GONE }

            // 3) Activity 重建（等同旋转）：批次不取消，新页面恢复面板与菜单。
            val before = host
            instrumentation.runOnMainSync { before.recreate() }
            await("recreated") {
                val next = resumedOnMain()
                if (next != null && next !== before) host = next
                host !== before && fragment()?.isToolbarInitialized == true
            }
            await("panel-restored") { panel()?.visibility == View.VISIBLE && progressItemVisible() }
            assertTrue("Recreate must not cancel the batch", DataStore.runningTest)
            instrumentation.runOnMainSync { assertTrue(fragment()!!.nodeTests.isRunning) }

            // 4) 「查看测速进度」重新展开。
            instrumentation.runOnMainSync {
                val f = fragment()!!
                f.onMenuItemClick(f.toolbar.menu.findItem(R.id.action_test_progress))
            }
            await("reopened") { details()?.visibility == View.VISIBLE }

            // 5) 停止：锁复位，已停止摘要，可以立即再测。
            instrumentation.runOnMainSync { fragment()!!.view!!.findViewById<View>(R.id.test_panel_stop).performClick() }
            // 面板标题在主线程收尾之后才换成「已停止」，此时才能开新一轮。
            await("stopped") {
                !DataStore.runningTest && fragment()!!.view!!.findViewById<android.widget.TextView>(R.id.test_panel_title).text.toString() ==
                    context.getString(R.string.test_panel_title_stopped, 0, 0, total)
            }
            instrumentation.runOnMainSync {
                val s = fragment()!!.nodeTests.snapshot()!!
                assertEquals(total, s.ok + s.failed + s.skipped)
                assertEquals(total, s.untested)
            }

            val gate2 = CompletableDeferred<Unit>().apply { complete(Unit) }
            val probe2: suspend (io.nekohasekai.sagernet.database.ProxyEntity) -> Int = { profile ->
                gate2.await()
                val index = ids.indexOf(profile.id)
                if (index % 3 == 2) throw IOException("connect: connection refused") else 20 + index * 15
            }
            instrumentation.runOnMainSync { assertTrue("A new batch can start right after stopping", fragment()!!.nodeTests.startForTest("测速面板", ids, probe2)) }
            await("finished") {
                val s = fragment()!!.nodeTests.snapshot()
                s != null && s.finished && !s.cancelled && !DataStore.runningTest
            }
            await("done-rendered") { fragment()!!.view!!.findViewById<View>(R.id.test_panel_close).visibility == View.VISIBLE }
            instrumentation.runOnMainSync {
                val s = fragment()!!.nodeTests.snapshot()!!
                assertEquals(total, s.ok + s.failed + s.skipped)
                assertEquals(4, s.ok); assertEquals(2, s.failed)
                assertEquals(listOf(0, 0, 2, 0), s.failures)
                val retry = fragment()!!.view!!.findViewById<android.widget.TextView>(R.id.test_panel_retry)
                assertEquals(View.VISIBLE, retry.visibility)
                assertEquals(context.getString(R.string.test_panel_retry_failed, 2), retry.text.toString())
            }
            screenshot("node-test-panel-done")

            // 6) 关闭：面板与菜单入口消失，数据库里的结果不受影响。
            instrumentation.runOnMainSync { fragment()!!.view!!.findViewById<View>(R.id.test_panel_close).performClick() }
            await("closed") { panel()?.visibility == View.GONE && !progressItemVisible() }
            val stored = runBlocking { SagerDatabase.proxyDao.getById(ids.first()) }
            assertEquals(1, stored?.status)
            gate.complete(Unit)
        } finally {
            activity?.let { first ->
                instrumentation.runOnMainSync {
                    val live = (ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                        .filterIsInstance<MainActivity>() + first).distinct().filterNot { it.isDestroyed }
                    live.forEach { host ->
                        (host.supportFragmentManager.findFragmentById(R.id.fragment_holder) as? ConfigurationFragment)?.nodeTests?.stop()
                        host.finish()
                    }
                }
            }
            // 等所有 MainActivity 真正销毁（监听已解除）再删夹具分组，避免删组触发的分组重载撞上正在销毁的页面。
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
            if (groupId > 0) runBlocking { GroupManager.deleteGroup(groupId) }
            DataStore.selectedProxy = oldSelected; DataStore.selectedGroup = oldGroup
            DataStore.nodeColumnCount = oldColumns
        }
    }
}
