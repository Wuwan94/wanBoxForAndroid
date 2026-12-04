// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet.group

import io.nekohasekai.sagernet.fmt.AbstractBean
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * L5 里程碑：ConfigurationImportCoordinator 的编排行为。
 * 解析走真实 RawUpdater（与 ImportFailureReportTest 相同的 JVM 路径），
 * 建库与目标组解析用 fake 接缝记录调用，保证失败编号、去重与订阅收集不变。
 */
class ConfigurationImportCoordinatorTest {

    private val goodVless =
        "vless://00000000-0000-0000-0000-000000000001@example.com:443?encryption=none&security=tls#good-vless"
    private val goodTrojan = "trojan://secret@example.org:443?security=tls#good-trojan"
    private val brokenVless =
        "vless://00000000-0000-0000-0000-000000000002@example.net:notaport#broken-vless"
    private val subscriptionLink = "sn://subscription?url=https%3A%2F%2Fexample.com%2Fsub"
    private val noItems = "NO_SUPPORTED_ITEMS"

    private class Recorder {
        val created = mutableListOf<Pair<Long, AbstractBean>>()
    }

    private fun coordinator(
        recorder: Recorder,
        deduplicate: Boolean = false,
        targetGroupId: Long = 42L,
    ) = ConfigurationImportCoordinator(
        createProfile = { groupId, bean -> recorder.created.add(groupId to bean) },
        resolveTarget = {
            ConfigurationImportCoordinator.Target(targetGroupId, deduplicate)
        },
    )

    @Test
    fun textImportSuccessCreatesEveryProxyInOrder() = runBlocking {
        val recorder = Recorder()
        val outcome = coordinator(recorder).importText(
            listOf(goodVless, goodTrojan).joinToString("\n"),
            sourceName = "nodes.txt",
            noSupportedItemsReason = noItems,
        )

        assertEquals(2, outcome.createdCount)
        assertTrue(outcome.failures.isEmpty())
        assertTrue(outcome.subscriptions.isEmpty())
        assertEquals(42L, outcome.targetGroupId)
        assertEquals(
            listOf("good-vless", "good-trojan"),
            recorder.created.map { it.second.displayName() },
        )
        assertTrue(recorder.created.all { it.first == 42L })
    }

    @Test
    fun textImportPartialFailureKeepsNumberingAndCreatesTheRest() = runBlocking {
        val recorder = Recorder()
        val outcome = coordinator(recorder).importText(
            listOf(goodVless, brokenVless).joinToString("\n"),
            sourceName = "nodes.txt",
            noSupportedItemsReason = noItems,
        )

        assertEquals(1, outcome.createdCount)
        assertEquals(1, outcome.failures.size)
        assertEquals(2, outcome.failures.single().position)
        assertEquals("vless", outcome.failures.single().kind)
        // 普通文件路径把失败来源盖成文件名（与原 Fragment 行为一致）
        assertEquals("nodes.txt", outcome.failures.single().source)
    }

    @Test
    fun textImportAllFailureCreatesNothing() = runBlocking {
        val recorder = Recorder()
        val outcome = coordinator(recorder).importText(
            brokenVless,
            sourceName = "nodes.txt",
            noSupportedItemsReason = noItems,
        )

        assertEquals(0, outcome.createdCount)
        assertEquals(listOf(1), outcome.failures.map { it.position })
        assertNull(outcome.targetGroupId)
        assertTrue(recorder.created.isEmpty())
    }

    @Test
    fun textImportSubscriptionLinkIsCollectedNotCreated() = runBlocking {
        val recorder = Recorder()
        val outcome = coordinator(recorder).importText(
            subscriptionLink,
            sourceName = "sub.txt",
            noSupportedItemsReason = noItems,
        )

        assertEquals(listOf(subscriptionLink), outcome.subscriptions)
        assertEquals(0, outcome.createdCount)
        assertTrue(outcome.failures.isEmpty())
        assertTrue(recorder.created.isEmpty())
    }

    @Test
    fun blankTextImportYieldsTheFallbackFailure() = runBlocking {
        val recorder = Recorder()
        val outcome = coordinator(recorder).importText(
            "   ",
            sourceName = "empty.txt",
            noSupportedItemsReason = noItems,
        )

        assertEquals(0, outcome.createdCount)
        assertEquals(1, outcome.failures.size)
        val failure = outcome.failures.single()
        assertEquals(1, failure.position)
        assertEquals("file", failure.kind)
        assertEquals(noItems, failure.reason)
        assertEquals("empty.txt", failure.source)
    }

    @Test
    fun zipImportSubscriptionEntryDoesNotAbortOtherEntries() = runBlocking {
        val recorder = Recorder()
        val outcome = coordinator(recorder).importZipEntries(
            fileName = "bundle.zip",
            // #N 是整个压缩包内的项目序号（一个条目可占多个号），
            // 第几个文件看 failure.source 的 [zip [k] 名]。
            entries = listOf(
                "sub.txt" to subscriptionLink,
                "nodes.txt" to goodVless,
            ),
            noSupportedItemsReason = noItems,
        )

        assertEquals(listOf(subscriptionLink), outcome.subscriptions)
        assertEquals(1, outcome.createdCount)
        assertTrue(outcome.failures.isEmpty())
        assertEquals(listOf("good-vless"), recorder.created.map { it.second.displayName() })
    }

    @Test
    fun zipImportMergesFailuresWithSingleNumberingAndEntrySources() = runBlocking {
        val recorder = Recorder()
        val outcome = coordinator(recorder).importZipEntries(
            fileName = "bundle.zip",
            entries = listOf(
                "a.txt" to brokenVless,
                "b.txt" to listOf(goodTrojan, brokenVless).joinToString("\n"),
            ),
            noSupportedItemsReason = noItems,
        )

        assertEquals(1, outcome.createdCount)
        // merge 负责统一编号：第一个 entry 的失败是 1，第二个 entry 的失败接续为 3
        assertEquals(listOf(1, 3), outcome.failures.map { it.position })
        assertEquals(
            listOf("bundle.zip [1] a.txt", "bundle.zip [2] b.txt"),
            outcome.failures.map { it.source },
        )
    }

    // ---- ZIP 失败编号 = 来源中的原始条目位置（merge 的单一 1-based 序列）----
    // 被跳过的订阅条目仍占据它在来源里的位置，后续失败编号不得前移。

    @Test
    fun zipFailureAfterSkippedSubscriptionEntryPointsToItsSourcePosition() = runBlocking {
        val recorder = Recorder()
        val outcome = coordinator(recorder).importZipEntries(
            fileName = "bundle.zip",
            entries = listOf(
                "sub.txt" to subscriptionLink,
                "bad.txt" to brokenVless,
            ),
            noSupportedItemsReason = noItems,
        )

        assertEquals(listOf(subscriptionLink), outcome.subscriptions)
        assertEquals(0, outcome.createdCount)
        assertEquals(listOf(2), outcome.failures.map { it.position })
        assertEquals(listOf("bundle.zip [2] bad.txt"), outcome.failures.map { it.source })
        assertEquals(
            listOf("#2 [bundle.zip [2] bad.txt] vless「broken-vless」: ${outcome.failures.single().reason}"),
            outcome.failures.map { it.line() },
        )
    }

    @Test
    fun zipConsecutiveFailuresAroundSkippedSubscriptionsKeepSourcePositions() = runBlocking {
        val recorder = Recorder()
        val outcome = coordinator(recorder).importZipEntries(
            fileName = "bundle.zip",
            entries = listOf(
                "a.txt" to listOf(brokenVless, brokenVless).joinToString("\n"), // 项目 1、2：连续失败
                "sub1.txt" to subscriptionLink,                                // 项目 3：跳过
                "sub2.txt" to subscriptionLink,                                // 项目 4：跳过
                "b.txt" to listOf(goodTrojan, brokenVless).joinToString("\n"),  // 项目 5 成功、6 失败
                "c.txt" to brokenVless,                                        // 项目 7：失败
            ),
            noSupportedItemsReason = noItems,
        )

        assertEquals(listOf(subscriptionLink, subscriptionLink), outcome.subscriptions)
        assertEquals(1, outcome.createdCount)
        assertEquals(listOf("good-trojan"), recorder.created.map { it.second.displayName() })
        assertEquals(listOf(1, 2, 6, 7), outcome.failures.map { it.position })
        assertEquals(
            listOf(
                "bundle.zip [1] a.txt",
                "bundle.zip [1] a.txt",
                "bundle.zip [4] b.txt",
                "bundle.zip [5] c.txt",
            ),
            outcome.failures.map { it.source },
        )
    }

    @Test
    fun zipSubscriptionLineInsideAMultiLinkEntryStillOccupiesItsPosition() = runBlocking {
        // 多链接条目里的订阅行被静默跳过（不抛 SubscriptionFoundException），
        // 但它在该条目里占第 1 位，后续条目的编号必须接在第 2 位之后。
        val recorder = Recorder()
        val outcome = coordinator(recorder).importZipEntries(
            fileName = "bundle.zip",
            entries = listOf(
                "mixed.txt" to listOf(subscriptionLink, brokenVless).joinToString("\n"),
                "bad.txt" to brokenVless,
            ),
            noSupportedItemsReason = noItems,
        )

        assertTrue(outcome.subscriptions.isEmpty())
        assertEquals(listOf(2, 3), outcome.failures.map { it.position })
        assertEquals(
            listOf("bundle.zip [1] mixed.txt", "bundle.zip [2] bad.txt"),
            outcome.failures.map { it.source },
        )
    }

    @Test
    fun zipWithOnlySkippedSubscriptionEntriesReportsNothingAndCreatesNothing() = runBlocking {
        val recorder = Recorder()
        val outcome = coordinator(recorder).importZipEntries(
            fileName = "subs.zip",
            entries = listOf(
                "sub1.txt" to subscriptionLink,
                "sub2.txt" to subscriptionLink,
            ),
            noSupportedItemsReason = noItems,
        )

        assertEquals(listOf(subscriptionLink, subscriptionLink), outcome.subscriptions)
        assertEquals(0, outcome.createdCount)
        assertTrue(outcome.failures.isEmpty())
        assertNull(outcome.targetGroupId)
        assertTrue(recorder.created.isEmpty())
    }

    @Test
    fun textImportNumberingIsUnchangedBySkippedSubscriptionLines() = runBlocking {
        // 非 ZIP：单个文本来源内的位置本来就是原始位置，修复前后一致。
        val recorder = Recorder()
        val outcome = coordinator(recorder).importText(
            listOf(subscriptionLink, brokenVless, goodTrojan, brokenVless).joinToString("\n"),
            sourceName = "nodes.txt",
            noSupportedItemsReason = noItems,
        )

        assertEquals(1, outcome.createdCount)
        assertEquals(listOf(2, 4), outcome.failures.map { it.position })
        assertEquals(listOf("nodes.txt", "nodes.txt"), outcome.failures.map { it.source })
    }

    @Test
    fun textImportAllFailingWithSkippedSubscriptionLineKeepsPositions() = runBlocking {
        val recorder = Recorder()
        val outcome = coordinator(recorder).importText(
            listOf(subscriptionLink, brokenVless).joinToString("\n"),
            sourceName = "nodes.txt",
            noSupportedItemsReason = noItems,
        )

        assertEquals(0, outcome.createdCount)
        assertEquals(listOf(2), outcome.failures.map { it.position })
        assertNull(outcome.targetGroupId)
    }

    @Test
    fun zipImportEmptyArchiveYieldsSingleFileFailure() = runBlocking {
        val recorder = Recorder()
        val outcome = coordinator(recorder).importZipEntries(
            fileName = "empty.zip",
            entries = emptyList(),
            noSupportedItemsReason = noItems,
        )

        assertEquals(0, outcome.createdCount)
        assertEquals(1, outcome.failures.size)
        val failure = outcome.failures.single()
        assertEquals(1, failure.position)
        assertEquals("file", failure.kind)
        assertEquals(noItems, failure.reason)
        assertEquals("empty.zip", failure.source)
    }

    @Test
    fun zipImportBlankEntryYieldsFallbackFailureWithEntrySource() = runBlocking {
        val recorder = Recorder()
        val outcome = coordinator(recorder).importZipEntries(
            fileName = "bundle.zip",
            entries = listOf("blank.txt" to "  "),
            noSupportedItemsReason = noItems,
        )

        assertEquals(0, outcome.createdCount)
        assertEquals(1, outcome.failures.size)
        assertEquals(noItems, outcome.failures.single().reason)
        assertEquals("bundle.zip [1] blank.txt", outcome.failures.single().source)
    }

    @Test
    fun deduplicationAppliesWhenTargetRequestsIt() = runBlocking {
        val recorder = Recorder()
        val outcome = coordinator(recorder, deduplicate = true).importText(
            listOf(goodVless, goodVless).joinToString("\n"),
            sourceName = "dup.txt",
            noSupportedItemsReason = noItems,
        )

        assertEquals(1, outcome.createdCount)
        assertEquals(1, recorder.created.size)
    }

    @Test
    fun duplicatesKeptWhenTargetDoesNotRequestDeduplication() = runBlocking {
        val recorder = Recorder()
        val outcome = coordinator(recorder, deduplicate = false).importText(
            listOf(goodVless, goodVless).joinToString("\n"),
            sourceName = "dup.txt",
            noSupportedItemsReason = noItems,
        )

        assertEquals(2, outcome.createdCount)
        assertEquals(2, recorder.created.size)
    }
}
