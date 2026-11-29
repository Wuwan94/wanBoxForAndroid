// @author 雾晚
package io.nekohasekai.sagernet.group

/**
 * Keys of the per-group "last update" records in the PublicDatabase key-value table.
 * They are local display state, not settings: excluded from portable backups and from the
 * group editor's input version.
 */
object SubscriptionUpdateRecordKeys {
    private const val PREFIX = "subscriptionLastUpdate_"
    private val pattern = Regex("subscriptionLastUpdate_\\d+")

    fun key(groupId: Long): String = PREFIX + groupId

    fun isRecordKey(key: String): Boolean = pattern.matches(key)
}
