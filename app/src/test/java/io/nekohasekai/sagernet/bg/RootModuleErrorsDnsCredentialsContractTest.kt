// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet.bg

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * preview.3 复审 PR-2：RootModuleErrors.message(context, error) 是 Root 主路径
 * （SagerNet.reportModuleError、DashboardFragment、设置页等）的唯一展示入口。它必须在退回
 * RootModuleClient.safeError 的稳定码之前识别 DNS 凭据失败关闭，并用固定文案
 * `dns_credentials_unsupported` + 异常自带的脱敏原因展示；不能靠字符串前缀猜。
 * 行为本身由 fmt/DnsCredentialsFailureDetailTest 覆盖（JVM 单测里没有 Context）。
 */
class RootModuleErrorsDnsCredentialsContractTest {
    private val source = File("src/main/java/io/nekohasekai/sagernet/bg/RootModuleErrors.kt").readText()
    private val entry = source.substringAfter("fun message(context: Context, error: Exception): String {")
        .substringBefore("\n    }\n")

    @Test fun dnsCredentialFailureIsRecognisedBeforeTheStableCodeFallback() {
        val detail = entry.indexOf("dnsCredentialsFailureDetail(error)")
        val safe = entry.indexOf("RootModuleClient.safeError(error)")
        assertTrue(entry, detail >= 0)
        assertTrue("DNS credential branch must run before safeError", safe < 0 || detail < safe)
        assertTrue(entry, entry.contains("R.string.dns_credentials_unsupported"))
    }

    @Test fun moduleErrorReporterStillRoutesThroughTheSharedMessage() {
        val sagerNet = File("src/main/java/io/nekohasekai/sagernet/SagerNet.kt").readText()
        val report = sagerNet.substringAfter("private fun reportModuleError(error: Exception) {")
            .substringBefore("\n        }\n        private val configurationReload")
        assertTrue(report.contains("RootModuleErrors.message(application, error)"))
        assertTrue("no Logcat of the raw exception in the reporter",
            !report.contains("Logs.") && !report.contains("printStackTrace"))
    }
}
