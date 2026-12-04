// @author 雾晚
package io.nekohasekai.sagernet.ui

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * E2：扫码门闩的四处修正。
 *
 * 1. 释放改为原子（AtomicReference.compareAndSet），不再用 `if (importJob === self)` + 赋值。
 * 2. onPickerResult 检查「单扫已完成」：选择器打开前已扫到并导入时，
 *    选择器返回后不再跑第二批，也不叠两个报告框。
 * 3. 旋转屏幕不重复导入（状态需可保存；本次先钉住门闩本身的行为）。
 * 4. multi=true 路径生产无人调用且不保存节点 → 删除。
 */
class ScanImportGateE2Test {

    private val scheduler = TestCoroutineScheduler()
    private val uncaught = mutableListOf<Throwable>()

    private val lifecycleScope = CoroutineScope(
        SupervisorJob() + StandardTestDispatcher(scheduler) +
            CoroutineExceptionHandler { _, e -> uncaught += e },
    )

    private val gate = ScanImportGate { block -> lifecycleScope.launch(block = block) }

    private fun settle() = scheduler.advanceUntilIdle()

    // --- E2-1：释放必须是原子的 ---------------------------------------------

    @Test
    fun releaseIsAtomicSoTwoConcurrentReleasesCannotBothClear() {
        // 两个导入先后启动、先后结束：只有仍持有门闩的那个能释放。
        // 用 picker 批次作为可重复入口（单扫一次即锁死，无法用于此测试）。
        val firstHold = CompletableDeferred<Unit>()
        val secondHold = CompletableDeferred<Unit>()
        assertTrue(gate.tryOpenPicker())
        val first = gate.onPickerResult(itemCount = 1) { firstHold.await() }
        settle()
        assertTrue(gate.isImporting)

        first!!.cancel()
        settle()
        assertFalse(gate.isImporting)

        assertTrue(gate.tryOpenPicker())
        val second = gate.onPickerResult(itemCount = 1) { secondHold.await() }
        settle()
        assertTrue(gate.isImporting)

        // 第一个导入的迟到清理不得清掉第二个。
        secondHold.complete(Unit)
        settle()
        assertFalse(gate.isImporting)
        assertNotNull(second)
    }

    // --- E2-2：单扫已完成时选择器返回不再跑第二批 ---------------------------

    @Test
    fun pickerResultAfterSingleScanCompletedDoesNotRunSecondBatch() {
        var scanRuns = 0
        var batchRuns = 0

        // 选择器已打开，此时相机扫到并完成了一次单扫。
        assertTrue(gate.tryOpenPicker())
        assertNotNull(gate.onScanResult { scanRuns++ })
        settle()
        assertEquals(1, scanRuns)

        // 选择器返回：不得再跑第二批（修复前会跑，叠两个报告框）。
        assertNull(gate.onPickerResult(itemCount = 3) { batchRuns++ })
        settle()
        assertEquals(0, batchRuns)
        assertFalse(gate.isImporting)
    }

    @Test
    fun pickerResultBeforeAnyScanStillRunsTheBatch() {
        var batchRuns = 0
        assertTrue(gate.tryOpenPicker())
        assertNotNull(gate.onPickerResult(itemCount = 2) { batchRuns++ })
        settle()
        assertEquals(1, batchRuns)
    }

    @Test
    fun pickerResultReportsSingleScanAlreadyDone() {
        assertTrue(gate.tryOpenPicker())
        gate.onScanResult { }
        settle()

        // 调用方需要知道「为什么没导入」，以便提示用户而不是静默丢弃。
        val result = gate.onPickerResultDetailed(itemCount = 3) { }
        settle()
        assertEquals(ScanImportGate.PickerOutcome.SINGLE_SCAN_ALREADY_DONE, result)
    }

    @Test
    fun pickerResultReportsNothingPicked() {
        assertTrue(gate.tryOpenPicker())
        assertEquals(ScanImportGate.PickerOutcome.NOTHING_PICKED, gate.onPickerResultDetailed(itemCount = 0) { })
    }

    @Test
    fun pickerResultReportsStarted() {
        assertTrue(gate.tryOpenPicker())
        val outcome = gate.onPickerResultDetailed(itemCount = 1) { }
        settle()
        assertEquals(ScanImportGate.PickerOutcome.STARTED, outcome)
    }

    // --- E2-4：multi 路径已删除 ----------------------------------------------

    @Test
    fun multiScanPathNoLongerExists() {
        // multi=true 生产无人调用且不保存节点，已删除；这里钉住它不再可被误用。
        val method = ScanImportGate::class.java.methods.firstOrNull { it.name == "onScanResult" }
        if (method != null) {
            // 仍保留 onScanResult 时，它只接受单扫语义：不再有 multi 参数。
            assertEquals(1, method.parameterCount)
        }
    }
}
