// @author 雾晚
package io.nekohasekai.sagernet.bg.proto

import io.nekohasekai.sagernet.bg.RootModuleClient
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.IOException

/** P1-10: the controller port comes only from the root-verified `clash endpoint` answer. */
class ClashControllerEndpointTest {
    private fun status(phase: String = "connected", port: Int = 0) = RootModuleClient.Status(
        phase = phase, revision = "r1", runningRevision = "r1", profileId = 1,
        profileName = "p", stats = null, clashApiPort = port,
    )

    @Test
    fun portComesFromTheRootVerifiedAnswer() = runBlocking {
        val endpoint = RootVerifiedClashEndpoint(verify = { status(port = 41234) }, ttlMs = 1, nowMs = { 0L })
        assertEquals("http://127.0.0.1:41234/", endpoint.verifiedBaseUrl())
    }

    @Test
    fun failsClosedWhenRootCannotVerifyTheListener() {
        val cases = listOf<suspend () -> RootModuleClient.Status>(
            { throw IOException("clash_listener_unverified") },
            { throw IOException("module_not_running") },
            { status(phase = "stopped", port = 9090) },
            { status(port = 0) },
            { status(port = 70000) },
        )
        for (verify in cases) {
            val endpoint = RootVerifiedClashEndpoint(verify = verify, ttlMs = 1, nowMs = { 0L })
            val error = assertThrows(IOException::class.java) { runBlocking { endpoint.verifiedBaseUrl() } }
            assertEquals("controller_unverified", error.message)
        }
    }

    @Test
    fun onlySuccessesAreCachedAndOnlyWithinTheTtl() = runBlocking {
        var now = 0L
        var calls = 0
        var answer: () -> RootModuleClient.Status = { throw IOException("clash_listener_unverified") }
        val endpoint = RootVerifiedClashEndpoint(verify = { calls++; answer() }, ttlMs = 1_000, nowMs = { now })
        assertThrows(IOException::class.java) { runBlocking { endpoint.verifiedBaseUrl() } }
        answer = { status(port = 9090) }
        assertEquals("http://127.0.0.1:9090/", endpoint.verifiedBaseUrl())
        assertEquals(2, calls) // the failure was not cached
        now = 999
        endpoint.verifiedBaseUrl()
        assertEquals(2, calls)
        now = 1_000
        answer = { throw IOException("clash_listener_unverified") }
        assertThrows(IOException::class.java) { runBlocking { endpoint.verifiedBaseUrl() } }
        assertEquals(3, calls)
    }

    @Test
    fun oldModuleUnknownCommandIsReportedAsAnUpgradeRequirement() {
        // R3: a module that predates `clash endpoint` answers arguments_invalid /
        // unknown_command. The app must not fold that into a generic verification
        // failure, otherwise the user never learns that the module needs updating.
        for (code in listOf("arguments_invalid", "unknown_command")) {
            val endpoint = RootVerifiedClashEndpoint(
                verify = { throw IOException(code) }, ttlMs = 1, nowMs = { 0L },
            )
            val error = assertThrows(IOException::class.java) { runBlocking { endpoint.verifiedBaseUrl() } }
            assertEquals("module_update_required", error.message)
        }
    }

    @Test
    fun parsesOnlyAVerifiedClashApiPort() {
        fun parse(clash: String) = RootModuleClient.parseResponse(
            """{"schemaVersion":1,"ok":true,"state":{"phase":"connected","clashApi":$clash}}""",
        ).clashApiPort
        assertEquals(41234, parse("""{"port":41234,"verified":true}"""))
        assertEquals(0, parse("""{"port":41234,"verified":false}"""))
        assertEquals(0, parse("""{"port":41234}"""))
        assertEquals(0, parse("""{"port":"41234","verified":true}"""))
        assertEquals(0, parse("""{"port":0,"verified":true}"""))
        assertEquals(0, parse("""{"port":65536,"verified":true}"""))
    }
}
