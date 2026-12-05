// @author 雾晚
package io.nekohasekai.sagernet.bg.proto

import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.group.SubscriptionFetchCredentials
import java.io.IOException
import java.security.SecureRandom

/**
 * P1-10(b): the Clash controller port is chosen once and persisted, instead of
 * being hardcoded to 9090 in every generated config.
 *
 * A stored port is trusted as-is: while the core runs it owns that listener, so
 * probing it would misread the core itself as a conflict and change the config
 * on every reload (which restarts the core). The port is only reselected after
 * the module reports `core_start_failed` (the port was taken by another
 * process), via [invalidate].
 */
internal class ClashControllerPortSelector(
    private val readStored: () -> Int,
    private val writeStored: (Int) -> Unit,
    private val isFree: (Int) -> Boolean,
    private val randomPort: () -> Int,
) {
    fun current(): Int {
        val stored = readStored()
        if (stored in 1..65535) return stored
        val chosen = if (isFree(LEGACY_PORT)) LEGACY_PORT else pickFree()
        writeStored(chosen)
        return chosen
    }

    /** Called after the module failed to bind the stored port; picks a new one. */
    fun reselect(): Int {
        val chosen = pickFree()
        writeStored(chosen)
        return chosen
    }

    private fun pickFree(): Int {
        repeat(MAX_ATTEMPTS) {
            val candidate = randomPort()
            if (candidate in RANDOM_FIRST..RANDOM_LAST && candidate != LEGACY_PORT && isFree(candidate)) {
                return candidate
            }
        }
        throw IOException("no free loopback port for the clash controller")
    }

    companion object {
        const val LEGACY_PORT = 9090
        const val RANDOM_FIRST = 20000
        const val RANDOM_LAST = 60000
        private const val MAX_ATTEMPTS = 64
    }
}

object ClashControllerPort {
    const val LEGACY_PORT = ClashControllerPortSelector.LEGACY_PORT

    private val secureRandom by lazy { SecureRandom() }

    private val selector by lazy {
        ClashControllerPortSelector(
            readStored = { DataStore.clashApiControllerPort },
            writeStored = { DataStore.clashApiControllerPort = it },
            isFree = { SubscriptionFetchCredentials.isLoopbackPortFree(it) },
            randomPort = {
                ClashControllerPortSelector.RANDOM_FIRST +
                    secureRandom.nextInt(ClashControllerPortSelector.RANDOM_LAST - ClashControllerPortSelector.RANDOM_FIRST + 1)
            },
        )
    }

    /** `127.0.0.1:<port>` for the generated config. */
    fun current(): Int = selector.current()

    /** Clear the stored port so the next config build selects a free one. */
    fun invalidate() {
        DataStore.clashApiControllerPort = 0
    }

    internal fun reselect(): Int = selector.reselect()
}
