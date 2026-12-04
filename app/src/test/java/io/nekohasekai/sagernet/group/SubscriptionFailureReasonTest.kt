// @author 雾晚
package io.nekohasekai.sagernet.group

import io.nekohasekai.sagernet.core.WanHttpException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLHandshakeException

/** 订阅刷新失败的稳定安全分类：只给分类码，不回显异常里的 URL/令牌。 */
class SubscriptionFailureReasonTest {

    private val secretUrl = "https://sub.example/api/v1/client?token=SECRET123"

    @Test
    fun networkFailuresMapToStableCodes() {
        assertEquals("network_timeout", SubscriptionFailureReason.classify(SocketTimeoutException("timeout $secretUrl")))
        assertEquals("network_unreachable", SubscriptionFailureReason.classify(UnknownHostException(secretUrl)))
        assertEquals("network_unreachable", SubscriptionFailureReason.classify(ConnectException("refused $secretUrl")))
        assertEquals("tls_error", SubscriptionFailureReason.classify(SSLHandshakeException("bad cert for $secretUrl")))
    }

    @Test
    fun knownUpdaterFailuresMapToStableCodes() {
        assertEquals("insecure_link", SubscriptionFailureReason.classify(SubscriptionUpdateException(SubscriptionFailureReason.INSECURE_LINK)))
        assertEquals("invalid_link", SubscriptionFailureReason.classify(SubscriptionUpdateException(SubscriptionFailureReason.INVALID_LINK)))
        assertEquals("no_nodes", SubscriptionFailureReason.classify(SubscriptionUpdateException(SubscriptionFailureReason.NO_NODES)))
        // RawUpdater 事务内的 check(...) 抛出的固定消息
        assertEquals("data_update_pending", SubscriptionFailureReason.classify(IllegalStateException("data_update_pending")))
        assertEquals("subscription_changed", SubscriptionFailureReason.classify(IllegalStateException("subscription_changed")))
    }

    @Test
    fun wrappedCauseIsClassifiedAndUnknownFallsBack() {
        assertEquals("network_timeout", SubscriptionFailureReason.classify(IOException("wrap", SocketTimeoutException(secretUrl))))
        assertEquals("unknown", SubscriptionFailureReason.classify(IllegalStateException(secretUrl)))
        assertEquals("unknown", SubscriptionFailureReason.classify(RuntimeException()))
    }

    @Test
    fun httpStatusesMapToStableCodes() {
        assertEquals("http_auth", SubscriptionFailureReason.classify(WanHttpException.HttpStatus(401)))
        assertEquals("http_auth", SubscriptionFailureReason.classify(WanHttpException.HttpStatus(403)))
        assertEquals("http_not_found", SubscriptionFailureReason.classify(WanHttpException.HttpStatus(404)))
        assertEquals("http_rate_limited", SubscriptionFailureReason.classify(WanHttpException.HttpStatus(429)))
        assertEquals("http_server", SubscriptionFailureReason.classify(WanHttpException.HttpStatus(500)))
        assertEquals("http_server", SubscriptionFailureReason.classify(WanHttpException.HttpStatus(503)))
        assertEquals("http_client", SubscriptionFailureReason.classify(WanHttpException.HttpStatus(400)))
        assertEquals("http_client", SubscriptionFailureReason.classify(WanHttpException.HttpStatus(418)))
        // 其他非 2xx（例如未被跟随的 3xx）落到通用 http_error。
        assertEquals("http_error", SubscriptionFailureReason.classify(WanHttpException.HttpStatus(301)))
    }

    @Test
    fun responseTooLargeMapsToStableCode() {
        assertEquals("response_too_large", SubscriptionFailureReason.classify(WanHttpException.ResponseTooLarge(null)))
        assertEquals(
            "response_too_large",
            SubscriptionFailureReason.classify(WanHttpException.ResponseTooLarge(64L * 1024 * 1024 + 1)),
        )
    }

    @Test
    fun wanHttpExceptionMessagesCarryNoUrl() {
        // 结构化异常的 message 只含状态码 / 固定文案，绝不拼请求地址。
        assertEquals("HTTP 404", WanHttpException.HttpStatus(404).message)
        assertEquals("response too large", WanHttpException.ResponseTooLarge(123L).message)
        assertFalse(WanHttpException.HttpStatus(500).message!!.contains("http"))
        assertFalse(WanHttpException.ResponseTooLarge(null).message!!.contains("http"))
    }

    @Test
    fun wrappedHttpFailureIsClassified() {
        assertEquals("http_not_found", SubscriptionFailureReason.classify(IOException("wrap", WanHttpException.HttpStatus(404))))
        assertEquals("response_too_large", SubscriptionFailureReason.classify(IOException("wrap", WanHttpException.ResponseTooLarge(null))))
    }

    @Test
    fun wanHttpThrowsStructuredExceptionsWithoutUrls() {
        val http = java.io.File("src/main/java/io/nekohasekai/sagernet/core/WanHttp.kt").readText()
        assertTrue(http.contains("throw WanHttpException.HttpStatus(response.code)"))
        assertTrue(http.contains("throw WanHttpException.ResponseTooLarge(declared)"))
        assertTrue(http.contains("throw WanHttpException.ResponseTooLarge(null)"))
        // 旧实现把请求地址拼进异常 message，分类层只能整体退化为 unknown。
        assertFalse(http.contains("for \$url"))
    }

    /** 类名含 SQLite 即被 classify 识别为存储错误（与 android.database.sqlite.* 同规则）。 */
    private class FakeSQLiteException : RuntimeException("boom")

    @Test
    fun everyClassifyProducibleCodeIsInReasonCodes() {
        val producible = listOf(
            SocketTimeoutException("t"), UnknownHostException("h"), ConnectException("c"),
            SSLHandshakeException("s"), FakeSQLiteException(),
            SubscriptionUpdateException(SubscriptionFailureReason.INSECURE_LINK),
            SubscriptionUpdateException(SubscriptionFailureReason.INVALID_LINK),
            SubscriptionUpdateException(SubscriptionFailureReason.NO_NODES),
            IllegalStateException("data_update_pending"), IllegalStateException("subscription_changed"),
            WanHttpException.HttpStatus(401), WanHttpException.HttpStatus(404),
            WanHttpException.HttpStatus(429), WanHttpException.HttpStatus(500),
            WanHttpException.HttpStatus(400), WanHttpException.HttpStatus(301),
            WanHttpException.ResponseTooLarge(null),
            SubscriptionFetchPreflight.UntrustedPeerException("peer rejected this generation"),
            RuntimeException(),
        ).map { SubscriptionFailureReason.classify(it) }
        for (code in producible) {
            assertTrue("$code missing from REASON_CODES", SubscriptionUpdateSummary.REASON_CODES.contains(code))
        }
    }

    @Test
    fun untrustedFetchPeerHasItsOwnStableCode() {
        assertEquals(
            SubscriptionFailureReason.PROXY_UNTRUSTED,
            SubscriptionFailureReason.classify(
                SubscriptionFetchPreflight.UntrustedPeerException("peer rejected credentials for $secretUrl")
            ),
        )
        assertEquals(
            SubscriptionFailureReason.PROXY_UNTRUSTED,
            SubscriptionFailureReason.classify(
                IOException("wrap", SubscriptionFetchPreflight.UntrustedPeerException("stalled"))
            ),
        )
    }

    @Test
    fun everyCodeIsSafeAndNeverEchoesInput() {
        val inputs = listOf(
            SocketTimeoutException(secretUrl), UnknownHostException(secretUrl),
            SSLHandshakeException(secretUrl), IllegalStateException(secretUrl), IOException(secretUrl),
            WanHttpException.HttpStatus(403), WanHttpException.ResponseTooLarge(null),
        )
        for (input in inputs) {
            val code = SubscriptionFailureReason.classify(input)
            assertTrue(code, Regex("[a-z_]{1,80}").matches(code))
            assertFalse(code.contains("secret"))
            assertFalse(code.contains("example"))
        }
    }
}
