// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet.group

import io.nekohasekai.sagernet.fmt.AbstractBean
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * E1：base64 编码的单个订阅链接条目应占 1 个编号并触发跳转。
 *
 * 修复前 RawUpdater 的 base64 路径用 catch (ignored: Exception) 吞掉了
 * SubscriptionFoundException：该条目既不占编号（后续失败 #N 前移，对不上
 * 来源位置），也不触发订阅跳转。
 */
class Base64SubscriptionEntryTest {

    private val brokenVless =
        "vless://00000000-0000-0000-0000-000000000002@example.net:notaport#broken-vless"
    private val subscriptionLink = "sn://subscription?url=https%3A%2F%2Fexample.com%2Fsub"
    private val noItems = "NO_SUPPORTED_ITEMS"

    private class Recorder {
        val created = mutableListOf<Pair<Long, AbstractBean>>()
    }

    private fun coordinator(recorder: Recorder) = ConfigurationImportCoordinator(
        createProfile = { groupId, bean -> recorder.created.add(groupId to bean) },
        resolveTarget = { ConfigurationImportCoordinator.Target(42L, false) },
    )

    private fun base64UrlSafe(text: String): String =
        java.util.Base64.getUrlEncoder().withoutPadding()
            .encodeToString(text.toByteArray(Charsets.UTF_8))

    @Test
    fun base64SubscriptionEntryOccupiesOnePositionAndIsCollected() = runBlocking {
        val recorder = Recorder()
        val outcome = coordinator(recorder).importZipEntries(
            fileName = "bundle.zip",
            entries = listOf(
                // 条目 1：base64 编码的单个订阅链接 → 应占 1 个编号并被收集。
                "sub.b64" to base64UrlSafe(subscriptionLink),
                // 条目 2：失败，编号应为 2（修复前会变成 1）。
                "bad.txt" to brokenVless,
            ),
            noSupportedItemsReason = noItems,
        )
        assertEquals(listOf(subscriptionLink), outcome.subscriptions)
        assertEquals(listOf(2), outcome.failures.map { it.position })
    }

    @Test
    fun base64SubscriptionEntryIsNotSwallowedInTextImport() = runBlocking {
        val recorder = Recorder()
        val outcome = coordinator(recorder).importText(
            base64UrlSafe(subscriptionLink),
            sourceName = "sub.b64",
            noSupportedItemsReason = noItems,
        )
        assertEquals(listOf(subscriptionLink), outcome.subscriptions)
        assertEquals(0, outcome.createdCount)
    }
}
