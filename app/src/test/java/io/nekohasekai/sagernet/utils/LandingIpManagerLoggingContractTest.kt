// @author 雾晚
package io.nekohasekai.sagernet.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * P2-14：落地 IP 各查询源失败时必须留日志（不再空 catch），
 * 且日志只带来源与异常类型：不能拼接响应体、异常 message（JSON 解析异常的 message 会带出响应片段/IP）。
 */
class LandingIpManagerLoggingContractTest {

    private val source = File("src/main/java/io/nekohasekai/sagernet/utils/LandingIpManager.kt").readText()

    @Test
    fun noEmptyExceptionCatch() {
        assertFalse(Regex("""catch\s*\(\s*_\s*:\s*Exception\s*\)\s*\{\s*\}""").containsMatchIn(source))
    }

    @Test
    fun everyProviderFailureIsLoggedWithoutSensitiveDetail() {
        val logs = Regex("""Logs\.w\(([^\n]*)\)""").findAll(source).map { it.groupValues[1] }.toList()
        val providerLogs = logs.filter { it.contains("Landing IP") }
        assertEquals(4, providerLogs.size)
        for (line in providerLogs) {
            assertTrue(line, line.contains("javaClass.simpleName"))
            assertFalse(line, line.contains("message"))
            assertFalse(line, line.contains("body"))
            assertFalse(line, Regex("""\$\{?e\}?(?![.\w])""").containsMatchIn(line))
            assertFalse("不能带堆栈（Throwable 重载）: $line", Regex(""",\s*e\s*$""").containsMatchIn(line))
        }
    }
}
