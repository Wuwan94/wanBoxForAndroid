// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet.ui

import android.content.Context
import android.widget.Toast
import androidx.annotation.MainThread
import androidx.lifecycle.ViewModel
import io.nekohasekai.sagernet.GroupType
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.SagerNet
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.database.ProxyGroup
import io.nekohasekai.sagernet.database.SagerDatabase
import io.nekohasekai.sagernet.ktx.Logs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withContext

/**
 * 批 B-2：订阅更新链式任务的执行方，Activity 级（订阅页 `activityViewModels()`），
 * 切页、旋转都不取消；只有退出应用（[onCleared]）才取消。同一时刻只跑一条链。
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
    fun start(options: SubscriptionUpdateChain.Options): Boolean {
        if (busy) return false
        val steps = SubscriptionUpdateChain.plan(options)
        if (steps.isEmpty()) return false
        running = true
        scope.launch {
            try {
                execute(steps)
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

    private suspend fun execute(steps: List<SubscriptionUpdateChain.Step>) {
        val update = steps.first() as SubscriptionUpdateChain.Step.Update
        val groups = withContext(Dispatchers.IO) {
            SagerDatabase.groupDao.allGroups().filter { it.id in update.ids && it.type == GroupType.SUBSCRIPTION }
        }
        if (groups.isEmpty()) return
        val results = supervisorScope { groups.map { async { GroupFragment.updateGroup(it) } }.awaitAll() }
        val ok = results.count { it }
        val failed = results.size - ok
        report { ctx ->
            if (failed == 0) ctx.getString(R.string.subscriptions_update_all_done, ok)
            else ctx.getString(R.string.subscriptions_update_partial, ok, failed)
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
