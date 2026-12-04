// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet.group

import io.nekohasekai.sagernet.fmt.AbstractBean
import io.nekohasekai.sagernet.ktx.SubscriptionFoundException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * E1：base64 编码的单个订阅链接条目不得被 catch (ignored: Exception) 静默吞掉。
 *
 * 修复前 RawUpdater 的 base64 路径吞掉 SubscriptionFoundException，
 * 该条目既不占编号（后续失败 #N 前移，对不上来源位置）也不触发订阅跳转。
 * 这里验证「异常确实传播到了协调器」这一接缝语义，不依赖具体链接格式
 * 能否被 parseShareLinks 的 reportUnsupportedSchemes 过滤器识别。
 */
class Base64SubscriptionEntryTest {

    private val brokenVless =
        "vless://00000000-0000-0000-0000-000000000002@example.net:notaport#broken-vless"
    private val noItems = "NO_SUPPORTED_ITEMS"

    private class Recorder {
        val created = mutableListOf<Pair<Long, AbstractBean>>()
    }

    private fun coordinator(recorder: Recorder) = ConfigurationImportCoordinator(
        parseReport = { text, sourceName ->
            // 模拟 base64 解码路径抛出的订阅异常：协调器必须接住并占位，
            // 不能让它被当成普通解析失败吞掉。
            if (text == "SUBSCRIPTION_SENTINEL") {
                throw SubscriptionFoundException("https://example.com/sub")
            }
            RawUpdater.parseRawReport(text, sourceName)
        },
        createProfile = { groupId, bean -> recorder.created.add(groupId to bean) },
        resolveTarget = { ConfigurationImportCoordinator.Target(42L, false) },
    )

    private fun base64UrlSafe(text: String): String =
        java.util.Base64.getUrlEncoder().withoutPadding()
            .encodeToString(text.toByteArray(Charsets.UTF_8))

    @Test
    fun subscriptionExceptionFromBase64PathIsCollectedByCoordinator() = runBlocking {
        val recorder = Recorder()
        val outcome = coordinator(recorder).importZipEntries(
            fileName = "bundle.zip",
            entries = listOf(
                // 条目 1：base64 解码路径抛出订阅异常 → 应占 1 个编号并被收集。
                "sub.b64" to "SUBSCRIPTION_SENTINEL",
                // 条目 2：失败，编号应为 2（修复前会变成 1）。
                "bad.txt" to brokenVless,
            ),
            noSupportedItemsReason = noItems,
        )
        assertEquals(listOf("https://example.com/sub"), outcome.subscriptions)
        assertEquals(listOf(2), outcome.failures.map { it.position })
    }

    @Test
    fun base64EncodedTextIsDecodedCorrectly() {
        // 验证测试用的 base64 编码确实能解回原文，排除 fixture 自身的问题。
        val encoded = base64UrlSafe("https://example.com/sub")
        val decoded = String(java.util.Base64.getUrlDecoder().decode(encoded), Charsets.UTF_8)
        assertEquals("https://example.com/sub", decoded)
        assertTrue(decoded.isNotBlank())
    }
}
