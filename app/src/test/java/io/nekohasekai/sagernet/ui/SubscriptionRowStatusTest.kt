// @author 雾晚
package io.nekohasekai.sagernet.ui

import io.nekohasekai.sagernet.core.contracts.SubscriptionReasonCount
import io.nekohasekai.sagernet.core.contracts.SubscriptionUpdateOutcome
import io.nekohasekai.sagernet.core.contracts.SubscriptionUpdateRecord
import org.junit.Assert.*
import org.junit.Test

/** 批次 4：订阅行结果只来自已持久化记录；失败时说明保留旧节点；链接默认掩码。 */
class SubscriptionRowStatusTest {
    private fun record(outcome: SubscriptionUpdateOutcome, failed: Int = 0, reasons: List<String> = emptyList()) =
        SubscriptionUpdateRecord(7, 1_000, 2_000, outcome, updated = 3, failed = failed, skipped = 0,
            reasons = reasons.map { SubscriptionReasonCount(it, 1) })

    @Test fun updatingWinsOverAnyStoredResult() {
        assertEquals(SubscriptionRowResult.Updating,
            SubscriptionRowStatus.resolve(record(SubscriptionUpdateOutcome.FAILED, reasons = listOf("tls_error")), true, 5))
    }

    @Test fun failedUpdateKeepsExistingNodesAndNamesTheSafeReason() {
        assertEquals(SubscriptionRowResult.Failed("network_timeout", 12),
            SubscriptionRowStatus.resolve(record(SubscriptionUpdateOutcome.FAILED, reasons = listOf("network_timeout")), false, 12))
        assertEquals(SubscriptionRowResult.Failed(null, 0),
            SubscriptionRowStatus.resolve(record(SubscriptionUpdateOutcome.FAILED), false, -1))
    }

    @Test fun partialReportsFailedCountAndSuccessOrNeverAddsNoLine() {
        assertEquals(SubscriptionRowResult.Partial(2, "node_parse_failed"),
            SubscriptionRowStatus.resolve(record(SubscriptionUpdateOutcome.PARTIAL, failed = 2, reasons = listOf("node_parse_failed")), false, 9))
        assertEquals(SubscriptionRowResult.None, SubscriptionRowStatus.resolve(record(SubscriptionUpdateOutcome.SUCCESS), false, 9))
        assertEquals(SubscriptionRowResult.None, SubscriptionRowStatus.resolve(null, false, 0))
    }

    @Test fun linkMaskHidesTokensCredentialsPathAndQuery() {
        assertEquals("https://sub.example.com/•••", SubscriptionLinkMask.mask("https://sub.example.com/api/v1/client/subscribe?token=abc123"))
        assertEquals("https://sub.example.com:8443/•••", SubscriptionLinkMask.mask("https://user:pass@sub.example.com:8443"))
        assertEquals("https://sub.example.com", SubscriptionLinkMask.mask("https://sub.example.com"))
        assertEquals("content://•••", SubscriptionLinkMask.mask("content://com.android.providers/document/42"))
        assertEquals("•••", SubscriptionLinkMask.mask("not a link with secret"))
        assertNull(SubscriptionLinkMask.mask("  "))
        for (masked in listOf(
            SubscriptionLinkMask.mask("https://a.example/s?token=abc123"),
            SubscriptionLinkMask.mask("https://u:abc123@a.example/x#abc123"),
        )) assertFalse(masked!!.contains("abc123"))
    }
    // P2-3（preview.6 复审）：只有 http(s) 且 authority 像主机时才露主机；其余 scheme 一律只露协议。
    @Test fun httpLinksKeepOnlyHostLikeAuthority() {
        assertEquals("https://a.example.com:8443/•••", SubscriptionLinkMask.mask("https://user:pw@a.example.com:8443/sub?token=abc123#frag"))
        assertEquals("https://a.example/•••", SubscriptionLinkMask.mask("https://a.example/s?token=abc123"))
        assertEquals("http://A.Example.com/•••", SubscriptionLinkMask.mask("HTTP://A.Example.com/path"))
        assertEquals("https://[2001:db8::1]:443/•••", SubscriptionLinkMask.mask("https://[2001:db8::1]:443/sub"))
        assertEquals("content://•••", SubscriptionLinkMask.mask("content://com.example.provider/secret"))
        assertEquals("https://•••", SubscriptionLinkMask.mask("https://bad host/x"))
        assertEquals("https://•••", SubscriptionLinkMask.mask("https://a.example:99999/x"))
        assertEquals("https://•••", SubscriptionLinkMask.mask("https://a.example:0/x"))
        assertEquals("https://•••", SubscriptionLinkMask.mask("https://a.example:1:2/x"))
        assertEquals("https://•••", SubscriptionLinkMask.mask("https://a%40b.example/x"))
        assertEquals("https://•••", SubscriptionLinkMask.mask("https://"))
        assertEquals("•••", SubscriptionLinkMask.mask("ht_tp://a.example"))
    }

    @Test fun opaqueProxyLinksNeverExposePayload() {
        val vmess = "vmess://eyJ2IjoiMiIsInBzIjoibm9kZSIsImFkZCI6ImEuZXhhbXBsZS5jb20iLCJwb3J0IjoiNDQzIiwiaWQiOiIxMTExMTExMS0yMjIyLTMzMzMtNDQ0NC01NTU1NTU1NTU1NTUiLCJhaWQiOiIwIn0="
        assertEquals("vmess://•••", SubscriptionLinkMask.mask(vmess))
        assertFalse(SubscriptionLinkMask.mask(vmess)!!.contains("eyJ2"))
        val ss = "ss://YWVzLTI1Ni1nY206cGFzc0BleGFtcGxlLmNvbTo0NDM="
        assertEquals("ss://•••", SubscriptionLinkMask.mask(ss))
        assertFalse(SubscriptionLinkMask.mask(ss)!!.contains("YWVz"))
        assertEquals("ssr://•••", SubscriptionLinkMask.mask("ssr://ZXhhbXBsZS5jb206NDQzOm9yaWdpbjphZXMtMjU2LWNmYjpwbGFpbjpjR0Z6Y3cv"))
        assertEquals("vless://•••", SubscriptionLinkMask.mask("vless://11111111-2222-3333-4444-555555555555@host:443?type=ws#name"))
        for (scheme in listOf("trojan", "tuic", "hysteria", "hysteria2", "anytls", "wireguard", "VMESS")) {
            assertEquals("${scheme.lowercase()}://•••", SubscriptionLinkMask.mask("$scheme://secret-payload-xyz"))
        }
    }

    @Test fun maskedOutputNeverContainsRandomPayload() {
        val rnd = java.util.Random(20270101)
        val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/=-_"
        repeat(500) {
            val token = (1..(12 + rnd.nextInt(40))).map { alphabet[rnd.nextInt(alphabet.length)] }.joinToString("")
            // 用户信息段按 URL 语法不含 `/`，用 base64url 形式的 token 构造。
            val userInfo = token.replace('/', '_').replace('+', '-')
            for (link in listOf("vmess://$token", "ss://$token", "trojan://$token@h:1", "https://h.example/?t=$token",
                "https://$userInfo:$userInfo@h.example", "https://bad $token/x", "http://h.example#$token")) {
                val masked = SubscriptionLinkMask.mask(link)!!
                assertFalse("$link -> $masked", masked.contains(token) || masked.contains(userInfo))
                assertTrue(masked.length <= 280)
            }
        }
    }
}
