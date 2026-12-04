// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet.group

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.SecureRandom
import java.util.Base64

/** A1: per-generation port and credentials of the subscription fetch inbound. */
class SubscriptionFetchEndpointTest {

    @Test fun credentialsCarryAtLeast128BitsAndNeverRepeat() {
        val endpoints = (1..16).map { SubscriptionFetchCredentials.generate(isFree = { true }) }
        for (endpoint in endpoints) {
            assertTrue(
                "user name needs >= 128 bit",
                Base64.getUrlDecoder().decode(endpoint.username).size >= SubscriptionFetchCredentials.USERNAME_ENTROPY_BYTES
            )
            assertTrue(
                "password needs >= 256 bit",
                Base64.getUrlDecoder().decode(endpoint.password).size >= SubscriptionFetchCredentials.PASSWORD_ENTROPY_BYTES
            )
            // Base64url without padding: safe inside sing-box user names and auth headers.
            assertTrue(endpoint.username.none { it == '=' || it == '+' || it == '/' })
            assertTrue(endpoint.password.none { it == '=' || it == '+' || it == '/' })
        }
        assertEquals(16, endpoints.map { it.username }.distinct().size)
        assertEquals(16, endpoints.map { it.password }.distinct().size)
    }

    @Test fun everyGenerationGetsAFreshPortThatNeverCollidesWithExcludedOnes() {
        val random = SecureRandom()
        val excluded = setOf(20000, 20001, 60000)
        val ports = (1..32).map { SubscriptionFetchCredentials.randomPort(random, excluded) { true } }
        assertTrue(ports.all { it in SubscriptionFetchCredentials.PORT_RANGE_FIRST..SubscriptionFetchCredentials.PORT_RANGE_LAST })
        assertTrue(ports.none { it in excluded })
        // A fixed port (the old 7910) would make every generation identical.
        assertTrue("ports must not repeat", ports.distinct().size > 24)
    }

    @Test fun busyPortsAreSkippedAndExhaustionIsAnError() {
        val random = SecureRandom()
        repeat(20) {
            val port = SubscriptionFetchCredentials.randomPort(random, emptySet()) { candidate -> candidate % 2 == 1 }
            assertTrue("only free ports may be used", port % 2 == 1)
        }
        val exhausted = runCatching {
            SubscriptionFetchCredentials.randomPort(random, emptySet()) { false }
        }
        assertTrue(exhausted.isFailure)
    }

    @Test fun endpointNeverRendersCredentialsButStillAuthenticates() {
        val endpoint = SubscriptionFetchEndpoint(34567, "user-secret", "pass-secret")
        val rendered = endpoint.toString()
        assertFalse(rendered.contains("user-secret"))
        assertFalse(rendered.contains("pass-secret"))
        assertTrue(rendered.contains("34567"))
        assertTrue(endpoint.proxyAuthorization.startsWith("Basic "))
        val decoded = String(
            Base64.getDecoder().decode(endpoint.proxyAuthorization.removePrefix("Basic ")),
            Charsets.US_ASCII,
        )
        assertEquals("user-secret:pass-secret", decoded)
    }
}
