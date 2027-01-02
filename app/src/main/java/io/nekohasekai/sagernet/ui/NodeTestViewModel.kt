// @author 雾晚
package io.nekohasekai.sagernet.ui

import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.annotation.MainThread
import androidx.annotation.VisibleForTesting
import androidx.lifecycle.ViewModel
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.SagerNet
import io.nekohasekai.sagernet.bg.proto.NodeTestRunner
import io.nekohasekai.sagernet.bg.proto.TcpPing
import io.nekohasekai.sagernet.bg.proto.UrlTest
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.database.ProfileManager
import io.nekohasekai.sagernet.database.ProxyEntity
import io.nekohasekai.sagernet.database.SagerDatabase
import io.nekohasekai.sagernet.ktx.Logs
import io.nekohasekai.sagernet.ktx.readableMessage
import io.nekohasekai.sagernet.plugin.PluginManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentLinkedQueue

/**
 * 批 A-2：Activity 级的批量测速执行方（URL 测试 / TCP Ping），离开节点页视图生命周期：
 * 旋转重建、切到订阅页再回来都不取消，只有「停止」、退出应用（Activity finishing → [onCleared]）才取消。
 *
 * - 作用域是自有 `CoroutineScope(SupervisorJob() + Dispatchers.Default)`（不新增 lifecycle-viewmodel-ktx 依赖，
 *   不用已弃用的 GlobalScope 包装 runOnDefaultDispatcher）。
 * - 逐节点写数据库 + `ProfileManager.postUpdate` 与原实现一致；URLTestTrace 日志保留。
 * - 成功、失败、停止、异常都走同一个 [finish]（幂等），在那里复位 `DataStore.runningTest`。
 * - 面板通过 [addListener] 订阅；运行中每 [TICK_MS] 在主线程通知一次（节流），开始/结束立即通知。
 */
class NodeTestViewModel : ViewModel() {

    enum class Event { STARTED, PROGRESS, FINISHED, STOPPED, DISMISSED }

    fun interface Listener {
        @MainThread fun onNodeTestChanged(event: Event)
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val main = Handler(Looper.getMainLooper())
    private val listeners = LinkedHashSet<Listener>()
    private var job: Job? = null
    private var ticker: Job? = null
    private var completion = CompletableDeferred<Unit>().apply { complete(Unit) }

    @Volatile private var current: NodeTestBatch? = null

    /** 面板是否展开（收起 = 折叠成底部一行条，批次继续）；保存在 ViewModel 里以便旋转后恢复。 */
    var expanded = true

    val hasBatch get() = current != null
    val isRunning get() = job?.isActive == true

    fun snapshot(now: Long = System.currentTimeMillis()): NodeTestBatch.Snapshot? = current?.snapshot(now)

    /** 仅本次按延迟排序：交给列表展示用，不写设置或数据库。 */
    fun orderByDelay(ids: List<Long>): List<Long> = current?.orderByDelay(ids) ?: ids

    /**
     * URL 测试。[targetIds] 为空时沿用原逻辑：当前分组（或「全部」页签里所有未禁用分组）的节点；
     * 非空时按传入顺序去重，过滤掉不存在的与已禁用分组的节点。已有测速在跑时返回 false。
     */
    @MainThread
    fun startUrlTest(label: String, isAll: Boolean, groupId: Long, targetIds: List<Long>? = null): Boolean =
        start(NodeTestBatch.Kind.URL_TEST, label, isAll, groupId, targetIds, null)

    /** TCP Ping；不支持的节点（`TcpPing.supports` 为假）标为跳过，不计失败。 */
    @MainThread
    fun startTcpPing(label: String, isAll: Boolean, groupId: Long, targetIds: List<Long>? = null): Boolean =
        start(NodeTestBatch.Kind.TCP_PING, label, isAll, groupId, targetIds, null)

    /** 仅供插桩测试：用假探测函数跑一轮，不联网。 */
    @VisibleForTesting
    @MainThread
    fun startForTest(label: String, targetIds: List<Long>, probe: suspend (ProxyEntity) -> Int): Boolean =
        start(NodeTestBatch.Kind.URL_TEST, label, false, 0L, targetIds) { probe }

    /** 「重试失败 (N)」：以上一轮失败项开全新一轮。 */
    @MainThread
    fun retryFailed(): Boolean {
        val last = current ?: return false
        if (job != null) return false
        val ids = last.failedIds().takeIf { it.isNotEmpty() } ?: return false
        return start(last.kind, last.label, false, 0L, ids, null)
    }

    /** 停止：保留已写入的结果，未测的计为跳过。 */
    @MainThread
    fun stop() {
        job?.cancel()
    }

    /** 关闭已结束的面板：只清空内存中的本轮快照，不改数据库里的测速结果。 */
    @MainThread
    fun dismissFinished() {
        if (job != null) return
        current = null
        expanded = true
        notify(Event.DISMISSED)
    }

    /** 本轮测速失败的节点 id（批 B-2 链式任务「删除失效节点」用）；没有批次时为空。 */
    fun failedIds(): List<Long> = current?.failedIds().orEmpty()

    /** 等当前批次结束（没有批次时立即返回）；供批 B 的订阅更新链使用。 */
    suspend fun awaitCompletion() = completion.await()

    /**
     * 测速锁兜底：`DataStore.runningTest` 为真、却既没有本 ViewModel 的批次也没有 [otherOwner]
     * （节点页的单独测速）持有时，复位为假。进程重启后它本就是 false（内存字段）。
     */
    @MainThread
    fun reconcileLock(otherOwner: Boolean) {
        val running = DataStore.runningTest
        if (running && !NodeTestLock.reconcile(running, job != null || otherOwner)) {
            Logs.w("NodeTest: stale runningTest lock released")
            DataStore.runningTest = false
        }
    }

    @MainThread
    fun addListener(listener: Listener) {
        listeners.add(listener)
    }

    @MainThread
    fun removeListener(listener: Listener) {
        listeners.remove(listener)
    }

    private fun notify(event: Event) {
        listeners.toList().forEach { it.onNodeTestChanged(event) }
    }

    @MainThread
    private fun start(
        kind: NodeTestBatch.Kind,
        label: String,
        isAll: Boolean,
        groupId: Long,
        targetIds: List<Long>?,
        probeOverride: (() -> suspend (ProxyEntity) -> Int)?,
    ): Boolean {
        // job 只在主线程的 finish 收尾里清空，因此上一轮收尾完成前不会开新一轮。
        if (job != null || DataStore.runningTest) return false
        DataStore.runningTest = true
        val startedAt = System.currentTimeMillis()
        // 加载目标前先放一个空批次，面板立即出现。
        current = NodeTestBatch(emptyList(), kind, label, startedAt)
        expanded = true
        completion = CompletableDeferred()
        val j = scope.launch(start = CoroutineStart.LAZY) {
            run(kind, label, isAll, groupId, targetIds, startedAt, probeOverride)
        }
        job = j
        j.invokeOnCompletion { cause -> finish(j, cause) }
        notify(Event.STARTED)
        startTicker()
        j.start()
        return true
    }

    private fun startTicker() {
        ticker?.cancel()
        ticker = scope.launch(Dispatchers.Main) {
            while (isActive) {
                delay(TICK_MS)
                if (isRunning) notify(Event.PROGRESS)
            }
        }
    }

    /** 唯一结束路径（任意线程调用，幂等）。 */
    private fun finish(j: Job, cause: Throwable?) {
        val batch = current
        val stopped = cause != null || (batch != null && batch.done < batch.total)
        val now = System.currentTimeMillis()
        if (stopped) batch?.cancel(now) else batch?.finish(now)
        // 先复位锁（与原 trackBatchTest 相同：不依赖可能已取消的 UI 协程）。
        DataStore.runningTest = false
        main.post {
            if (job !== j) return@post
            job = null
            ticker?.cancel()
            ticker = null
            completion.complete(Unit)
            notify(if (stopped) Event.STOPPED else Event.FINISHED)
        }
    }

    private suspend fun run(
        kind: NodeTestBatch.Kind,
        label: String,
        isAll: Boolean,
        groupId: Long,
        targetIds: List<Long>?,
        startedAt: Long,
        probeOverride: (() -> suspend (ProxyEntity) -> Int)?,
    ) {
        try {
            val profiles = withContext(Dispatchers.IO) { loadTargets(isAll, groupId, targetIds) }
            val batch = NodeTestBatch(profiles.map { NodeTestBatch.Target(it.id, it.displayName()) }, kind, label, startedAt)
            val candidates = if (kind == NodeTestBatch.Kind.TCP_PING && probeOverride == null) {
                val (supported, unsupported) = profiles.partition { TcpPing.supports(it) }
                unsupported.forEach { batch.markSkipped(it.id) }
                if (unsupported.isNotEmpty()) main.post {
                    Toast.makeText(SagerNet.application, R.string.tcp_rtt_udp_unavailable, Toast.LENGTH_LONG).show()
                }
                supported
            } else profiles
            current = batch
            val isUrl = kind == NodeTestBatch.Kind.URL_TEST
            val workers = if (isUrl) {
                DataStore.connectionTestConcurrent.coerceIn(1, NodeTestRunner.CONCURRENCY)
            } else {
                DataStore.connectionTestConcurrent.coerceIn(1, 4)
            }
            if (isUrl) Logs.d(
                "URLTestTrace batch=start isAll=$isAll groupId=$groupId targets=${targetIds?.size ?: -1} " +
                    "concurrent=${DataStore.connectionTestConcurrent} timeout=${NodeTestRunner.resolveTimeoutMs()}ms " +
                    "link=${NodeTestRunner.DEFAULT_URL} serviceState=${DataStore.serviceState} " +
                    "currentProfile=${DataStore.currentProfile} network=${SagerNet.underlyingNetwork}"
            ) else Logs.d("TcpPingTrace batch=start isAll=$isAll groupId=$groupId")
            Logs.d("NodeTestTrace batch=loaded profiles=${profiles.size} tested=${candidates.size}")
            val queue = ConcurrentLinkedQueue(candidates)
            val tcpPing = if (isUrl) null else TcpPing()
            coroutineScope {
                repeat(workers) { workerId ->
                    launch(Dispatchers.IO) {
                        val probe = probeOverride?.invoke() ?: if (tcpPing == null) urlProbe() else tcpProbe(tcpPing)
                        while (isActive) {
                            val profile = queue.poll() ?: break
                            batch.markRunning(profile.id)
                            testOne(profile, workerId, isUrl, probe, batch)
                        }
                    }
                }
            }
            Logs.d("NodeTestTrace batch=finished profiles=${profiles.size}")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // 结束走 finish()：未测完的计为跳过并显示「已停止」。
            Logs.w(e)
        }
    }

    private suspend fun testOne(
        profile: ProxyEntity,
        workerId: Int,
        isUrl: Boolean,
        probe: suspend (ProxyEntity) -> Int,
        batch: NodeTestBatch,
    ) {
        profile.status = 0
        profile.ping = 0
        profile.error = null
        if (isUrl) Logs.d(
            "URLTestTrace batch=dispatch worker=$workerId profileId=${profile.id} " +
                "profile=${profile.displayName()} isCurrent=${profile.id == DataStore.currentProfile}"
        )
        try {
            val result = probe(profile)
            profile.status = 1
            profile.ping = result
            profile.error = null
            Logs.d("${if (isUrl) "URLTest" else "TcpPing"} ${profile.displayName()}: done, ping=${result}ms")
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (e: PluginManager.PluginNotFoundException) {
            profile.status = 2
            profile.error = e.readableMessage
        } catch (e: Exception) {
            profile.status = if (!isUrl && e is UnsupportedOperationException) 2 else 3
            profile.error = e.readableMessage
            Logs.w(
                "${if (isUrl) "URLTestTrace" else "TcpPingTrace"} batch=result worker=$workerId profileId=${profile.id} " +
                    "profile=${profile.displayName()} failed error=${e.readableMessage}"
            )
        }
        try {
            profile.lastTestedAt = System.currentTimeMillis()
            SagerDatabase.proxyDao.updatePingResult(profile.id, profile.status, profile.ping, profile.error, profile.lastTestedAt)
            ProfileManager.postUpdate(profile, false)
        } catch (e: Exception) {
            Logs.w(e)
        }
        if (profile.status == 1) {
            batch.markOk(profile.id, profile.ping)
        } else {
            batch.markFailed(profile.id, NodeTestBatch.classify(null, profile.error))
        }
    }

    /** 每个 worker 一个 UrlTest（与原实现一致：不在后台进程里）。 */
    private fun urlProbe(): suspend (ProxyEntity) -> Int {
        val urlTest = UrlTest(NodeTestRunner.DEFAULT_URL)
        return { profile -> urlTest.doTest(profile) }
    }

    private fun tcpProbe(tcpPing: TcpPing): suspend (ProxyEntity) -> Int = { profile -> tcpPing.doTest(profile) }

    private fun loadTargets(isAll: Boolean, groupId: Long, targetIds: List<Long>?): List<ProxyEntity> {
        if (targetIds != null) {
            return targetIds.distinct().mapNotNull { SagerDatabase.proxyDao.getById(it) }
                .filter { !DataStore.isGroupDisabled(it.groupId) }
        }
        return if (isAll) {
            SagerDatabase.proxyDao.getAll().filter { !DataStore.isGroupDisabled(it.groupId) }
        } else {
            if (DataStore.isGroupDisabled(groupId)) emptyList() else SagerDatabase.proxyDao.getByGroup(groupId)
        }
    }

    override fun onCleared() {
        job?.cancel()
        scope.cancel()
        // scope 取消后 finish() 仍会由 invokeOnCompletion 调用并复位 runningTest。
        super.onCleared()
    }

    companion object {
        const val TICK_MS = 500L
    }
}
