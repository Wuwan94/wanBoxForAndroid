// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet.group

import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader
import java.net.InetSocketAddress
import java.net.Socket

/**
 * Confirms that the peer on the subscription fetch port really is the core
 * generation this app configured, before any subscription URL is sent.
 *
 * Why a preflight at all: an HTTP proxy client sends `CONNECT host:port`
 * before it can authenticate, so a local impostor that grabbed the port would
 * already learn the subscription host name (and, for plain HTTP, the full URL)
 * from a naive request. The probes below only ever mention a fixed loopback
 * sentinel, so a hostile listener learns nothing about the subscription.
 *
 * Two properties are required:
 *  1. an unauthenticated request must be answered with `407`, so the peer is
 *     not an open proxy;
 *  2. a request carrying this generation's credentials must not be answered
 *     with `407`, so the running core really holds the same credentials.
 *
 * Anything else fails closed: [UntrustedPeerException] never falls back to a
 * direct request.
 */
object SubscriptionFetchPreflight {

    /** Fixed dead loopback destination; routed by a dedicated rule, never proxied. */
    const val SENTINEL_TARGET = "127.0.0.1:1"

    const val DEFAULT_TIMEOUT_MILLIS = 5_000

    /** Never a transport failure: the caller must not retry over a direct route. */
    class UntrustedPeerException(message: String) : IOException(message)

    fun verify(
        endpoint: SubscriptionFetchEndpoint,
        timeoutMillis: Int = DEFAULT_TIMEOUT_MILLIS,
    ) {
        val anonymous = probe(endpoint.port, authorization = null, timeoutMillis = timeoutMillis)
        if (anonymous != 407) {
            throw UntrustedPeerException(
                "subscription fetch peer does not require proxy authentication (status=$anonymous)"
            )
        }
        val authenticated = probe(endpoint.port, endpoint.proxyAuthorization, timeoutMillis)
        if (authenticated == null) {
            throw UntrustedPeerException("subscription fetch peer did not answer the authenticated probe")
        }
        if (authenticated == 407) {
            throw UntrustedPeerException("subscription fetch peer rejected the current generation credentials")
        }
    }

    /** Returns the HTTP status code, or `null` when the peer sent no status line. */
    internal fun probe(port: Int, authorization: String?, timeoutMillis: Int): Int? {
        Socket().use { socket ->
            // A refused connection is a plain "proxy unreachable" transport failure and
            // keeps its own type, so the caller's fallback rules stay in charge.
            socket.connect(InetSocketAddress("127.0.0.1", port), timeoutMillis)
            socket.soTimeout = timeoutMillis
            val request = buildString {
                append("GET http://").append(SENTINEL_TARGET).append("/ HTTP/1.1\r\n")
                append("Host: ").append(SENTINEL_TARGET).append("\r\n")
                append("Proxy-Connection: close\r\n")
                if (authorization != null) append("Proxy-Authorization: ").append(authorization).append("\r\n")
                append("\r\n")
            }
            val statusLine = try {
                socket.getOutputStream().apply {
                    write(request.toByteArray(Charsets.US_ASCII))
                    flush()
                }
                BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.US_ASCII)).readLine()
            } catch (answered: IOException) {
                // Something is listening but does not behave like our core. Falling back
                // to a direct request here would hand the subscription URL to a stranger.
                throw UntrustedPeerException("subscription fetch peer closed or stalled the probe")
            }
            return statusLine?.let(::parseStatus)
        }
    }

    internal fun parseStatus(statusLine: String): Int? {
        val parts = statusLine.trim().split(' ')
        if (parts.size < 2 || !parts[0].startsWith("HTTP/")) return null
        return parts[1].toIntOrNull()
    }
}
