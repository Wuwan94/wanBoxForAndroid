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

    /** L2：记录键对应的组 id；非记录键或后缀不是数字时返回 null（含负数 id）。 */
    fun groupIdOf(key: String): Long? =
        if (key.startsWith(PREFIX)) key.removePrefix(PREFIX).toLongOrNull() else null
}
