// @author 雾晚
package io.nekohasekai.sagernet.bg.proto

import io.nekohasekai.sagernet.bg.RootModuleClient
import kotlinx.coroutines.CancellationException
import java.io.IOException

/**
 * P1-10: where the loopback Clash controller may be reached with the secret.
 *
 * Every client that sends `Authorization: Bearer <clashApiSecret>` MUST obtain
 * its base URL here first, and MUST NOT read the secret when this throws: a
 * listener on 127.0.0.1 that root has not tied to the running core (core not
 * running yet, crashed, or the port taken by another local process) never
 * receives the secret (Fail-Closed).
 */
internal fun interface ClashControllerEndpoint {
    /** `http://127.0.0.1:<port>/`, or [IOException] `controller_unverified`. */
    suspend fun verifiedBaseUrl(): String
}

/**
 * Asks the root module (`wanboxctl clash endpoint`, run as root) whether the
 * running core owns the controller listener; the port comes from that answer,
 * never from a constant. Only a verified answer is cached, for [ttlMs], so a
 * burst of probes (one delay test per node) costs one `su` spawn instead of
 * one per request; a failure is never cached and is re-checked next time.
 */
internal class RootVerifiedClashEndpoint(
    private val verify: suspend () -> RootModuleClient.Status = { RootModuleClient.call("clash endpoint") },
    private val ttlMs: Long = DEFAULT_TTL_MS,
    private val nowMs: () -> Long = { android.os.SystemClock.elapsedRealtime() },
) : ClashControllerEndpoint {
    private var cachedUrl: String? = null
    private var cachedUntilMs: Long = Long.MIN_VALUE

    init { require(ttlMs > 0) }

    override suspend fun verifiedBaseUrl(): String {
        synchronized(this) {
            val url = cachedUrl
            if (url != null && nowMs() < cachedUntilMs) return url
            cachedUrl = null
        }
        val status = try {
            verify()
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            // An old module does not know `clash endpoint` and answers with a
            // stable "arguments_invalid"/"unknown_command" token. That is an
            // upgrade problem, not a transient verification failure: surface it
            // distinctly so the UI can ask the user to update the module.
            if (e.message in MODULE_UPDATE_CODES) throw IOException("module_update_required", e)
            throw IOException("controller_unverified", e)
        } catch (e: Exception) {
            throw IOException("controller_unverified", e)
        }
        val port = status.clashApiPort
        if (!status.connected || port !in 1..65535) throw IOException("controller_unverified")
        val url = "http://127.0.0.1:$port/"
        synchronized(this) {
            cachedUrl = url
            cachedUntilMs = nowMs() + ttlMs
        }
        return url
    }

    companion object {
        private const val DEFAULT_TTL_MS = 3_000L
        private val MODULE_UPDATE_CODES = setOf("arguments_invalid", "unknown_command")

        /** Process-wide instance shared by the dashboard, policy groups, delay probes and mode switch. */
        val shared: RootVerifiedClashEndpoint by lazy { RootVerifiedClashEndpoint() }
    }
}
