// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet.group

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
        canFallback: (IOException) -> Boolean = { true },
        request: suspend (SubscriptionRoute) -> T,
    ): T {
        currentCoroutineContext().ensureActive()
        if (this == DirectOnly) return request(SubscriptionRoute.Direct)
        return try {
            request(SubscriptionRoute.Proxy)
        } catch (proxyFailure: IOException) {
            currentCoroutineContext().ensureActive()
            if (this != ProxyThenDirect || !canFallback(proxyFailure)) throw proxyFailure
            request(SubscriptionRoute.Direct)
        }
    }

    companion object {
        fun fromPreference(value: String?): SubscriptionPolicy =
            entries.firstOrNull { it.preferenceValue(acknowledged = true) == value } ?: ProxyOnly

        fun effective(value: String?, consentMarker: String?): SubscriptionPolicy {
            val requested = from(value)
            return if (!requested.requiresDirectConsent || requested.directConsentMarker == consentMarker) requested else ProxyOnly
        }

        fun from(value: String?): SubscriptionPolicy = when (value) {
            "proxy_then_direct" -> ProxyThenDirect
            "direct_only" -> DirectOnly
            else -> ProxyOnly
        }
    }
}
