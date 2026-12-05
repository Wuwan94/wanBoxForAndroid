@file:Suppress("EXPERIMENTAL_API_USAGE")

package io.nekohasekai.sagernet.ktx

import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.*

fun block(block: suspend CoroutineScope.() -> Unit): suspend CoroutineScope.() -> Unit {
    return block
}

// L5: GlobalScope has no lifecycle and no error boundary. Existing call
// sites are migrated incrementally; new code must launch on an explicit
// scope (e.g. lifecycleScope / viewLifecycleOwner.lifecycleScope).
@Deprecated(
    "Launches on GlobalScope with no lifecycle or error boundary. " +
        "Launch on an explicit CoroutineScope instead (e.g. lifecycleScope.launch(Dispatchers.Default))."
)
fun runOnDefaultDispatcher(block: suspend CoroutineScope.() -> Unit) =
    GlobalScope.launch(Dispatchers.Default, block = block)

fun Fragment.runOnLifecycleDispatcher(block: suspend CoroutineScope.() -> Unit) =
    lifecycleScope.launch(Dispatchers.Default, block = block)

suspend fun <T> onDefaultDispatcher(block: suspend CoroutineScope.() -> T) =
    withContext(Dispatchers.Default, block = block)

// L5: see runOnDefaultDispatcher — GlobalScope entry point, kept only for
// the existing service-layer call sites until they grow explicit scopes.
@Deprecated(
    "Launches on GlobalScope with no lifecycle or error boundary. " +
        "Launch on an explicit CoroutineScope instead (e.g. lifecycleScope.launch(Dispatchers.IO))."
)
fun runOnIoDispatcher(block: suspend CoroutineScope.() -> Unit) =
    GlobalScope.launch(Dispatchers.IO, block = block)

suspend fun <T> onIoDispatcher(block: suspend CoroutineScope.() -> T) =
    withContext(Dispatchers.IO, block = block)

// P2-13/R4: deprecated GlobalScope wrapper kept only for legacy callers outside
// ConfigBuilder; ConfigBuilder toasts now use SagerNet.application.applicationScope.
@Deprecated(
    "Launches on GlobalScope with no lifecycle or error boundary. " +
        "Launch on an explicit CoroutineScope instead (e.g. lifecycleScope.launch(Dispatchers.Main.immediate))."
)
fun runOnMainDispatcher(block: suspend CoroutineScope.() -> Unit) =
    GlobalScope.launch(Dispatchers.Main.immediate, block = block)

suspend fun <T> onMainDispatcher(block: suspend CoroutineScope.() -> T) =
    withContext(Dispatchers.Main.immediate, block = block)
