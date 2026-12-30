// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet.fmt

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

/**
 * preview.3 复审 PR-2：Root 主路径（startService / configurationReload / toggleService → reportModuleError）
 * 把 [UnsupportedDnsCredentialsException] 交给 RootModuleErrors.message，后者只认 `[a-z_]+:` 前缀的稳定码，
 * 于是用户只看到「操作失败 (module_operation_failed)」，看不到哪个 DNS 槽位与怎么改。
 *
 * [dnsCredentialsFailureDetail] 是 UI 侧识别这类失败的唯一入口：返回异常自带的脱敏原因，供提示拼接。
 * 凭据只用合成值；断言失败信息里只放脱敏后的文本。
 */
class DnsCredentialsFailureDetailTest {
    private val user = "synthUser"
    private val pass = "synthPass7Q"
    private val queryValue = "synthQueryTok"

    private fun failureFor(address: String, entry: DnsEntryPoint): Exception =
        try {
            requireNoDnsCredentials(address, entry)
            throw AssertionError("credentialed DNS address must fail closed for ${entry.settingName}")
        } catch (e: UnsupportedDnsCredentialsException) {
            e
        }

    private fun assertRedacted(detail: String) {
        for (secret in listOf(user, pass, queryValue)) {
            assertFalse("detail must not contain a credential fragment", detail.contains(secret))
        }
        assertFalse(detail, detail.contains("module_operation_failed"))
    }

    @Test fun eachDnsEntryPointYieldsItsRedactedReason() {
        val address = "http://$user:$pass@dns.example/dns-query?token=$queryValue"
        for (entry in DnsEntryPoint.values()) {
            val detail = dnsCredentialsFailureDetail(failureFor(address, entry))
            assertNotNull("no detail for ${entry.settingName}", detail)
            detail!!
            assertRedacted(detail)
            assertTrue(detail, detail.startsWith(entry.settingName + ":"))
            assertTrue(detail, detail.contains("***@dns.example"))
            assertTrue(detail, detail.contains("username or password"))
        }
    }

    @Test fun tagOnlyBackstopIsRecognisedToo() {
        val error = try {
            requireNoDnsCredentials("https://$user:$pass@dns.example:8443/q", "dns-direct")
            throw AssertionError("must fail closed")
        } catch (e: UnsupportedDnsCredentialsException) { e }
        val detail = dnsCredentialsFailureDetail(error)
        assertNotNull(detail)
        assertRedacted(detail!!)
        assertTrue(detail, detail.contains("***@dns.example:8443"))
    }

    @Test fun wrappedFailureIsFoundThroughTheCauseChain() {
        val wrapped = IOException("module_busy", failureFor("https://$user:$pass@dns.example/x", DnsEntryPoint.REMOTE))
        val detail = dnsCredentialsFailureDetail(wrapped)
        assertNotNull(detail)
        assertRedacted(detail!!)
        assertTrue(detail, detail.startsWith("remote DNS:"))
    }

    @Test fun unrelatedFailuresAreLeftToTheStableCodePath() {
        assertNull(dnsCredentialsFailureDetail(IOException("module_busy")))
        assertNull(dnsCredentialsFailureDetail(IllegalArgumentException("direct DNS: something else")))
        assertEquals(null, dnsCredentialsFailureDetail(UnsupportedDnsCredentialsException(" ")))
    }
}
