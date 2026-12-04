// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet.group

import java.net.InetAddress
import java.net.ServerSocket
import java.security.SecureRandom
import java.util.Base64

/**
 * One generation of the dedicated subscription fetch inbound (`sub-fetch-in`).
 *
 * The inbound is loopback-only, but any app with network permission can reach
 * 127.0.0.1, so the port alone is not a boundary. Every core generation gets a
 * fresh random port plus cryptographically random credentials; the manager is
 * the only holder of them, and the fetch path refuses to talk to a peer that
 * does not accept them (see [SubscriptionFetchPreflight]).
 */
data class SubscriptionFetchEndpoint(
    val port: Int,
    val username: String,
    val password: String,
) {
    /** Value for the `Proxy-Authorization` header of HTTP proxy requests. */
    val proxyAuthorization: String
        get() = "Basic " + Base64.getEncoder()
            .encodeToString("$username:$password".toByteArray(Charsets.US_ASCII))

    /** Credentials must never reach logs, diagnostics, crash reports or exports. */
    override fun toString(): String = "SubscriptionFetchEndpoint(port=$port, credentials=redacted)"
}

object SubscriptionFetchCredentials {

    /** 128 bit of entropy for the user name. */
    const val USERNAME_ENTROPY_BYTES = 16

    /** 256 bit of entropy for the password. */
    const val PASSWORD_ENTROPY_BYTES = 32

    /** Random loopback ports stay inside the unprivileged ephemeral range. */
    const val PORT_RANGE_FIRST = 20000
    const val PORT_RANGE_LAST = 60000

    private const val TOKEN_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"

    fun randomToken(entropyBytes: Int, random: SecureRandom = SecureRandom()): String {
        require(entropyBytes > 0) { "entropy must be positive" }
        val bytes = ByteArray(entropyBytes).also(random::nextBytes)
        // Base64url without padding keeps the value safe for sing-box user names
        // and for HTTP proxy authentication headers.
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    fun randomPort(
        random: SecureRandom = SecureRandom(),
        excluded: Set<Int> = emptySet(),
        isFree: (Int) -> Boolean = ::isLoopbackPortFree,
    ): Int {
        val span = PORT_RANGE_LAST - PORT_RANGE_FIRST + 1
        repeat(64) {
            val candidate = PORT_RANGE_FIRST + random.nextInt(span)
            if (candidate !in excluded && isFree(candidate)) return candidate
        }
        throw java.io.IOException("no free loopback port for the subscription fetch inbound")
    }

    fun generate(
        random: SecureRandom = SecureRandom(),
        excludedPorts: Set<Int> = emptySet(),
        isFree: (Int) -> Boolean = ::isLoopbackPortFree,
    ): SubscriptionFetchEndpoint = SubscriptionFetchEndpoint(
        port = randomPort(random, excludedPorts, isFree),
        username = randomToken(USERNAME_ENTROPY_BYTES, random),
        password = randomToken(PASSWORD_ENTROPY_BYTES, random),
    )

    /**
     * Probe only: bind and release. A port that is free right now can still be
     * taken before the core opens the inbound; the preflight then fails closed
     * instead of silently falling back to a direct request.
     */
    fun isLoopbackPortFree(port: Int): Boolean = try {
        ServerSocket(port, 1, InetAddress.getByName("127.0.0.1")).use { true }
    } catch (_: java.io.IOException) {
        false
    }
}
