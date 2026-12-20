// @author 雾晚
package io.nekohasekai.sagernet

import io.nekohasekai.sagernet.bg.RootModuleChannelGate
import io.nekohasekai.sagernet.bg.RootModuleChannelInfo
import io.nekohasekai.sagernet.bg.RootModuleReadQuery
import io.nekohasekai.sagernet.bg.RootModuleChannelTransport
import io.nekohasekai.sagernet.bg.ChannelHttpException
import io.nekohasekai.sagernet.bg.channelUrl
import io.nekohasekai.sagernet.bg.isLongRouteTraceMode
import io.nekohasekai.sagernet.bg.parseChannelInfo
import io.nekohasekai.sagernet.bg.parseRetryAfterMillis
import io.nekohasekai.sagernet.bg.routeTraceUrl
import org.junit.Assert.*
import org.junit.Test
import kotlinx.coroutines.runBlocking
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.SocketException
import java.util.concurrent.atomic.AtomicInteger

/**
 * The loopback read channel is discovered from a `wanboxctl channel`
 * response whose exact nesting is owned by the module side; the parser is
 * deliberately tolerant about location and strict about shape. The gate
 * pins the failure contract: any failure drops the coordinates and cools
 * rediscovery down, reads fall back to the su bridge meanwhile.
 */
class RootModuleChannelTest {
    private val token = "0123456789abcdef0123456789abcdef"

    @Test fun parsesChannelJsonShape() {
        val info = parseChannelInfo("""{"port": 18080, "token": "$token", "pid": 4242}""")
        assertEquals(18080, info?.port)
        assertEquals(token, info?.token)
    }

    @Test fun parsesCoordinatesNestedInSchemaEnvelope() {
        val info = parseChannelInfo(
            """{"schemaVersion":1,"ok":true,"state":{"phase":"connected",""" +
                """"channel":{"port":9091,"token":"$token"}}}""")
        assertEquals(9091, info?.port)
        assertEquals(token, info?.token)
    }

    @Test fun parsesCoordinatesSplitAcrossNestedObjectsAndArrays() {
        val info = parseChannelInfo(
            """{"state":{"listeners":[{"port":7777}],"auth":{"token":"$token"}}}""")
        assertEquals(7777, info?.port)
        assertEquals(token, info?.token)
    }

    @Test fun rejectsErrorEnvelopeFromModuleWithoutChannel() {
        assertNull(parseChannelInfo("""{"schemaVersion":1,"ok":false,"error":"unknown_command"}"""))
    }

    @Test fun rejectsNonJsonAndPartialPayloads() {
        assertNull(parseChannelInfo(""))
        assertNull(parseChannelInfo("not json"))
        assertNull(parseChannelInfo("null"))
        assertNull(parseChannelInfo("""{"port": 8080}"""))
        assertNull(parseChannelInfo("""{"token": "$token"}"""))
    }

    @Test fun rejectsMalformedCoordinates() {
        // Token must be exactly 32 hex characters.
        assertNull(parseChannelInfo("""{"port":8080,"token":"0123456789abcdef"}"""))
        assertNull(parseChannelInfo("""{"port":8080,"token":"0123456789abcdef0123456789abcdeg"}"""))
        assertNull(parseChannelInfo("""{"port":8080,"token":12345678901234567890123456789012}"""))
        // Port must be a JSON number in 1..65535, not a string or a float.
        assertNull(parseChannelInfo("""{"port":0,"token":"$token"}"""))
        assertNull(parseChannelInfo("""{"port":65536,"token":"$token"}"""))
        assertNull(parseChannelInfo("""{"port":-1,"token":"$token"}"""))
        assertNull(parseChannelInfo("""{"port":"8080","token":"$token"}"""))
        assertNull(parseChannelInfo("""{"port":8080.5,"token":"$token"}"""))
        // Boundary ports are valid.
        assertEquals(1, parseChannelInfo("""{"port":1,"token":"$token"}""")?.port)
        assertEquals(65535, parseChannelInfo("""{"port":65535,"token":"$token"}""")?.port)
    }

    @Test fun gateServesStoredInfoUntilFailure() {
        var now = 1_000L
        val gate = RootModuleChannelGate(30_000L) { now }
        assertNull(gate.info())
        assertTrue(gate.attemptAllowed())

        val info = parseChannelInfo("""{"port":8080,"token":"$token"}""")!!
        gate.store(info)
        assertEquals(info, gate.info())
        assertTrue(gate.attemptAllowed())
    }

    @Test fun failureDropsInfoAndCooldownThrottlesRediscovery() {
        var now = 0L
        val gate = RootModuleChannelGate(30_000L) { now }
        gate.store(parseChannelInfo("""{"port":8080,"token":"$token"}""")!!)

        gate.fail()
        assertNull(gate.info())
        assertFalse(gate.attemptAllowed())

        now += 29_999L
        assertFalse(gate.attemptAllowed())
        now += 1L
        assertTrue(gate.attemptAllowed())

        // A fresh failure restarts the full cooldown window.
        gate.fail()
        now += 29_999L
        assertFalse(gate.attemptAllowed())
        now += 1L
        assertTrue(gate.attemptAllowed())
    }

    @Test fun dropInfoForgetsCoordinatesWithoutCooldown() {
        var now = 5_000L
        val gate = RootModuleChannelGate(30_000L) { now }
        gate.store(parseChannelInfo("""{"port":8080,"token":"$token"}""")!!)

        gate.dropInfo()
        assertNull(gate.info())
        // Rediscovery is allowed immediately: invalidation is not a failure.
        assertTrue(gate.attemptAllowed())
    }

    @Test fun channelUrlsMatchTheContract() {
        val info = parseChannelInfo("""{"port":18080,"token":"$token"}""")!!
        assertEquals("http://127.0.0.1:18080/v1/status",
            channelUrl(info, RootModuleReadQuery.STATUS, 0, null))
        assertEquals("http://127.0.0.1:18080/v1/dashboard",
            channelUrl(info, RootModuleReadQuery.DASHBOARD, 0, null))
        assertEquals("http://127.0.0.1:18080/v1/status?wait=25&since=rev+1%262",
            channelUrl(info, RootModuleReadQuery.STATUS, 25, "rev 1&2"))
    }

    @Test fun diagnosticsEncodeTargetsAndKeepTokenOutOfTheUrl() {
        val info = parseChannelInfo("""{"port":18080,"token":"$token"}""")!!
        assertEquals("http://127.0.0.1:18080/v1/route-trace?target=2001%3Adb8%3A%3A1&network=udp&port=443&mode=trace",
            routeTraceUrl(info, "2001:db8::1", "udp", 443, "trace"))
        val url = routeTraceUrl(info, "中国.example", "tcp", 53, "dns-aaaa")
        assertTrue(url.endsWith("target=%E4%B8%AD%E5%9B%BD.example&network=tcp&port=53&mode=dns-aaaa"))
        assertFalse(url.contains(token))
    }

    @Test fun retryAfterSecondsAreParsedAndCappedAtOneSecond() {
        assertEquals(1_000L, parseRetryAfterMillis("1"))
        assertEquals(0L, parseRetryAfterMillis("0"))
        assertEquals(1_000L, parseRetryAfterMillis("60"))
        for (invalid in listOf(null, "", "abc", "-1")) {
            assertEquals(200L, parseRetryAfterMillis(invalid))
        }
        assertEquals(500L, parseRetryAfterMillis("1", defaultMs = 200L, maxMs = 500L))
        assertTrue(parseRetryAfterMillis("9223372036854775807") <= 1_000L)
    }

    @Test fun routeTraceLongModeClassificationMatchesServerSlotPolicy() {
        for (mode in listOf("group-check", "speed-tool", "speed-direct", "speed-upload-default")) {
            assertTrue("$mode should use the long-request slot", isLongRouteTraceMode(mode))
        }
        for (mode in listOf("group-snapshot", "group-pin", "core-info", "trace")) {
            assertFalse("$mode should use the short-request slot", isLongRouteTraceMode(mode))
        }
    }

    @Test fun channelHttpExceptionCarriesStatusWithoutSensitiveMessage() {
        val error = ChannelHttpException(429, 1_000L)
        assertEquals(429, error.statusCode)
        assertEquals(1_000L, error.retryAfterMs)
        assertEquals("channel_http_rejected", error.message)
    }

    @Test fun shortRouteTraceRetriesOnceAfter429AndReturnsTheSuccessfulBody() = runBlocking {
        val (server, requests) = localRouteTraceServer { attempt ->
            if (attempt == 1) 429 to "busy" else 200 to "{\"ok\":true}"
        }
        try {
            val result = RootModuleChannelTransport.routeTrace(
                RootModuleChannelInfo(server.localPort, token), "proxy", "tcp", 443, "core-info",
            )
            assertEquals("{\"ok\":true}", result)
            assertEquals(2, requests.get())
        } finally {
            server.close()
        }
    }

    @Test fun longRouteTraceModesDoNotRetry429() = runBlocking {
        for (mode in listOf("group-check", "speed-upload-direct")) {
            val (server, requests) = localRouteTraceServer { 429 to "busy" }
            try {
                try {
                    RootModuleChannelTransport.routeTrace(
                        RootModuleChannelInfo(server.localPort, token), "proxy", "tcp", 443, mode,
                    )
                    fail("$mode must fail on 429")
                } catch (_: IOException) {
                    // The transport must expose the failure without retrying a long operation.
                }
                assertEquals("$mode request count", 1, requests.get())
            } finally {
                server.close()
            }
        }
    }

    @Test fun shortRouteTraceStopsAfterTwo429Responses() = runBlocking {
        val (server, requests) = localRouteTraceServer { 429 to "busy" }
        try {
            try {
                RootModuleChannelTransport.routeTrace(
                    RootModuleChannelInfo(server.localPort, token), "proxy", "tcp", 443, "core-info",
                )
                fail("second 429 must be surfaced")
            } catch (_: IOException) {
                // Expected after exactly one bounded retry.
            }
            assertEquals(2, requests.get())
        } finally {
            server.close()
        }
    }

    private fun localRouteTraceServer(
        response: (attempt: Int) -> Pair<Int, String>,
    ): Pair<ServerSocket, AtomicInteger> {
        val requests = AtomicInteger()
        val server = ServerSocket(0, 0, InetAddress.getByName("127.0.0.1"))
        val worker = Thread({
            while (!server.isClosed) {
                val client = try {
                    server.accept()
                } catch (_: SocketException) {
                    break
                }
                client.use { socket ->
                    try {
                        val reader = socket.getInputStream().bufferedReader(Charsets.US_ASCII)
                        var line = reader.readLine()
                        while (!line.isNullOrEmpty()) line = reader.readLine()

                        val attempt = requests.incrementAndGet()
                        val (status, body) = response(attempt)
                        val bodyBytes = body.toByteArray(Charsets.UTF_8)
                        val reason = when (status) {
                            200 -> "OK"
                            429 -> "Too Many Requests"
                            else -> "Error"
                        }
                        val headers = buildString {
                            append("HTTP/1.1 $status $reason\r\n")
                            append("Content-Type: application/json\r\n")
                            append("Content-Length: ${bodyBytes.size}\r\n")
                            append("Connection: close\r\n")
                            if (status == 429) append("Retry-After: 0\r\n")
                            append("\r\n")
                        }.toByteArray(Charsets.US_ASCII)
                        socket.getOutputStream().apply {
                            write(headers)
                            write(bodyBytes)
                            flush()
                        }
                    } catch (_: IOException) {
                        // The client disconnects immediately after a non-200 response.
                    }
                }
            }
        })
        worker.isDaemon = true
        worker.name = "route-trace-test-server"
        worker.start()
        return server to requests
    }
}
