// @author 雾晚
package io.nekohasekai.sagernet.group

import io.nekohasekai.sagernet.core.WanHttpException
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketException
import java.net.UnknownHostException
import java.util.concurrent.TimeoutException
import javax.net.ssl.SSLException

/** A subscription refresh failure the updater recognises; [reason] is a stable safe code. */
class SubscriptionUpdateException(val reason: String) : IllegalStateException(reason)

/**
 * Stable, safe failure categories for subscription refreshes (user hints, logs and the
 * per-group "last update" record). A code never carries the URL, query, node links,
 * configuration or the original exception message. Pure JVM: no Android types.
 */
object SubscriptionFailureReason {
    const val NETWORK_TIMEOUT = "network_timeout"
    const val NETWORK_UNREACHABLE = "network_unreachable"
    const val TLS_ERROR = "tls_error"
    const val INSECURE_LINK = "insecure_link"
    const val INVALID_LINK = "invalid_link"
    const val NO_NODES = "no_nodes"
    const val INVALID_FILTER = "invalid_filter"
    const val DATA_UPDATE_PENDING = "data_update_pending"
    const val SUBSCRIPTION_CHANGED = "subscription_changed"
    const val STORAGE_ERROR = "storage_error"
    /** A2: the peer on the subscription fetch port is not this generation's core. */
    const val PROXY_UNTRUSTED = "proxy_untrusted"
    const val UNKNOWN = "unknown"

    /** M2：WanHttp 结构化 HTTP 失败的稳定分类码（状态码只进日志，不进码本身）。 */
    const val HTTP_AUTH = "http_auth" // 401/403
    const val HTTP_NOT_FOUND = "http_not_found" // 404
    const val HTTP_RATE_LIMITED = "http_rate_limited" // 429
    const val HTTP_SERVER = "http_server" // 5xx
    const val HTTP_CLIENT = "http_client" // 其他 4xx
    const val HTTP_ERROR = "http_error" // 其他非 2xx
    const val RESPONSE_TOO_LARGE = "response_too_large"

    /** Per-node / per-update reasons recorded alongside a completed update. */
    const val NODE_PARSE_FAILED = "node_parse_failed"
    const val DELETION_SKIPPED = "deletion_skipped"

    /** Codes thrown verbatim by RawUpdater's transaction checks. */
    private val passThrough = setOf(DATA_UPDATE_PENDING, SUBSCRIPTION_CHANGED)

    fun classify(error: Throwable): String {
        var current: Throwable? = error
        var depth = 0
        while (current != null && depth < 8) {
            direct(current)?.let { return it }
            current = current.cause.takeIf { it !== current }
            depth++
        }
        return UNKNOWN
    }

    private fun direct(error: Throwable): String? = when {
        error is SubscriptionUpdateException -> error.reason
        error is IllegalStateException && error.message in passThrough -> error.message
        // M2: structured HTTP failures first, before the generic network/TLS
        // buckets — WanHttpException is an IOException and must not degrade
        // to unknown or be shadowed by a wrapped cause's type.
        error is WanHttpException.HttpStatus -> when (error.code) {
            401, 403 -> HTTP_AUTH
            404 -> HTTP_NOT_FOUND
            429 -> HTTP_RATE_LIMITED
            in 500..599 -> HTTP_SERVER
            in 400..499 -> HTTP_CLIENT
            else -> HTTP_ERROR
        }
        error is WanHttpException.ResponseTooLarge -> RESPONSE_TOO_LARGE
        // A2: an untrusted peer must not be reported as a plain network failure.
        error is SubscriptionFetchPreflight.UntrustedPeerException -> PROXY_UNTRUSTED
        error is SSLException -> TLS_ERROR
        error is UnknownHostException || error is ConnectException ||
            error is NoRouteToHostException -> NETWORK_UNREACHABLE
        error is InterruptedIOException || error is TimeoutException -> NETWORK_TIMEOUT
        error is SocketException -> NETWORK_UNREACHABLE
        error.javaClass.name.contains("SQLite") -> STORAGE_ERROR
        else -> null
    }
}
