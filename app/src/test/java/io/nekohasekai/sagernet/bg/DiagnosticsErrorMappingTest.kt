// @author 雾晚
package io.nekohasekai.sagernet.bg

import io.nekohasekai.sagernet.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.IOException

/** 复审 #6：诊断导出错误码有专属文案，带空格/冒号的底层原因不会让稳定码退化。 */
class DiagnosticsErrorMappingTest {
    @Test fun diagnosticsCodesHaveDedicatedMessages() {
        for (code in listOf("diagnostics_target_exists", "diagnostics_publish_failed", "diagnostics_destination_unavailable",
            "diagnostics_target_not_regular", "diagnostics_invalid_request", "diagnostics_export_failed",
            "diagnostics_dir_sync_failed")) {
            assertNotEquals(code, R.string.root_module_action_failed, RootModuleErrors.resource(code))
        }
    }

    @Test fun stableCodeSurvivesDetailWithSpacesAndColons() {
        val error = ModuleCommandError("diagnostics_publish_failed",
            "rename: invalid argument; exclusive create: open /storage/emulated/0/Download/x y.tar.gz: permission denied")
        assertEquals("diagnostics_publish_failed", RootModuleClient.safeError(error))
        assertEquals(error.detail, RootModuleErrors.detail(IOException("wrapped", error)))
        assertNull(RootModuleErrors.detail(IOException("diagnostics_target_exists")))
    }
}
