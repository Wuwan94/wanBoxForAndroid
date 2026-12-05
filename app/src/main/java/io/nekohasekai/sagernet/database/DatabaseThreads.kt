// @author 雾晚
package io.nekohasekai.sagernet.database

import android.os.Looper
import android.os.StrictMode
import java.util.concurrent.Callable
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors

/**
 * P2-12: none of the Room databases allow main-thread queries any more.
 *
 * Coroutine callers move DAO work into `withContext(Dispatchers.IO)`. This
 * object only covers the few framework callbacks that must answer
 * synchronously (preference summaries, widget renders, crash reports, the
 * cold path of cached values such as [DataStore.currentGroupId]): off the main
 * thread the block runs inline; on the main thread it runs on a small worker
 * and the caller waits, so Room never sees a main-thread query. Debug builds
 * flag each bridged call through StrictMode's custom slow-call detector so
 * the remaining sites stay visible.
 */
object DatabaseThreads {

    private val bridge = Executors.newFixedThreadPool(2) { runnable ->
        Thread(runnable, "db-main-bridge").apply { isDaemon = true }
    }

    /** False when no Android main looper exists (JVM unit tests). */
    fun isMainThread(): Boolean = try {
        val main = Looper.getMainLooper()
        main != null && main.thread === Thread.currentThread()
    } catch (_: Throwable) {
        false
    }

    fun <T> blockingOffMain(block: () -> T): T {
        if (!isMainThread()) return block()
        runCatching { StrictMode.noteSlowCall("database access bridged off the main thread") }
        return try {
            bridge.submit(Callable(block)).get()
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            throw e
        } catch (e: ExecutionException) {
            throw e.cause ?: e
        }
    }
}
