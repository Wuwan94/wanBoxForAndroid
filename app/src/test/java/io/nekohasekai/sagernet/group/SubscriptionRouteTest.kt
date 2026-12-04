// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet.group

import io.nekohasekai.sagernet.core.WanHttpException
import java.io.EOFException
import java.io.IOException
import java.net.ConnectException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SubscriptionRouteTest {

    private val proxyThenDirect = SubscriptionPolicy.fromPreference(
        SubscriptionPolicy.ProxyThenDirect.preferenceValue(acknowledged = true)
    )

    @Test fun storedChoiceRequiresAcknowledgingTheCurrentWarning() {
        for (choice in listOf(SubscriptionPolicy.ProxyThenDirect, SubscriptionPolicy.DirectOnly)) {
            assertEquals(null, choice.preferenceValue(acknowledged = false))
            val confirmed = choice.preferenceValue(acknowledged = true)
            assertEquals(choice, SubscriptionPolicy.fromPreference(confirmed))
            assertEquals(SubscriptionPolicy.ProxyOnly, SubscriptionPolicy.fromPreference(choice.storedValue))
            assertEquals(
                SubscriptionPolicy.ProxyOnly,
                SubscriptionPolicy.fromPreference("direct-ip-warning-v0:${choice.storedValue}")
            )
        }
        assertEquals(SubscriptionPolicy.ProxyOnly, SubscriptionPolicy.fromPreference(null))
        assertEquals("proxy_only", SubscriptionPolicy.ProxyOnly.preferenceValue(acknowledged = false))
    }

    @Test fun unspecifiedAndUnknownSettingsDoNotAllowDirectFallback() = runBlocking {
        for (value in listOf(null, "", "future-policy")) {
            val attempts = mutableListOf<SubscriptionRoute>()
            val result = runCatching {
                SubscriptionPolicy.fromPreference(value).fetch { route -> attempts += route; throw IOException() }
            }
            assertTrue(result.exceptionOrNull() is IOException)
            assertEquals(listOf(SubscriptionRoute.Proxy), attempts)
        }
    }

    /** A3: only "the proxy itself could not be reached" may retry directly. */
    @Test fun onlyProxyTransportFailuresFallBackToDirect() = runBlocking {
        val transportFailures = listOf(
            ConnectException("refused"),
            SocketTimeoutException("timed out"),
            SocketException("connection reset"),
            EOFException("closed"),
            java.io.InterruptedIOException("timeout"),
        )
        for (failure in transportFailures) {
            val attempts = mutableListOf<SubscriptionRoute>()
            val result = proxyThenDirect.fetch { route ->
                attempts += route
                if (route == SubscriptionRoute.Proxy) throw failure
                "direct"
            }
            assertEquals("expected a direct retry for $failure", "direct", result)
            assertEquals(listOf(SubscriptionRoute.Proxy, SubscriptionRoute.Direct), attempts)
        }

        val noFallback = listOf(
            WanHttpException.HttpStatus(403),
            WanHttpException.HttpStatus(500),
            WanHttpException.ResponseTooLarge(null),
            SubscriptionFetchPreflight.UntrustedPeerException("impostor"),
            UnknownHostException("sub.example"),
        )
        for (failure in noFallback) {
            val attempts = mutableListOf<SubscriptionRoute>()
            val result = runCatching {
                proxyThenDirect.fetch { route ->
                    attempts += route
                    throw failure
                }
            }
            assertEquals("must not retry directly for $failure", listOf(SubscriptionRoute.Proxy), attempts)
            assertTrue(result.exceptionOrNull() === failure)
        }
    }

    @Test fun fallbackIsReportedOnceWithoutAnyUrlOrToken() = runBlocking {
        val reported = mutableListOf<IOException>()
        val result = proxyThenDirect.fetch(onProxyFallback = { reported += it }) { route ->
            if (route == SubscriptionRoute.Proxy) {
                throw ConnectException("refused https://sub.example/api?token=SECRET")
            }
            "direct"
        }
        assertEquals("direct", result)
        assertEquals(1, reported.size)
        assertEquals(ConnectException::class.java, reported.single().javaClass)
    }

    @Test fun directOnlyNeverTriesProxy() = runBlocking {
        val directOnly = SubscriptionPolicy.fromPreference(
            SubscriptionPolicy.DirectOnly.preferenceValue(acknowledged = true)
        )
        assertEquals(SubscriptionRoute.Direct, directOnly.fetch { it })
    }

    @Test fun cancellationDoesNotStartADirectRequest() = runBlocking {
        val attempts = mutableListOf<SubscriptionRoute>()
        val result = runCatching {
            proxyThenDirect.fetch { route ->
                attempts += route
                throw CancellationException("cancelled")
            }
        }
        assertTrue(result.exceptionOrNull() is CancellationException)
        assertEquals(listOf(SubscriptionRoute.Proxy), attempts)
    }
}
