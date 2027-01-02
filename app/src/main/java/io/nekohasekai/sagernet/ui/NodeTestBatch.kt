// @author 雾晚
package io.nekohasekai.sagernet.ui

/**
 * 批 A-2：一轮批量测速（URL 测试 / TCP Ping）的纯模型，供底部测速面板渲染。
 *
 * - 只描述「本轮」：每次开始、每次「重试失败」都新建一个实例，绝不混入上一轮结果。
 * - 测速结果本身仍由执行方写数据库；这里只保存计数、延迟与失败分类，**不保存错误原文**，
 *   面板只显示 4 个分类文案（R8）。
 * - 所有修改方法都加锁，工作线程写、主线程读快照 [snapshot]。
 */
class NodeTestBatch(
    targets: List<Target>,
    val kind: Kind,
    val label: String,
    val startedAt: Long,
) {
    enum class Kind { URL_TEST, TCP_PING }
    enum class FailureKind { TIMEOUT, DNS, REFUSED, OTHER }
    enum class State { PENDING, RUNNING, OK, FAILED, SKIPPED }

    data class Target(val id: Long, val name: String)
    data class Fastest(val id: Long, val name: String, val ping: Int)

    /** 面板一次渲染所需的全部数据（不可变）。 */
    data class Snapshot(
        val kind: Kind,
        val label: String,
        val total: Int,
        val ok: Int,
        val failed: Int,
        val skipped: Int,
        val untested: Int,
        val cancelled: Boolean,
        val finished: Boolean,
        val elapsedMs: Long,
        val buckets: List<Int>,
        val median: Int?,
        val fastest: List<Fastest>,
        /** 按 [FailureKind] 顺序：超时、DNS、拒绝、其他。 */
        val failures: List<Int>,
    ) {
        val done get() = ok + failed + skipped
        val failedCount get() = failed
        val hasOk get() = ok > 0
    }

    private val order: List<Target> = targets.distinctBy { it.id }
    private val position = HashMap<Long, Int>().apply { order.forEachIndexed { i, t -> put(t.id, i) } }
    private val states = Array(order.size) { State.PENDING }
    private val pings = IntArray(order.size)
    private val failureKinds = arrayOfNulls<FailureKind>(order.size)
    private var cancelledCount = 0

    @Volatile var cancelled = false; private set
    @Volatile var finishedAt = 0L; private set
    val isFinished get() = finishedAt > 0L

    val total get() = order.size
    val ok get() = count(State.OK)
    val failed get() = count(State.FAILED)
    val skipped get() = count(State.SKIPPED)
    val done get() = ok + failed + skipped
    /** 停止时尚未测完、被标为跳过的数量（「已停止 · 未测 Z」）。 */
    val untested @Synchronized get() = cancelledCount

    fun targetIds(): List<Long> = order.map { it.id }

    @Synchronized fun stateOf(id: Long): State? = position[id]?.let { states[it] }

    @Synchronized private fun count(state: State) = states.count { it == state }

    @Synchronized private fun set(id: Long, state: State, ping: Int = 0, kind: FailureKind? = null) {
        if (isFinished) return // 结束后晚到的结果不改写本轮
        val i = position[id] ?: return
        states[i] = state; pings[i] = ping; failureKinds[i] = kind
    }

    fun markRunning(id: Long) = set(id, State.RUNNING)
    fun markOk(id: Long, ping: Int) = set(id, State.OK, ping = ping)
    fun markFailed(id: Long, kind: FailureKind) = set(id, State.FAILED, kind = kind)
    /** 不计入失败的跳过项（策略组、TCP Ping 不支持的节点）。 */
    fun markSkipped(id: Long) = set(id, State.SKIPPED)

    /** 结束本轮（幂等：只记第一次的时间）。 */
    @Synchronized fun finish(now: Long) {
        if (!isFinished) finishedAt = now
    }

    /** 停止：已测结果保留，未完成的标为跳过并记为「未测」；已结束的批次不受影响。 */
    @Synchronized fun cancel(now: Long) {
        if (isFinished) return
        states.forEachIndexed { i, s ->
            if (s == State.PENDING || s == State.RUNNING) { states[i] = State.SKIPPED; cancelledCount++ }
        }
        cancelled = true
        finish(now)
    }

    fun elapsedMs(now: Long): Long = ((if (isFinished) finishedAt else now) - startedAt).coerceAtLeast(0L)

    /** 10 个桶，边界 ≤50、≤100、≤150、≤200、≤250、≤300、≤500、≤1000、≤2000、>2000（ms）；只统计成功项。 */
    @Synchronized fun buckets(): List<Int> {
        val out = IntArray(BUCKET_COUNT)
        states.forEachIndexed { i, s -> if (s == State.OK) out[bucketOf(pings[i])]++ }
        return out.toList()
    }

    /** 成功项延迟的中位数：奇数个取正中，偶数个取中间两值的平均并向下取整；没有成功项时为 null。 */
    @Synchronized fun median(): Int? {
        val sorted = okPings().sorted()
        if (sorted.isEmpty()) return null
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) / 2
    }

    /** 最快的 [n] 个成功项：延迟升序，相同延迟保持本轮原始顺序。 */
    @Synchronized fun fastest(n: Int = 3): List<Fastest> = order.indices
        .filter { states[it] == State.OK }
        .sortedBy { pings[it] } // sortedBy 是稳定排序
        .take(n)
        .map { Fastest(order[it].id, order[it].name, pings[it]) }

    /** 按 [FailureKind] 顺序的失败计数。 */
    @Synchronized fun failureCounts(): List<Int> {
        val out = IntArray(FailureKind.values().size)
        states.forEachIndexed { i, s -> if (s == State.FAILED) out[(failureKinds[i] ?: FailureKind.OTHER).ordinal]++ }
        return out.toList()
    }

    @Synchronized fun failedIds(): List<Long> = order.indices.filter { states[it] == State.FAILED }.map { order[it].id }

    /**
     * 「按延迟排序（仅本次）」：只返回新的展示顺序，不改入参、不写设置或数据库。
     * 本轮成功的按延迟升序在前（相同延迟保持原顺序），其余（失败 / 跳过 / 不属于本轮）保持原相对顺序在后。
     */
    @Synchronized fun orderByDelay(ids: List<Long>): List<Long> {
        fun okPing(id: Long): Int? = position[id]?.takeIf { states[it] == State.OK }?.let { pings[it] }
        val (fast, rest) = ids.partition { okPing(it) != null }
        return fast.sortedBy { okPing(it) } + rest
    }

    /** 以本轮失败项开启全新一轮（计数、直方图、最快全部重置）。 */
    @Synchronized fun retryFailed(startedAt: Long): NodeTestBatch =
        NodeTestBatch(order.indices.filter { states[it] == State.FAILED }.map { order[it] }, kind, label, startedAt)

    @Synchronized fun snapshot(now: Long) = Snapshot(
        kind = kind, label = label, total = total, ok = ok, failed = failed, skipped = skipped,
        untested = cancelledCount, cancelled = cancelled, finished = isFinished, elapsedMs = elapsedMs(now),
        buckets = buckets(), median = median(), fastest = fastest(3), failures = failureCounts(),
    )

    private fun okPings() = states.indices.filter { states[it] == State.OK }.map { pings[it] }

    companion object {
        const val BUCKET_COUNT = 10
        private val BUCKET_BOUNDS = intArrayOf(50, 100, 150, 200, 250, 300, 500, 1000, 2000)

        fun bucketOf(ping: Int): Int {
            BUCKET_BOUNDS.forEachIndexed { i, bound -> if (ping <= bound) return i }
            return BUCKET_COUNT - 1
        }

        /** 只按稳定码 / 关键字归类（大小写不敏感），界面永不显示原文。 */
        fun classify(code: String?, text: String?): FailureKind {
            val s = listOfNotNull(code, text).joinToString(" ").lowercase()
            return when {
                TIMEOUT_KEYS.any { it in s } -> FailureKind.TIMEOUT
                DNS_KEYS.any { it in s } -> FailureKind.DNS
                REFUSED_KEYS.any { it in s } -> FailureKind.REFUSED
                else -> FailureKind.OTHER
            }
        }

        private val TIMEOUT_KEYS = listOf("timeout", "timed out", "deadline")
        private val DNS_KEYS = listOf("dns", "no such host", "resolve", "lookup")
        private val REFUSED_KEYS = listOf("refused")
    }
}

/** 测速锁兜底：`DataStore.runningTest` 为真却没有任何进行中的批次时，应复位为假。 */
object NodeTestLock {
    fun reconcile(runningTest: Boolean, hasActiveJob: Boolean): Boolean = runningTest && hasActiveJob
}
