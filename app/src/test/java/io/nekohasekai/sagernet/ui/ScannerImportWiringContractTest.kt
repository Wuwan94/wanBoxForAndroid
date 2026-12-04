// @author 雾晚
package io.nekohasekai.sagernet.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Wiring contract: ScannerActivity's picker, batch import and scans go through
 * the one [ScanImportGate] that ScanImportGateTest exercises, and the Activity
 * keeps no latch state of its own that could drift from it.
 *
 * E2：这里原本还有一条 `assertFalse(activity.contains("AtomicBoolean"))`，
 * 规则过宽——门闩内部用 AtomicBoolean 是正当实现，禁掉它等于禁止正确的并发
 * 写法。已改为只断言「Activity 自己不持有门闩状态」这一真正要防的事。
 */
class ScannerImportWiringContractTest {

    private val activity =
        File("src/main/java/io/nekohasekai/sagernet/ui/ScannerActivity.kt").readText().replace("\r\n", "\n")

    @Test
    fun everyEntryPointGoesThroughTheSharedGate() {
        assertTrue(activity.contains("private val importGate = ScanImportGate {"))
        assertTrue(activity.contains("importGate.tryOpenPicker()"))
        assertTrue(activity.contains("importGate.onPickerResultDetailed(uris.size)"))
        // E2：multi 参数已删除，扫码只走单扫路径。
        assertTrue(activity.contains("importGate.onScanResult {"))
        assertFalse(activity.contains("importGate.onScanResult(multi)"))
    }

    @Test
    fun activityKeepsNoLatchStateOfItsOwn() {
        // 只防「Activity 自己另存一份门闩状态」；门闩内部用什么并发原语不在此列。
        assertFalse(activity.contains("pickerOpen"))
        assertFalse(activity.contains("importJob"))
    }

    @Test
    fun pickerThatCannotLaunchReleasesTheGate() {
        // startFilesForResult swallows ActivityNotFound/SecurityException and only
        // shows a snackbar; without this the photo button stays dead for good.
        assertTrue(
            activity.contains(
                "if (!startFilesForResult(importCodeFile, \"image/*\")) importGate.onPickerLaunchFailed()"
            )
        )
    }

    @Test
    fun multiScanPathIsGone() {
        // E2：multi=true 生产无人调用且不保存节点，已删除。
        assertFalse(activity.contains("onScanResultCallback(result: Result?, multi: Boolean)"))
    }
}
