// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet.bg

import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel

/** Click order is owned by one bounded queue, never racing per-row coroutines. @author 雾晚 */
internal class ProfileSelection(
    scope: CoroutineScope,
    save: suspend (Long) -> Unit,
    onError: (Exception) -> Unit,
    onRequest: () -> Unit = {},
    /** Called only for the latest intent once it settles (ok = module confirmed); superseded requests stay silent. */
    onSettled: (id: Long, ok: Boolean) -> Unit = { _, _ -> },
) {
    private val onRequest = onRequest
    private class Request(val id: Long)
    private val requests = Channel<Request>(Channel.CONFLATED)
    private val lock = Any()
    @Volatile private var pending: Request? = null
    val isSwitching: Boolean get() = pending != null
    /** Target of the latest unsettled intent, 0 when idle. UI shows it as "switching", never as selected. */
    val pendingId: Long get() = pending?.id ?: 0L

    private val worker = scope.launch {
        for (request in requests) {
            var ok = false
            var cancelled = false
            try { save(request.id); ok = true }
            catch (e: CancellationException) { cancelled = true; throw e }
            catch (e: Exception) { onError(e) }
            finally {
                val settled = synchronized(lock) {
                    if (pending === request) { pending = null; true } else false
                }
                if (settled && !cancelled) runCatching { onSettled(request.id, ok) }
            }
        }
    }.also { job -> job.invokeOnCompletion {
        synchronized(lock) { requests.cancel(); pending = null }
    } }

    fun request(id: Long): Boolean = synchronized(lock) {
        if (id <= 0 || !worker.isActive) return@synchronized false
        val previous = pending
        val request = Request(id)
        pending = request
        onRequest()
        if (requests.trySend(request).isSuccess) true else {
            pending = previous
            false
        }
    }
}
