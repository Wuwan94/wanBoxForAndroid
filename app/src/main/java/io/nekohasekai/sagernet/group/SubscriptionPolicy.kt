// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet.group

import java.io.IOException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal enum class SubscriptionRoute { Proxy, Direct }
internal enum class SubscriptionPolicy {
    ProxyOnly, ProxyThenDirect, DirectOnly;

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
        fun from(value: String?): SubscriptionPolicy = when (value) {
            "proxy_then_direct" -> ProxyThenDirect
            "direct_only" -> DirectOnly
            else -> ProxyOnly
        }
    }
}
