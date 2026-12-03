package io.nekohasekai.sagernet.bg

import java.io.IOException

private val recoverableSwitchErrors = setOf(
    "node_tag_not_found", "clash_api_disabled", "node_select_failed",
    "node_select_not_confirmed", "node_select_unsupported",
)

/** A failed or unconfirmed hot switch can rebuild the requested profile without changing preferences. */
internal suspend fun <T> switchWithRebuild(
    id: Long, hot: suspend () -> T, confirmed: (T) -> Boolean, rebuild: suspend (Long) -> T,
): T {
    try {
        val status = hot()
        if (confirmed(status)) return status
    } catch (error: IOException) {
        if (error.message !in recoverableSwitchErrors) throw error
    }
    return rebuild(id)
}
