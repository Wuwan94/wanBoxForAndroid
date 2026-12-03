// @author 雾晚
package io.nekohasekai.sagernet.ui

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ScannerActivity's single-flight latch (photo picker, image-batch import and
 * camera scans share one [ScanImportGate]). Imports run on a virtual-time test
 * dispatcher and are held open with [CompletableDeferred] signals, so every
 * interleaving below is deterministic: no sleeps, no real threads.
 */
class ScanImportGateTest {

    private val scheduler = TestCoroutineScheduler()
    private val uncaught = mutableListOf<Throwable>()

    /** Stands in for the Activity's lifecycleScope (SupervisorJob, async dispatcher). */
    private val lifecycleScope = CoroutineScope(
        SupervisorJob() + StandardTestDispatcher(scheduler) +
            CoroutineExceptionHandler { _, e -> uncaught += e },
    )

    private val gate = ScanImportGate { block -> lifecycleScope.launch(block = block) }

    private fun settle() = scheduler.advanceUntilIdle()

    // --- concurrent / rapid repeated triggers -------------------------------

    @Test
    fun rapidRepeatedSingleScansStartExactlyOneImport() {
        val hold = CompletableDeferred<Unit>()
        var runs = 0

        val first = gate.onScanResult(multi = false) { runs++; hold.await() }
        // The camera keeps delivering the same code every frame.
        val repeats = (1..5).map { gate.onScanResult(multi = false) { runs++ } }
        settle()

        assertNotNull(first)
        assertTrue(repeats.all { it == null })
        assertEquals(1, runs)
        assertTrue(gate.isImporting)

        hold.complete(Unit)
        settle()
        assertFalse(gate.isImporting)
        // One single scan per Activity: later frames stay rejected after it ends.
        assertNull(gate.onScanResult(multi = false) { runs++ })
        settle()
        assertEquals(1, runs)
    }

    @Test
    fun multiScansStaySingleFlightButAreNotOneShot() {
        val hold = CompletableDeferred<Unit>()
        var runs = 0

        assertNotNull(gate.onScanResult(multi = true) { runs++; hold.await() })
        assertNull(gate.onScanResult(multi = true) { runs++ })
        settle()
        assertEquals(1, runs)

        hold.complete(Unit)
        settle()
        assertNotNull(gate.onScanResult(multi = true) { runs++ })
        settle()
        assertEquals(2, runs)
    }

    @Test
    fun secondPickerTapWhilePickerIsOpenIsRejected() {
        assertTrue(gate.tryOpenPicker())
        assertFalse(gate.tryOpenPicker())
    }

    @Test
    fun pickerTapWhileScanImportRunsIsRejected() {
        val hold = CompletableDeferred<Unit>()
        gate.onScanResult(multi = true) { hold.await() }
        settle()

        assertFalse(gate.tryOpenPicker())

        hold.complete(Unit)
        settle()
        assertTrue(gate.tryOpenPicker())
    }

    @Test
    fun pickerTapAfterSingleScanIsRejectedEvenOnceTheScanEnded() {
        gate.onScanResult(multi = false) { }
        settle()

        assertFalse(gate.isImporting)
        assertFalse(gate.tryOpenPicker())
    }

    @Test
    fun scanDuringPickerBatchNeitherStartsAnImportNorDisturbsTheBatch() {
        val hold = CompletableDeferred<Unit>()
        var scanRuns = 0
        assertTrue(gate.tryOpenPicker())
        val batch = gate.onPickerResult(itemCount = 3) { hold.await() }
        settle()

        assertNull(gate.onScanResult(multi = false) { scanRuns++ })
        assertNull(gate.onScanResult(multi = true) { scanRuns++ })
        settle()

        assertEquals(0, scanRuns)
        assertTrue(batch!!.isActive)
        assertTrue(gate.isImporting)
        assertFalse(gate.tryOpenPicker())
    }

    @Test
    fun pickerResultWhileScanImportRunsIsDroppedWithoutTouchingThatImport() {
        // A scan can land between the tap and the picker covering the camera.
        val hold = CompletableDeferred<Unit>()
        var batchRuns = 0
        assertTrue(gate.tryOpenPicker())
        val scan = gate.onScanResult(multi = false) { hold.await() }
        settle()

        assertNull(gate.onPickerResult(itemCount = 2) { batchRuns++ })
        settle()

        assertEquals(0, batchRuns)
        assertTrue(scan!!.isActive)
        assertTrue(gate.isImporting)

        hold.complete(Unit)
        settle()
        assertFalse(gate.isImporting)
    }

    // --- every terminal path releases the latch ------------------------------

    @Test
    fun pickerThatCannotLaunchReArmsThePhotoButton() {
        // No document picker on the device: no result callback will ever come.
        assertTrue(gate.tryOpenPicker())
        gate.onPickerLaunchFailed()

        assertFalse(gate.isImporting)
        assertTrue(gate.tryOpenPicker())
    }

    @Test
    fun cancelledPickerSelectionReleasesThePickerLatch() {
        assertTrue(gate.tryOpenPicker())
        assertNull(gate.onPickerResult(itemCount = 0) { error("empty selection must not import") })
        settle()

        assertFalse(gate.isImporting)
        assertTrue(gate.tryOpenPicker())
    }

    @Test
    fun finishedBatchReleasesTheLatch() {
        var runs = 0
        assertTrue(gate.tryOpenPicker())
        assertNotNull(gate.onPickerResult(itemCount = 4) { runs++ })
        settle()

        assertEquals(1, runs)
        assertFalse(gate.isImporting)
        assertTrue(gate.tryOpenPicker())
    }

    @Test
    fun failedImportReleasesTheLatch() {
        assertTrue(gate.tryOpenPicker())
        gate.onPickerResult(itemCount = 1) { throw IllegalStateException("decoder blew up") }
        settle()

        assertEquals(listOf("decoder blew up"), uncaught.map { it.message })
        assertFalse(gate.isImporting)
        assertTrue(gate.tryOpenPicker())
    }

    @Test
    fun cancelledImportReleasesTheLatch() {
        val never = CompletableDeferred<Unit>()
        assertTrue(gate.tryOpenPicker())
        val batch = gate.onPickerResult(itemCount = 2) { never.await() }
        settle()
        assertTrue(gate.isImporting)

        batch!!.cancel()
        settle()

        assertTrue(uncaught.isEmpty())
        assertFalse(gate.isImporting)
        assertTrue(gate.tryOpenPicker())
    }

    @Test
    fun importThatEndsBeforeLaunchReturnsDoesNotHoldTheLatch() {
        // An import can finish on its dispatcher before the main thread records its job.
        val eagerGate = ScanImportGate { block ->
            CoroutineScope(Dispatchers.Unconfined).launch(block = block)
        }
        assertTrue(eagerGate.tryOpenPicker())
        val job = eagerGate.onPickerResult(itemCount = 1) { }

        assertTrue(job!!.isCompleted)
        assertFalse(eagerGate.isImporting)
        assertTrue(eagerGate.tryOpenPicker())
    }

    // --- late callbacks of an old import ---------------------------------------

    @Test
    fun lateCleanupOfCancelledImportDoesNotReleaseTheNextImport() {
        val oldCleanupDone = CompletableDeferred<Unit>()
        val newHold = CompletableDeferred<Unit>()
        var newRuns = 0
        var extraRuns = 0

        val old = gate.onScanResult(multi = true) {
            try {
                CompletableDeferred<Unit>().await()
            } finally {
                // Cancelled import still finishing its cleanup off the main thread.
                withContext(NonCancellable) { oldCleanupDone.await() }
            }
        }
        settle()
        old!!.cancel()
        settle()
        assertFalse(old.isActive)

        // The old import is no longer active, so a new one may start...
        val fresh = gate.onScanResult(multi = true) { newRuns++; newHold.await() }
        settle()
        assertNotNull(fresh)
        assertEquals(1, newRuns)

        // ...and the old import's late release must not open the latch under it.
        oldCleanupDone.complete(Unit)
        settle()
        assertTrue(fresh!!.isActive)
        assertTrue(gate.isImporting)
        assertNull(gate.onScanResult(multi = true) { extraRuns++ })
        assertFalse(gate.tryOpenPicker())
        settle()
        assertEquals(0, extraRuns)

        newHold.complete(Unit)
        settle()
        assertFalse(gate.isImporting)
    }
}
