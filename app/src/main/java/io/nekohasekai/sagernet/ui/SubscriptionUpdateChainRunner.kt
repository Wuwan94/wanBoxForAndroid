// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet.ui

import android.content.Context
import android.widget.Toast
import androidx.annotation.MainThread
import androidx.lifecycle.ViewModel
import io.nekohasekai.sagernet.GroupOrder
import io.nekohasekai.sagernet.GroupType
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.SagerNet
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.database.GroupManager
import io.nekohasekai.sagernet.database.ProfileManager
import io.nekohasekai.sagernet.database.ProxyGroup
import io.nekohasekai.sagernet.database.SagerDatabase
import io.nekohasekai.sagernet.ktx.Logs
import io.nekohasekai.sagernet.ui.SubscriptionUpdateChain.Step
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

/**
 * 批 B-2：订阅更新链式任务的执行方，Activity 级（订阅页 `activityViewModels()`），
 * 切页、旋转都不取消；只有退出应用（[onCleared]）才取消。同一时刻只跑一条链。
 *
 * 顺序与裁剪规则见 [SubscriptionUpdateChain]：更新全失败即终止；测速复用批 A 的 [NodeTestViewModel]
 * （面板属于节点页），等它结束后再做删除（先危险确认，取消只跳过删除）/ 隐藏 / 按延迟排序。
 *
 * 作用域为自有 `CoroutineScope(SupervisorJob() + Dispatchers.Default)`（不新增依赖、不用 GlobalScope）。
 * 结果用当前页面的 Snackbar 汇报（不在时退回 Toast），只用固定文案与计数。
 */
class SubscriptionUpdateChainViewModel : ViewModel() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** 链是否在跑（与测速锁 `DataStore.runningTest` 一起构成「已有任务在进行」）。 */
    @Volatile var running = false
        private set

    val busy get() = running || DataStore.runningTest

    /** 开始一条链；校验不通过或已有任务时返回 false，不发任何请求。 */
    @MainThread
    fun start(options: SubscriptionUpdateChain.Options, nodeTests: NodeTestViewModel): Boolean {
        if (busy) return false
        val steps = SubscriptionUpdateChain.plan(options)
        if (steps.isEmpty()) return false
        running = true
        scope.launch {
            try {
                execute(steps, nodeTests)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Logs.w(e)
            } finally {
                running = false
            }
        }
        return true
    }

    private suspend fun execute(steps: List<Step>, nodeTests: NodeTestViewModel) {
        val update = steps.first() as Step.Update
        val groups = withContext(Dispatchers.IO) {
            SagerDatabase.groupDao.allGroups().filter { it.id in update.ids && it.type == GroupType.SUBSCRIPTION }
        }
        if (groups.isEmpty()) return
        val results = supervisorScope { groups.map { async { GroupFragment.updateGroup(it) } }.awaitAll() }
        val ok = results.count { it }
        val failed = results.size - ok
        if (steps.size == 1) {
            // 只勾「更新订阅」：与现有「更新」按钮同样的汇报。
            report { ctx ->
                if (failed == 0) ctx.getString(R.string.subscriptions_update_all_done, ok)
                else ctx.getString(R.string.subscriptions_update_partial, ok, failed)
            }
            return
        }
        if (!SubscriptionUpdateChain.continueAfterUpdate(ok)) {
            report { it.getString(R.string.subscription_update_chain_stopped, failed) }
            return
        }
        val parts = mutableListOf<(Context) -> String>({ it.getString(R.string.subscription_update_chain_part_update, ok, failed) })
        val groupIds = groups.map { it.id }
        val autoTest = Step.UrlTest in steps
        var tested = 0
        var failedIds = emptyList<Long>()
        if (autoTest) {
            // 更新失败的组保留旧节点，照样参与测速。
            val nodeIds = withContext(Dispatchers.IO) { groupIds.flatMap { SagerDatabase.proxyDao.getIdsByGroup(it) } }
            val started = nodeIds.isNotEmpty() && withContext(Dispatchers.Main) {
                nodeTests.startUrlTest(
                    SagerNet.application.getString(R.string.subscription_update_chain_test_label), false, 0L, nodeIds)
            }
            if (started) {
                val snapshot = withContext(Dispatchers.Main) {
                    nodeTests.awaitCompletion()
                    failedIds = nodeTests.failedIds()
                    nodeTests.snapshot()
                }
                tested = snapshot?.total ?: 0
                val testOk = snapshot?.ok ?: 0
                val testFailed = snapshot?.failed ?: 0
                parts.add { it.getString(R.string.subscription_update_chain_part_test, testOk, testFailed) }
            } else {
                parts.add { it.getString(R.string.subscription_update_chain_part_test_skipped) }
            }
        }
        for (step in steps.drop(1)) {
            if (step == Step.UrlTest) continue
            if (!SubscriptionUpdateChain.runsAfterTest(step, autoTest, tested)) continue
            when (step) {
                Step.DeleteUnavailable -> parts.add(deleteUnavailable(groups, failedIds))
                Step.HideUnavailable -> {
                    DataStore.hideUnavailableProfiles = true
                    parts.add { it.getString(R.string.subscription_update_chain_part_hidden) }
                }
                Step.SortByDelay -> {
                    for (id in groupIds) {
                        // 更新会改写组行，按 id 重新读出再写排序，避免用旧对象覆盖订阅信息。
                        val group = withContext(Dispatchers.IO) { SagerDatabase.groupDao.getById(id) } ?: continue
                        if (group.order != GroupOrder.BY_DELAY) {
                            group.order = GroupOrder.BY_DELAY
                            GroupManager.updateGroup(group)
                        }
                    }
                    parts.add { it.getString(R.string.subscription_update_chain_part_sorted) }
                }
                else -> Unit
            }
        }
        report { ctx -> ctx.getString(R.string.subscription_update_chain_done, parts.joinToString(" · ") { it(ctx) }) }
    }

    /** 删除本轮测速失败、且属于所选订阅组的节点；执行前统一危险确认，取消只跳过删除。正在使用的节点不删。 */
    private suspend fun deleteUnavailable(groups: List<ProxyGroup>, failedIds: List<Long>): (Context) -> String {
        val byGroup = withContext(Dispatchers.IO) {
            groups.associate { it.id to SagerDatabase.proxyDao.getIdsByGroup(it.id) }
        }
        val owner = byGroup.flatMap { (gid, ids) -> ids.map { it to gid } }.toMap()
        val inUse = if (DataStore.serviceState.started) DataStore.currentProfile else 0L
        val targets = SubscriptionUpdateChain.deleteTargets(failedIds, owner.keys).filter { it != inUse }
        if (targets.isEmpty()) return { it.getString(R.string.subscription_update_chain_delete_empty) }
        val scopeLabel = groups.joinToString(", ") { it.displayName() }
        if (!confirmDelete(targets.size, scopeLabel)) {
            return { it.getString(R.string.subscription_update_chain_part_delete_skipped) }
        }
        for (id in targets) ProfileManager.deleteProfile2(owner.getValue(id), id)
        targets.map { owner.getValue(it) }.distinct().forEach { gid ->
            GroupManager.rearrange(gid)
            GroupManager.postReload(gid)
        }
        return { it.getString(R.string.subscription_update_chain_part_deleted, targets.size) }
    }

    /** 在当前页面弹 DangerConfirm 并等用户选择；页面不在（已退到后台）时按取消处理。 */
    private suspend fun confirmDelete(count: Int, scopeLabel: String): Boolean = withContext(Dispatchers.Main) {
        suspendCancellableCoroutine { cont ->
            val activity = MessageStore.getCurrentActivity() as? MainActivity
            if (activity == null || activity.isFinishing || activity.isDestroyed) {
                cont.resume(false)
                return@suspendCancellableCoroutine
            }
            val dialog = DangerConfirm.show(
                activity,
                activity.getString(R.string.danger_delete_unavailable_title, count),
                activity.getString(R.string.danger_delete_unavailable_message, scopeLabel),
                R.string.delete,
            ) { if (cont.isActive) cont.resume(true) }
            dialog.setOnDismissListener { if (cont.isActive) cont.resume(false) }
            cont.invokeOnCancellation { activity.runOnUiThread { dialog.dismiss() } }
        }
    }

    private suspend fun report(text: (Context) -> String) = withContext(Dispatchers.Main) {
        val activity = MessageStore.getCurrentActivity() as? MainActivity
        if (activity != null && !activity.isFinishing && !activity.isDestroyed) {
            activity.snackbar(text(activity)).show()
        } else {
            Toast.makeText(SagerNet.application, text(SagerNet.application), Toast.LENGTH_LONG).show()
        }
    }

    override fun onCleared() {
        scope.cancel()
        running = false
        super.onCleared()
    }
}
