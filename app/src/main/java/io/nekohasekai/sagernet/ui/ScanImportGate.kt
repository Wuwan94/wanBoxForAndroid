// @author 雾晚
package io.nekohasekai.sagernet.ui

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.job
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Single-flight latch for [ScannerActivity]: the photo picker, the picker's
 * image-batch import and camera-scan imports share it, so at most one import
 * runs at a time and a scan can never start a competing import or finish the
 * Activity under a running batch.
 *
 * Threading: every entry point is called on the main thread (click listener,
 * activity-result callback, the scanner's LiveData observer). Only the release
 * at the end of an import runs on the import's own dispatcher, hence @Volatile.
 *
 * @param launch starts an import coroutine (the Activity's lifecycle-bound IO launcher).
 */
internal class ScanImportGate(
    private val launch: (suspend CoroutineScope.() -> Unit) -> Job,
) {

    /** True between launching the image picker and its result callback. */
    private var pickerOpen = false

    /** Set by the first single (non-multi) scan; one single scan per Activity. */
    private val finished = AtomicBoolean(false)

    /** The one import (image batch or single scan) currently running, if any. */
    @Volatile
    private var importJob: Job? = null

    val isImporting: Boolean get() = importJob?.isActive == true

    /**
     * Photo-library button tapped. Returns true when the caller must launch the
     * picker now; false while a picker is open, an import runs, or a single scan
     * already took this Activity.
     */
    fun tryOpenPicker(): Boolean {
        if (pickerOpen || finished.get() || isImporting) return false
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
     * returns null when nothing was picked or another import is already running
     * (that import's state is never touched).
     */
    fun onPickerResult(itemCount: Int, import: suspend CoroutineScope.() -> Unit): Job? {
        pickerOpen = false
        if (isImporting) return null
        if (itemCount == 0) return null
        return start(import)
    }

    /**
     * Camera produced a scan result. Starts [import] and returns its job, or null
     * when an import is running or (for a single scan) a single scan already ran.
     */
    fun onScanResult(multi: Boolean, import: suspend CoroutineScope.() -> Unit): Job? {
        if (isImporting) return null
        if (!multi && finished.getAndSet(true)) return null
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
                if (importJob === self) importJob = null
            }
        }
        importJob = job
        return job
    }
}
