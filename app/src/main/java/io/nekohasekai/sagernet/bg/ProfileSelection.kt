// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet.bg

import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel

/** Click order is owned by one bounded queue, never racing per-row coroutines. @author 雾晚 */
internal class ProfileSelection(scope: CoroutineScope, save: suspend (Long) -> Unit, onError: (Exception) -> Unit, onRequest: () -> Unit = {}) {
    private val onRequest = onRequest
    private class Request(val id: Long)
    private val requests = Channel<Request>(Channel.CONFLATED)
    private val lock = Any()
    @Volatile private var pending: Request? = null
    val isSwitching: Boolean get() = pending != null

    private val worker = scope.launch {
        for (request in requests) {
            try { save(request.id) }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { onError(e) }
            finally {
                synchronized(lock) { if (pending === request) pending = null }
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
