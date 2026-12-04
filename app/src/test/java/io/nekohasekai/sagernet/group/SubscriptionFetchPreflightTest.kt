// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet.group

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.Collections
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A2: the fetch port is only trusted when the peer proves it holds this
 * generation's credentials. A listener that grabbed the port must never learn
 * the subscription host name, and must never be answered with a direct retry.
 */
class SubscriptionFetchPreflightTest {

    /** A local listener that answers (or stalls) instead of the core. */
    private class FakePeer(private val respond: (request: String) -> String?) : AutoCloseable {
        private val server = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
        val port: Int get() = server.localPort
        val received: MutableList<String> = Collections.synchronizedList(mutableListOf<String>())

        private val worker = Thread {
            while (!server.isClosed) {
                try {
                    server.accept().use { socket -> handle(socket) }
                } catch (_: IOException) {
                    return@Thread
                }
            }
        }

        init {
            worker.isDaemon = true
            worker.start()
        }

        private fun handle(socket: Socket) {
            socket.soTimeout = 2_000
            val buffer = ByteArrayOutputStream()
            val chunk = ByteArray(1024)
            while (!buffer.toString(Charsets.US_ASCII.name()).endsWith("\r\n\r\n")) {
                val read = socket.getInputStream().read(chunk)
                if (read < 0) break
                buffer.write(chunk, 0, read)
            }
            val request = buffer.toString(Charsets.US_ASCII.name())
            received.add(request)
            val response = respond(request) ?: return // stall: no bytes at all
            socket.getOutputStream().apply {
                write(response.toByteArray(Charsets.US_ASCII))
                flush()
            }
        }

        override fun close() {
            server.close()
        }
    }

    private val endpoint = SubscriptionFetchEndpoint(0, "generation-user", "generation-pass")

    private fun endpointFor(port: Int) = endpoint.copy(port = port)

    @Test fun anOpenProxyOnThePortIsUntrustedAndLearnsNothing() {
        FakePeer { "HTTP/1.1 200 OK\r\nContent-Length: 0\r\n\r\n" }.use { peer ->
            val failure = runCatching { SubscriptionFetchPreflight.verify(endpointFor(peer.port)) }
            assertTrue(failure.exceptionOrNull() is SubscriptionFetchPreflight.UntrustedPeerException)
            val seen = peer.received.joinToString("\n")
            assertTrue("the probe must be sent", seen.contains("Proxy-Connection: close"))
            assertFalse("no credentials may be sent to an unverified peer", seen.contains("generation-pass"))
            assertTrue("only the fixed sentinel destination may appear", seen.contains(SubscriptionFetchPreflight.SENTINEL_TARGET))
            assertFalse("no subscription host may be sent", seen.contains("sub."))
        }
    }

    @Test fun aPeerThatRejectsThisGenerationsCredentialsIsUntrusted() {
        FakePeer { "HTTP/1.1 407 Proxy Authentication Required\r\nContent-Length: 0\r\n\r\n" }.use { peer ->
            val failure = runCatching { SubscriptionFetchPreflight.verify(endpointFor(peer.port)) }
            assertTrue(failure.exceptionOrNull() is SubscriptionFetchPreflight.UntrustedPeerException)
            assertTrue(peer.received.size >= 2)
            assertTrue(peer.received.last().contains("Proxy-Authorization: Basic "))
        }
    }

    @Test fun aPeerThatStallsIsUntrustedInsteadOfATransportFailure() {
        FakePeer { null }.use { peer ->
            val failure = runCatching {
                SubscriptionFetchPreflight.verify(endpointFor(peer.port), timeoutMillis = 400)
            }
            val error = failure.exceptionOrNull()
            assertTrue(
                "a stalling listener must not become a fallback trigger, was $error",
                error is SubscriptionFetchPreflight.UntrustedPeerException
            )
        }
    }

    @Test fun aCoreLikePeerPasses() {
        FakePeer { request ->
            if (request.contains("Proxy-Authorization:")) {
                "HTTP/1.1 502 Bad Gateway\r\nContent-Length: 0\r\n\r\n"
            } else {
                "HTTP/1.1 407 Proxy Authentication Required\r\nContent-Length: 0\r\n\r\n"
            }
        }.use { peer ->
            SubscriptionFetchPreflight.verify(endpointFor(peer.port))
            assertTrue(peer.received.size == 2)
            assertFalse(peer.received.first().contains("Proxy-Authorization:"))
            assertTrue(peer.received.last().contains("Proxy-Authorization: Basic "))
        }
    }

    @Test fun aRefusedConnectionStaysATransportFailure() {
        val closed = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
        val port = closed.localPort
        closed.close()
        val failure = runCatching { SubscriptionFetchPreflight.verify(endpointFor(port), timeoutMillis = 400) }
        val error = failure.exceptionOrNull()
        assertTrue("nothing listens: keep the transport type, was $error", error is java.net.ConnectException)
    }

    @Test fun statusLinesAreParsedStrictly() {
        assertTrue(SubscriptionFetchPreflight.parseStatus("HTTP/1.1 407 Proxy Authentication Required") == 407)
        assertTrue(SubscriptionFetchPreflight.parseStatus("HTTP/1.0 502 Bad Gateway") == 502)
        assertTrue(SubscriptionFetchPreflight.parseStatus("garbage") == null)
        assertTrue(SubscriptionFetchPreflight.parseStatus("HTTP/1.1 not-a-code") == null)
        assertTrue(SubscriptionFetchPreflight.parseStatus("") == null)
    }
}
