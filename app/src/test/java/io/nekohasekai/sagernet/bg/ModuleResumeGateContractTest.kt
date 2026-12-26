// @author 雾晚
package io.nekohasekai.sagernet.bg

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 复审 #5：RESUME（主界面切换、enableService、智能自动停止通知的「恢复」）此前直接下发
 * `resume`，绕过 startOrReloadLocked 的 configProtocol/模块码配套校验。现在所有 resume
 * 只能经 resumeLocked 下发，且 resumeLocked 先 requireCompatible 再发命令。
 */
class ModuleResumeGateContractTest {
    private val client = File("src/main/java/io/nekohasekai/sagernet/bg/RootModuleClient.kt").readText()

    @Test fun resumeCommandIsSentFromExactlyOneGatedPlace() {
        assertEquals("resume must have a single sender", 1, Regex("""call\("resume"\)""").findAll(client).count())
        val gate = client.substringAfter("private suspend fun resumeLocked(").substringBefore("\n    }\n")
        assertTrue("resumeLocked must exist and send resume", gate.contains("call(\"resume\")"))
        assertTrue("bundle check must precede resume",
            gate.indexOf("RootModuleBundle.requireCompatible(") in 0 until gate.indexOf("call(\"resume\")"))
    }

    @Test fun everyResumeEntryUsesTheGate() {
        val toggle = client.substringAfter("ServiceToggleAction.RESUME ->").substringBefore("\n")
        assertTrue(toggle, toggle.contains("resumeLocked(status)"))
        val enable = client.substringAfter("internal suspend fun enableService()").substringBefore("\n    }\n")
        assertTrue(enable, enable.contains("resumeLocked(status)"))
        val public = client.substringAfter("suspend fun resume()").substringBefore("\n")
        assertTrue(public, public.contains("resumeLocked("))
        // 通知「恢复」经 RootModuleClient.resume() 进入同一 gate。
        val receiver = File("src/main/java/io/nekohasekai/sagernet/bg/SmartAutoStopReceiver.kt").readText()
        assertTrue(receiver.contains("override suspend fun resume() { RootModuleClient.resume() }"))
    }
}
