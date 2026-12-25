// @author 雾晚
package io.nekohasekai.sagernet.bg

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 复审 #6：诊断导出失败保留稳定错误码与底层原因（wanboxctl 的 error + detail）。 */
class ModuleCommandErrorTest {
    // 与 rootmodule/cmd/wanboxctl printDiagnosticsError 的真实输出同形。
    private val publishFailed = """{"error":"diagnostics_publish_failed","detail":"rename: invalid argument; exclusive create: open /storage/emulated/0/Download/wanbox-diagnostics-x.tar.gz: permission denied"}"""

    @Test fun publishFailureKeepsCodeAndUnderlyingCause() {
        val error = ModuleCommandError.fromResult(JSONObject(publishFailed))!!
        assertEquals("diagnostics_publish_failed", error.code)
        assertTrue(error.detail, error.detail.endsWith("permission denied"))
        // 稳定码仍是 message 的冒号前缀：RootModuleClient.safeError 取 substringBefore(':')。
        assertEquals("diagnostics_publish_failed", error.message!!.substringBefore(':'))
        assertTrue(error.message!!.contains("exclusive create"))
    }

    @Test fun unsafeCodeIsFoldedButDetailIsKeptAndSanitized() {
        val error = ModuleCommandError.fromResult(JSONObject(mapOf("error" to "Bad Code!", "detail" to "line1\nline2" + "y".repeat(2000))))!!
        assertEquals("module_operation_failed", error.code)
        assertTrue(error.detail.startsWith("line1 line2"))
        assertTrue(error.detail.length <= 512)
    }

    @Test fun successAndTokenOnlyResults() {
        assertNull(ModuleCommandError.fromResult(JSONObject("""{"missing":[]}""")))
        val token = ModuleCommandError.fromResult(JSONObject("""{"error":"diagnostics_target_exists"}"""))!!
        assertEquals("diagnostics_target_exists", token.message)
        assertEquals("", token.detail)
    }
}
