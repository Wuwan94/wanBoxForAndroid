// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet.group

import io.nekohasekai.sagernet.core.WanHttpException
import java.io.IOException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal enum class SubscriptionRoute { Proxy, Direct }
internal enum class SubscriptionPolicy(val storedValue: String) {
    ProxyOnly("proxy_only"), ProxyThenDirect("proxy_then_direct"), DirectOnly("direct_only");

    val requiresDirectConsent: Boolean get() = this != ProxyOnly
    val directConsentMarker: String? get() = if (requiresDirectConsent) "direct-ip-warning-v1:$storedValue" else null

    // The chosen mode and its consent version are one stored value; partial writes cannot enable direct requests.
    fun preferenceValue(acknowledged: Boolean): String? = when {
        !requiresDirectConsent -> storedValue
        acknowledged -> directConsentMarker
        else -> null
    }

    suspend fun <T> fetch(
        onProxyFallback: (IOException) -> Unit = {},
        request: suspend (SubscriptionRoute) -> T,
    ): T {
        currentCoroutineContext().ensureActive()
        if (this == DirectOnly) return request(SubscriptionRoute.Direct)
        return try {
            request(SubscriptionRoute.Proxy)
        } catch (proxyFailure: IOException) {
            currentCoroutineContext().ensureActive()
            if (this != ProxyThenDirect || !isProxyTransportFailure(proxyFailure)) throw proxyFailure
            onProxyFallback(proxyFailure)
            request(SubscriptionRoute.Direct)
        }
    }

    companion object {
        fun fromPreference(value: String?): SubscriptionPolicy =
            entries.firstOrNull { it.preferenceValue(acknowledged = true) == value } ?: ProxyOnly
    }
}

/**
 * Only "the proxy itself could not be reached" may fall back to a direct
 * request. Everything else means the proxy worked and the answer was simply
 * unusable, so a direct retry would leak the real IP for no reason:
 *
 *  - HTTP status errors and oversized bodies: the proxy delivered a response;
 *  - an untrusted peer on the fetch port: retrying directly would hand the
 *    subscription URL to a listener that is not our core;
 *  - name resolution failures: the destination is unreachable on any route.
 */
internal fun isProxyTransportFailure(error: Throwable): Boolean {
    if (error !is IOException) return false
    if (error is WanHttpException) return false
    if (error is SubscriptionFetchPreflight.UntrustedPeerException) return false
    if (error is java.net.UnknownHostException) return false
    return error is java.net.SocketException || // refused, reset, unreachable
        error is java.net.SocketTimeoutException ||
        error is java.io.InterruptedIOException || // OkHttp call timeout
        error is java.io.EOFException
}
