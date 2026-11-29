// @author 雾晚
package io.nekohasekai.sagernet.group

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
    fun everyCodeIsSafeAndNeverEchoesInput() {
        val inputs = listOf(
            SocketTimeoutException(secretUrl), UnknownHostException(secretUrl),
            SSLHandshakeException(secretUrl), IllegalStateException(secretUrl), IOException(secretUrl),
        )
        for (input in inputs) {
            val code = SubscriptionFailureReason.classify(input)
            assertTrue(code, Regex("[a-z_]{1,80}").matches(code))
            assertFalse(code.contains("secret"))
            assertFalse(code.contains("example"))
        }
    }
}
