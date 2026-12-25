// @author 雾晚
package io.nekohasekai.sagernet.database.preference

/**
 * Pure-JVM nested transaction journal: tracks actions deferred until the outermost
 * transaction commits. Rolled back transactions only run rollback callbacks, so
 * preference caches and change listeners never publish uncommitted writes.
 *
 * Thread-local by design: Room's beginTransaction/setTransactionSuccessful/
 * endTransaction are thread-affine and callbacks run on the thread that ends the
 * outermost transaction. Nested inner frames merge into their parent; an inner
 * rollback marks the parent failed so partial inner writes never publish.
 */
class PreferenceTransactionScope {

    private class Frame {
        val actions = LinkedHashMap<String, Pair<() -> Unit, () -> Unit>>()
        var resetCallbacks: Pair<() -> Unit, () -> Unit>? = null
        var success: Boolean = false
        var failed: Boolean = false
    }

    private val stackLocal = ThreadLocal<MutableList<Frame>?>()

    private fun stack(): MutableList<Frame> =
        stackLocal.get() ?: ArrayList<Frame>().also { stackLocal.set(it) }

    fun isInTransaction(): Boolean = stackLocal.get()?.isNotEmpty() == true

    fun begin() {
        stack().add(Frame())
    }

    fun setSuccessful() {
        stackLocal.get()?.lastOrNull()?.success = true
    }

    /**
     * Ends the innermost frame. [committed] = false means the underlying database
     * transaction did not commit (e.g. `endTransaction()` threw): the frame is treated
     * as rolled back even if `setSuccessful()` was called, so only rollback callbacks run.
     */
    fun end(committed: Boolean = true) {
        val frames = stackLocal.get() ?: return
        if (frames.isEmpty()) {
            stackLocal.remove()
            return
        }
        val frame = frames.removeAt(frames.lastIndex)
        if (!committed) frame.failed = true
        if (frames.isNotEmpty()) {
            val parent = frames.last()
            if (!frame.success || frame.failed) parent.failed = true
            if (frame.resetCallbacks != null) parent.resetCallbacks = frame.resetCallbacks
            parent.actions.putAll(frame.actions)
            return
        }
        stackLocal.remove()
        val commit = frame.success && !frame.failed
        if (commit) {
            frame.resetCallbacks?.let { runCatching { it.first() } }
            for (pair in frame.actions.values) runCatching { pair.first() }
        } else {
            for (pair in frame.actions.values) runCatching { pair.second() }
            frame.resetCallbacks?.let { runCatching { it.second() } }
        }
    }

    /** Runs [block] inside a tracked transaction; any thrown exception rolls back deferred effects. */
    fun <T> runInTransaction(block: () -> T): T {
        begin()
        try {
            val result = block()
            setSuccessful()
            return result
        } finally {
            end()
        }
    }

    /** Defers a callback pair under [key]; later writes to the same key in the same tx replace earlier ones. */
    fun deferKeyed(key: String, onCommit: () -> Unit, onRollback: () -> Unit): Boolean {
        val top = stackLocal.get()?.lastOrNull() ?: return false
        top.actions[key] = onCommit to onRollback
        return true
    }

    /** Defers whole-store reset callbacks; runs before per-key commit actions and after rollback key actions. */
    fun deferReset(onCommit: () -> Unit, onRollback: () -> Unit): Boolean {
        val top = stackLocal.get()?.lastOrNull() ?: return false
        top.resetCallbacks = onCommit to onRollback
        return true
    }
}
