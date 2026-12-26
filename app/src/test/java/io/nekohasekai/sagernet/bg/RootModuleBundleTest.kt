package io.nekohasekai.sagernet.bg

import io.nekohasekai.sagernet.R
import java.io.File
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class RootModuleBundleTest {
    @Test fun matchingBundlePasses() {
        RootModuleBundle.requireCompatible(2053, RootModuleBundle.CONFIG_PROTOCOL, required = 2053)
        assertTrue(RootModuleBundle.isCompatible(2054, RootModuleBundle.CONFIG_PROTOCOL, required = 2053))
    }

    @Test fun olderModuleCodeIsBlocked() {
        val e = assertThrows(IOException::class.java) {
            RootModuleBundle.requireCompatible(2052, RootModuleBundle.CONFIG_PROTOCOL, required = 2053)
        }
        assertEquals(RootModuleBundle.MISMATCH, e.message)
    }

    @Test fun protocolMismatchOrMissingFieldsFailClosed() {
        assertFalse(RootModuleBundle.isCompatible(2053, RootModuleBundle.CONFIG_PROTOCOL + 1, required = 2053))
        // 旧模块状态不带两个字段 → 解析为 0 → 阻断。
        assertFalse(RootModuleBundle.isCompatible(0, 0, required = 2053))
        assertFalse(RootModuleBundle.isCompatible(2053, 0, required = 2053))
    }

    @Test fun requiredModuleVersionFollowsChannel() {
        assertEquals(2053, RootModuleBundle.requiredModuleVersion(preCode = 2053, formalCode = 2044))
        assertEquals(2044, RootModuleBundle.requiredModuleVersion(preCode = 0, formalCode = 2044))
    }

    @Test fun statusParsingCarriesBundleFields() {
        val status = RootModuleClient.parseResponse(
            """{"schemaVersion":1,"ok":true,"state":{"phase":"stopped","moduleVersionCode":2053,"configProtocol":${RootModuleBundle.CONFIG_PROTOCOL}}}""")
        assertEquals(2053, status.moduleVersionCode)
        assertEquals(RootModuleBundle.CONFIG_PROTOCOL, status.configProtocol)
        val legacy = RootModuleClient.parseResponse("""{"schemaVersion":1,"ok":true,"state":{"phase":"stopped"}}""")
        assertFalse(RootModuleBundle.isCompatible(legacy.moduleVersionCode, legacy.configProtocol, required = 2053))
    }

    @Test fun moduleVersionFlowFollowsTheCurrentlyConnectedModule() {
        // 复审 #8：先连新模块，再换回旧模块（降级），版本流必须跟着降，不能停在历史最大值。
        fun status(code: Int, events: String = "") = RootModuleClient.parseResponse(
            """{"schemaVersion":1,"ok":true,"state":{"phase":"stopped","moduleVersionCode":$code,"configProtocol":2$events}}""")
        status(2074)
        assertEquals(2074, RootModuleClient.moduleVersionFlow.value)
        status(2053, ""","events":[{"time":1,"code":"module_hot_update_committed:2074"}]""")
        assertEquals(2053, RootModuleClient.moduleVersionFlow.value)
    }

    @Test fun mismatchHasDedicatedMessage() {
        for (code in listOf(RootModuleBundle.MISMATCH, "package_bundle_metadata_missing", "package_version_mismatch")) {
            assertEquals(R.string.module_reason_bundle_mismatch, RootModuleErrors.resource(code))
        }
    }

    /** 三处协议常量必须一致：Kotlin / Go runtime.go / pack.py。 */
    @Test fun protocolConstantMatchesModuleSources() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "rootmodule/runtime.go").exists() }
        val go = Regex("""const ConfigProtocolVersion = (\d+)""").find(File(root, "rootmodule/runtime.go").readText())!!.groupValues[1].toInt()
        val py = Regex("""CONFIG_PROTOCOL_VERSION = (\d+)""").find(File(root, "rootmodule/pack.py").readText())!!.groupValues[1].toInt()
        assertEquals(RootModuleBundle.CONFIG_PROTOCOL, go)
        assertEquals(RootModuleBundle.CONFIG_PROTOCOL, py)
    }

    /** 启动/重载前必须先过配套校验（源码级锁，真实执行需模拟器/真机）。 */
    @Test fun startPathGatesOnBundle() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "rootmodule/runtime.go").exists() }
        val src = File(root, "app/src/main/java/io/nekohasekai/sagernet/bg/RootModuleClient.kt").readText()
        val body = src.substringAfter("private suspend fun startOrReloadLocked(").substringBefore("val routes =")
        assertTrue(body.contains("RootModuleBundle.requireCompatible("))
    }
}
