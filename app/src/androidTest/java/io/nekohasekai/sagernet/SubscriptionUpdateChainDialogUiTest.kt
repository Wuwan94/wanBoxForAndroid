// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet

import android.content.DialogInterface
import android.content.Intent
import android.graphics.Bitmap
import android.view.View
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.database.GroupManager
import io.nekohasekai.sagernet.database.ProxyGroup
import io.nekohasekai.sagernet.database.SagerDatabase
import io.nekohasekai.sagernet.database.SubscriptionBean
import io.nekohasekai.sagernet.ui.GroupFragment
import io.nekohasekai.sagernet.ui.MainActivity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * 批 B-2（模拟器、非 Root、不联网）：订阅页「更新选项…」打开链式任务对话框——订阅默认全选、
 * 5 个开关默认只勾「更新订阅」、隐藏与删除互斥、校验不过时不关闭并在框内提示、取消不发请求。
 * 截图 minimal-ui/sub-update-chain-dialog.webp（整屏）。
 */
class SubscriptionUpdateChainDialogUiTest {
    @Test fun chainDialogDefaultsValidatesAndCancelsWithoutRequests() {
        assumeTrue("subscription update chain dialog check runs in the debug lane only", BuildConfig.DEBUG)
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        var groupId = 0L
        var activity: MainActivity? = null
        val output = File(
            InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")?.let(::File)
                ?: context.getExternalFilesDir(null) ?: context.filesDir,
            "minimal-ui",
        ).apply { mkdirs() }
        try {
            runBlocking {
                // 保留的 .invalid 主机且不自动更新：本用例从不发起真实订阅更新。
                val subscription = SubscriptionBean().apply {
                    initializeDefaultValues(); link = "https://subscription.invalid/chain"; autoUpdate = false
                }
                groupId = SagerDatabase.groupDao.createGroup(
                    ProxyGroup(name = "链式订阅", type = GroupType.SUBSCRIPTION, subscription = subscription, userOrder = 9400L))
            }
            val runningBefore = DataStore.runningTest
            activity = instrumentation.startActivitySync(
                Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
            val host: MainActivity = activity!!
            fun fragment() = host.supportFragmentManager.findFragmentById(R.id.fragment_holder) as? GroupFragment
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
                instrumentation.runOnMainSync {
                    state = runCatching {
                        val f = fragment()
                        "fragment=${host.supportFragmentManager.findFragmentById(R.id.fragment_holder)?.javaClass?.simpleName} " +
                            "toolbar=${f?.isToolbarInitialized} groups=${runCatching { f?.groupAdapter?.groupList?.map { it.id } }.getOrNull()} " +
                            "fixture=$groupId runningTest=${DataStore.runningTest}"
                    }.getOrElse { "diagnostics failed: $it" }
                }
                fail("Timed out at step: $step ($state; lastError=${lastError?.let { "${it.javaClass.simpleName}: ${it.message}" }})")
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

            instrumentation.runOnMainSync { host.binding.bottomNav.selectedItemId = R.id.nav_subscriptions }
            await("subscriptions-loaded") {
                val f = fragment()
                f?.isToolbarInitialized == true && f.groupAdapter.groupList.any { it.id == groupId }
            }

            var dialog: AlertDialog? = null
            instrumentation.runOnMainSync {
                val f = fragment()!!
                val entry = f.toolbar.menu.findItem(R.id.action_subscription_update_chain)
                assertNotNull("「更新选项…」在订阅页顶栏溢出菜单里", entry)
                assertTrue(entry.isVisible && entry.isEnabled)
                assertEquals(context.getString(R.string.subscription_update_chain_entry), entry.title.toString())
                dialog = f.showSubscriptionUpdateChainDialog()
            }
            await("dialog-shown") { dialog?.isShowing == true && dialog!!.findViewById<View>(R.id.chain_opt_update) != null }
            instrumentation.runOnMainSync {
                val d = dialog!!
                val list = d.findViewById<LinearLayout>(R.id.chain_sub_list)!!
                val rows = (0 until list.childCount).map { list.getChildAt(it) as CheckBox }
                val fixture = rows.single { it.tag == groupId }
                assertTrue("订阅默认全选", rows.all { it.isChecked })
                assertEquals(context.getString(R.string.subscription_update_chain_sub_desc, "链式订阅", 0), fixture.text.toString())
                fun box(id: Int) = d.findViewById<CheckBox>(id)!!
                assertTrue(box(R.id.chain_opt_update).isChecked)
                for (id in listOf(R.id.chain_opt_test, R.id.chain_opt_sort, R.id.chain_opt_hide, R.id.chain_opt_delete)) {
                    assertFalse("默认只勾「更新订阅」", box(id).isChecked)
                }
                // 隐藏与删除互斥。
                box(R.id.chain_opt_hide).performClick()
                box(R.id.chain_opt_delete).performClick()
                assertTrue(box(R.id.chain_opt_delete).isChecked); assertFalse(box(R.id.chain_opt_hide).isChecked)
                box(R.id.chain_opt_hide).performClick()
                assertTrue(box(R.id.chain_opt_hide).isChecked); assertFalse(box(R.id.chain_opt_delete).isChecked)
                box(R.id.chain_opt_hide).performClick()
                assertEquals(View.VISIBLE, d.findViewById<View>(R.id.chain_note)!!.visibility)
                assertTrue(d.getButton(DialogInterface.BUTTON_POSITIVE).isEnabled)
            }
            screenshot("sub-update-chain-dialog")

            // 取消勾选「更新订阅」后点开始：对话框不关闭，框内提示，不发请求。
            instrumentation.runOnMainSync {
                val d = dialog!!
                d.findViewById<CheckBox>(R.id.chain_opt_update)!!.performClick()
                d.getButton(DialogInterface.BUTTON_POSITIVE).performClick()
            }
            instrumentation.waitForIdleSync()
            instrumentation.runOnMainSync {
                val d = dialog!!
                assertTrue("校验不过时对话框保持打开", d.isShowing)
                val error = d.findViewById<TextView>(R.id.chain_error)!!
                assertEquals(View.VISIBLE, error.visibility)
                assertEquals(context.getString(R.string.subscription_update_chain_invalid_need_update), error.text.toString())
                d.getButton(DialogInterface.BUTTON_NEGATIVE).performClick()
            }
            await("dialog-cancelled") { dialog?.isShowing == false }
            assertEquals("取消不触发测速", runningBefore, DataStore.runningTest)
            val group = runBlocking { SagerDatabase.groupDao.getById(groupId) }
            assertEquals("取消不发起订阅更新", 0L, group?.subscription?.lastUpdated?.toLong() ?: 0L)
        } finally {
            activity?.let { first ->
                instrumentation.runOnMainSync {
                    val live = (ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                        .filterIsInstance<MainActivity>() + first).distinct().filterNot { it.isDestroyed }
                    live.forEach { it.finish() }
                }
            }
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
        }
    }
}
