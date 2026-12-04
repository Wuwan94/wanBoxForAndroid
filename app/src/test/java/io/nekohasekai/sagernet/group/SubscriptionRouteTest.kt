package io.nekohasekai.sagernet.group

import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SubscriptionRouteTest {
    @org.junit.Test fun storedChoiceRequiresAcknowledgingTheCurrentWarning() {
        for (choice in listOf(SubscriptionPolicy.ProxyThenDirect, SubscriptionPolicy.DirectOnly)) {
            assertEquals(null, choice.preferenceValue(acknowledged = false))
            val confirmed = choice.preferenceValue(acknowledged = true)
            assertEquals(choice, SubscriptionPolicy.fromPreference(confirmed))
            assertEquals(SubscriptionPolicy.ProxyOnly, SubscriptionPolicy.fromPreference(choice.storedValue))
            assertEquals(SubscriptionPolicy.ProxyOnly, SubscriptionPolicy.fromPreference("direct-ip-warning-v0:${choice.storedValue}"))
        }
        assertEquals(SubscriptionPolicy.ProxyOnly, SubscriptionPolicy.fromPreference(null))
        assertEquals("proxy_only", SubscriptionPolicy.ProxyOnly.preferenceValue(acknowledged = false))
    }

    @Test fun directCapableChoicesRequireExplicitConsentBeforeBecomingEffective() {
        for (value in listOf("proxy_then_direct", "direct_only")) {
            val choice = SubscriptionPolicy.from(value)
            assertTrue(choice.requiresDirectConsent)
            assertEquals(SubscriptionPolicy.ProxyOnly, SubscriptionPolicy.effective(value, null))
            assertEquals(SubscriptionPolicy.ProxyOnly, SubscriptionPolicy.effective(value, "obsolete:$value"))
            assertEquals(choice, SubscriptionPolicy.effective(value, choice.directConsentMarker))
        }
        assertEquals(SubscriptionPolicy.ProxyOnly, SubscriptionPolicy.effective("direct_only", SubscriptionPolicy.ProxyThenDirect.directConsentMarker))
        assertTrue(!SubscriptionPolicy.ProxyOnly.requiresDirectConsent)
    }

    @Test fun unspecifiedAndUnknownSettingsDoNotAllowDirectFallback() = runBlocking {
        for (value in listOf(null, "", "future-policy")) {
            val attempts = mutableListOf<SubscriptionRoute>()
            val result = runCatching {
                SubscriptionPolicy.from(value).fetch { route -> attempts += route; throw IOException() }
            }
            assertTrue(result.exceptionOrNull() is IOException)
            assertEquals(listOf(SubscriptionRoute.Proxy), attempts)
        }
    }

    @Test fun explicitFallbackTriesDirectOnlyAfterProxyTransportFails() = runBlocking {
        val attempts = mutableListOf<SubscriptionRoute>()
        fun result(route: SubscriptionRoute): String {
            attempts += route
            if (route == SubscriptionRoute.Proxy) throw IOException()
            return "direct"
        }
        assertEquals("direct", SubscriptionPolicy.from("proxy_then_direct").fetch { result(it) })
        assertEquals(listOf(SubscriptionRoute.Proxy, SubscriptionRoute.Direct), attempts)
    }

    @Test fun directOnlyNeverTriesProxy() = runBlocking {
        assertEquals(SubscriptionRoute.Direct, SubscriptionPolicy.from("direct_only").fetch { it })
    }

    @Test fun cancellationDoesNotStartADirectRequest() = runBlocking {
        val attempts = mutableListOf<SubscriptionRoute>()
        val result = runCatching {
            SubscriptionPolicy.from("proxy_then_direct").fetch { route ->
                attempts += route
                throw CancellationException("cancelled")
            }
        }
        assertTrue(result.exceptionOrNull() is CancellationException)
        assertEquals(listOf(SubscriptionRoute.Proxy), attempts)
    }
}
