// @author 雾晚
package io.nekohasekai.sagernet.ui

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.job
import java.util.concurrent.atomic.AtomicReference

/**
 * Single-flight latch for [ScannerActivity]: the photo picker, the picker's
 * image-batch import and camera-scan imports share it, so at most one import
 * runs at a time and a scan can never start a competing import or finish the
 * Activity under a running batch.
 *
 * Threading: every entry point is called on the main thread (click listener,
 * activity-result callback, the scanner's LiveData observer). Only the release
 * at the end of an import runs on the import's own dispatcher.
 *
 * E2 修正：
 * - 释放改为 AtomicReference.compareAndSet：修复前 `if (importJob === self) importJob = null`
 *   是「读-判断-写」，两个并发释放可能都通过判断。
 * - onPickerResult 检查「单扫已完成」：选择器打开前已扫到并导入时，
 *   选择器返回后不再跑第二批，并给出 PickerOutcome 让调用方提示用户，
 *   不再静默丢弃或叠两个报告框。
 * - multi=true 的扫码路径生产无人调用且不保存节点，已删除（E2 要求二选一，
 *   这里选删除：补保存逻辑等于新增一条无人使用的功能）。
 *
 * @param launch starts an import coroutine (the Activity's lifecycle-bound IO launcher).
 */
internal class ScanImportGate(
    private val launch: (suspend CoroutineScope.() -> Unit) -> Job,
) {

    /** Why a picker result did or did not start an import. */
    enum class PickerOutcome {
        /** The batch import was started. */
        STARTED,

        /** The user picked nothing. */
        NOTHING_PICKED,

        /** Another import is already running; its state was not touched. */
        IMPORT_RUNNING,

        /** A single scan already completed this Activity; the batch is dropped. */
        SINGLE_SCAN_ALREADY_DONE,
    }

    /** True between launching the image picker and its result callback. */
    private var pickerOpen = false

    /** Set by the single scan; one scan per Activity. */
    /** E2：原名 finished 含义不清（什么完成了？），改为 scanned。 */
    private val scanned = java.util.concurrent.atomic.AtomicBoolean(false)

    /** The one import (image batch or single scan) currently running, if any. */
    private val importJob = AtomicReference<Job?>(null)

    val isImporting: Boolean get() = importJob.get()?.isActive == true

    /** E2：旋转屏幕重建后恢复「已扫过一次」，避免同一张码被重复导入。 */
    fun restoreScanned(scanned: Boolean) {
        this.scanned.set(scanned)
    }

    /** E2：当前是否已经扫过一次（供 onSaveInstanceState 落盘）。 */
    val hasScanned: Boolean get() = scanned.get()

    /**
     * Photo-library button tapped. Returns true when the caller must launch the
     * picker now; false while a picker is open, an import runs, or a scan
     * already took this Activity.
     */
    fun tryOpenPicker(): Boolean {
        if (pickerOpen || scanned.get() || isImporting) return false
        pickerOpen = true
        return true
    }

    /**
     * The picker could not be launched (no document picker, or the launch was
     * refused); the caller already told the user. Re-arms the photo button.
     */
    fun onPickerLaunchFailed() {
        pickerOpen = false
    }

    /**
     * Picker returned [itemCount] items. Starts [import] and returns its job, or
     * returns null when nothing was picked, another import is already running
     * (that import's state is never touched), or a single scan already completed.
     */
    fun onPickerResult(itemCount: Int, import: suspend CoroutineScope.() -> Unit): Job? =
        when (onPickerResultDetailed(itemCount, import)) {
            PickerOutcome.STARTED -> importJob.get()
            else -> null
        }

    /**
     * Same decision as [onPickerResult], but reports why nothing was started so
     * the caller can tell the user instead of silently dropping the selection.
     */
    fun onPickerResultDetailed(
        itemCount: Int,
        import: suspend CoroutineScope.() -> Unit,
    ): PickerOutcome {
        pickerOpen = false
        if (itemCount == 0) return PickerOutcome.NOTHING_PICKED
        // E2：单扫已完成时不再跑第二批——修复前这里只查 isImporting，
        // 单扫结束后 isImporting 为 false，于是第二批照跑，叠出两个报告框。
        if (scanned.get()) return PickerOutcome.SINGLE_SCAN_ALREADY_DONE
        if (isImporting) return PickerOutcome.IMPORT_RUNNING
        start(import)
        return PickerOutcome.STARTED
    }

    /**
     * Camera produced a scan result. Starts [import] and returns its job, or null
     * when an import is running or a scan already ran.
     */
    fun onScanResult(import: suspend CoroutineScope.() -> Unit): Job? {
        if (isImporting) return null
        if (scanned.getAndSet(true)) return null
        return start(import)
    }

    private fun start(import: suspend CoroutineScope.() -> Unit): Job {
        val job = launch {
            val self = coroutineContext.job
            try {
                import()
            } finally {
                // Only the import that holds the latch may release it: a cancelled
                // import still finishing its cleanup must not clear a newer one.
                // E2：compareAndSet 让「读-判断-写」成为原子操作。
                importJob.compareAndSet(self, null)
            }
        }
        importJob.set(job)
        return job
    }
}
