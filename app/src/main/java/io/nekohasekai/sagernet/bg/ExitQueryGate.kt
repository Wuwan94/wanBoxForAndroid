package io.nekohasekai.sagernet.bg

import kotlinx.coroutines.Job

/** Exit invalidation retires queued work, cached results and the active transport owner. */
internal class ExitQueryGate(private val switching: () -> Boolean, private val clear: () -> Unit) {
    @Volatile var generation = 0L
        private set
    private var active: Job? = null

    fun invalidate() {
        val retired = synchronized(this) {
            clear()
            generation++
            active.also { active = null }
        }
        retired?.cancel()
    }

    @Synchronized fun admit(expected: Long, job: Job): Boolean {
        if (expected != generation || switching() || active != null || !job.isActive) return false
        active = job
        return true
    }

    @Synchronized fun <T> ifCurrent(expected: Long, action: () -> T): T? =
        if (expected == generation && !switching()) action() else null

    @Synchronized fun release(job: Job) {
        if (active === job) active = null
    }
}
