package io.nekohasekai.sagernet.ui

import androidx.recyclerview.widget.DiffUtil
import io.nekohasekai.sagernet.database.ProxyEntity

/** Immutable input only: callers calculate on Default, publish list and updates together on Main. */
internal object NodeListDiff {
    fun calculate(oldIds: List<Long>, newIds: List<Long>, changedIds: Set<Long>): DiffUtil.DiffResult =
        DiffUtil.calculateDiff(object : DiffUtil.Callback() {
            override fun getOldListSize() = oldIds.size
            override fun getNewListSize() = newIds.size
            override fun areItemsTheSame(oldItemPosition: Int, newItemPosition: Int) =
                oldIds[oldItemPosition] == newIds[newItemPosition]
            override fun areContentsTheSame(oldItemPosition: Int, newItemPosition: Int) =
                newIds[newItemPosition] !in changedIds
        }, oldIds.size <= 1000 && newIds.size <= 1000)
}

/**
 * 节点行显示是否不变：比较行上展示用到的全部字段。漏一个字段，reload 时该行会保留旧文案
 * （preview.6 复审 P3-2：曾漏 `lastTestedAt`，「已过期」不会随新测速时间更新）。
 */
internal fun sameNodeDisplay(a: ProxyEntity?, b: ProxyEntity?): Boolean {
    if (a == null || b == null) return false
    if (a === b) return true
    return a.status == b.status && a.ping == b.ping && a.error == b.error &&
        a.tx == b.tx && a.rx == b.rx && a.groupId == b.groupId && a.type == b.type &&
        a.speedTestMode == b.speedTestMode &&
        a.speedTestDownloadBitsPerSecond == b.speedTestDownloadBitsPerSecond &&
        a.speedTestUploadBitsPerSecond == b.speedTestUploadBitsPerSecond &&
        a.lastTestedAt == b.lastTestedAt &&
        runCatching { a.displayName() == b.displayName() && a.displayAddress() == b.displayAddress() }
            .getOrDefault(false)
}
