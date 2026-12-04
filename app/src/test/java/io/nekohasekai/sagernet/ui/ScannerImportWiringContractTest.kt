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
 */
class ScannerImportWiringContractTest {

    private val activity =
        File("src/main/java/io/nekohasekai/sagernet/ui/ScannerActivity.kt").readText().replace("\r\n", "\n")

    @Test
    fun everyEntryPointGoesThroughTheSharedGate() {
        assertTrue(activity.contains("private val importGate = ScanImportGate {"))
        assertTrue(activity.contains("importGate.tryOpenPicker()"))
        assertTrue(activity.contains("importGate.onPickerResult(uris.size)"))
        assertTrue(activity.contains("importGate.onScanResult(multi)"))
    }

    @Test
    fun activityKeepsNoLatchStateOfItsOwn() {
        assertFalse(activity.contains("pickerOpen"))
        assertFalse(activity.contains("importJob"))
        assertFalse(activity.contains("AtomicBoolean"))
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
}
