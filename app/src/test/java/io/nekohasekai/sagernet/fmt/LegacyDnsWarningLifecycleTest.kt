// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet.fmt

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * PR #254 复审：明文 HTTP DNS 回退提醒的生命周期，按「一次 buildConfig 的 DNS 准备」断言。
 *
 * [build] 与 buildConfig 对三个入口的调用一一对应：dns-direct → [prepareDirectDnsAddress]，
 * dns-remote → [prepareRemoteDnsAddress]，本次构建实际生效的订阅 resolver（仅非测试构建）→
 * [prepareSubscriptionResolverAddresses]。设置页、配置导入（Throne 桌面备份）、备份恢复和订阅更新
 * 最终都只是改写了这些入口读到的字符串，所以「旧 → 正常 → 旧」在这里按构建序列复现；
 * 提醒次数与内容从生产代码的唯一告警出口（[LegacyDnsFallbackNotice] 的 show 回调）读取。
 * 全部地址均为合成数据（文档/私有网段与合成凭据）。
 */
class LegacyDnsWarningLifecycleTest {
    private val shown = Collections.synchronizedList(mutableListOf<String>())
    private val notice = LegacyDnsFallbackNotice { shown += it }

    private data class Built(val direct: String, val remote: String, val subscriptions: List<String>)

    private fun build(
        direct: String = "https://223.5.5.5/dns-query",
        remote: String = "https://dns.google/dns-query",
        subscriptions: List<String>? = emptyList(),
    ): Built = Built(
        prepareDirectDnsAddress(direct, notice),
        prepareRemoteDnsAddress(remote, notice) { shown += it },
        // null = 测试构建（forTest）：buildConfig 在 forTest 下不处理订阅 resolver。
        subscriptions?.let { prepareSubscriptionResolverAddresses(it, notice) } ?: emptyList(),
    )

    private val oldDirect = "http://127.0.0.1:8053/dns-query"
    private val oldRemote = "http://[::1]:8053/dns-query"
    private fun oldSub(i: Int) = "http://10.9.${i / 200}.${i % 200 + 1}:8053/dns-query"

    // ---- 问题一：旧 → 正常 → 旧 ----

    @Test
    fun directOldThenNormalThenOldAgainWarnsAgain() {
        repeat(3) { assertEquals("https://223.5.5.5/dns-query", build(direct = oldDirect).direct) }
        assertEquals(1, shown.size)
        repeat(3) { assertEquals("https://1.1.1.1/dns-query", build(direct = "https://1.1.1.1/dns-query").direct) }
        assertEquals(1, shown.size)
        repeat(3) { assertEquals("https://223.5.5.5/dns-query", build(direct = oldDirect).direct) }
        assertEquals(shown.toString(), 2, shown.size)
        assertTrue(shown[1], shown[1].contains("direct DNS") && shown[1].contains("http://127.0.0.1:8053/…"))
    }

    @Test
    fun remoteOldThenNormalThenOldAgainWarnsAgain() {
        repeat(3) { assertEquals("https://8.8.8.8/dns-query", build(remote = oldRemote).remote) }
        repeat(3) { build(remote = "tls://1.1.1.1") }
        repeat(3) { assertEquals("https://8.8.8.8/dns-query", build(remote = oldRemote).remote) }
        assertEquals(shown.toString(), 2, shown.size)
        assertTrue(shown.all { it.contains("remote DNS") })
    }

    @Test
    fun subscriptionResolverOldThenNormalThenOldAgainWarnsAgain() {
        val old = oldSub(0)
        repeat(3) { assertEquals(listOf("https://223.5.5.5/dns-query"), build(subscriptions = listOf(old)).subscriptions) }
        // 订阅更新/恢复把 resolver 改成正常地址
        repeat(3) { build(subscriptions = listOf("https://dns.example/dns-query")) }
        repeat(3) { build(subscriptions = listOf(old)) }
        // 或者该订阅暂时不再参与构建（空集合），再回来
        repeat(3) { build(subscriptions = emptyList()) }
        repeat(3) { build(subscriptions = listOf(old)) }
        assertEquals(shown.toString(), 3, shown.size)
        assertTrue(shown.all { it.contains("subscription DNS resolver") })
    }

    @Test
    fun testBuildsDoNotEndTheSubscriptionWarningLifecycle() {
        // forTest 构建（URL 测试、拓扑弹窗）不处理订阅 resolver，不能被当成「已恢复正常」。
        build(subscriptions = listOf(oldSub(0)))
        repeat(5) { build(subscriptions = null) }
        build(subscriptions = listOf(oldSub(0)))
        assertEquals(shown.toString(), 1, shown.size)
    }

    @Test
    fun slotsDoNotSuppressEachOther() {
        // 同一个旧地址同时出现在 direct / remote / 订阅 resolver：各提醒一次。
        build(direct = oldDirect, remote = oldDirect, subscriptions = listOf(oldDirect))
        assertEquals(shown.toString(), 3, shown.size)
        // 只有 direct 经历「旧 → 正常 → 旧」：只有 direct 再提醒，remote / 订阅不受影响。
        build(direct = "https://1.1.1.1/dns-query", remote = oldDirect, subscriptions = listOf(oldDirect))
        build(direct = oldDirect, remote = oldDirect, subscriptions = listOf(oldDirect))
        assertEquals(shown.toString(), 4, shown.size)
        assertTrue(shown[3], shown[3].contains("direct DNS"))
    }

    @Test
    fun aDifferentLegacyAddressInTheSameSlotWarns() {
        build(direct = oldDirect)
        build(direct = "http://127.0.0.1:9053/dns-query")
        build(direct = oldDirect)
        assertEquals(3, shown.size)
    }

    // ---- 问题二：大量旧订阅 resolver ----

    private fun assertOneSummaryOverRepeatedBuilds(count: Int) {
        val subs = (0 until count).map(::oldSub)
        repeat(6) {
            val built = build(subscriptions = subs)
            assertEquals(List(count) { "https://223.5.5.5/dns-query" }, built.subscriptions)
        }
        assertEquals("count=$count: $shown", 1, shown.size)
        val message = shown.single()
        assertTrue(message, message.contains("$count subscription DNS resolvers"))
        assertTrue(message, message.contains("https://223.5.5.5/dns-query"))
        assertTrue(message, message.contains("and ${count - 3} more"))
    }

    @Test fun nineLegacySubscriptionResolversWarnOnceAcrossBuilds() = assertOneSummaryOverRepeatedBuilds(9)

    @Test fun tenLegacySubscriptionResolversWarnOnceAcrossBuilds() = assertOneSummaryOverRepeatedBuilds(10)

    @Test fun farMoreLegacySubscriptionResolversWarnOnceAcrossBuilds() = assertOneSummaryOverRepeatedBuilds(500)

    @Test
    fun duplicatesAndReorderingAreTheSameConfiguration() {
        val subs = (0 until 12).map(::oldSub)
        build(subscriptions = subs)
        build(subscriptions = subs.reversed())
        build(subscriptions = subs + subs.take(4))
        build(subscriptions = (subs + subs).shuffled(java.util.Random(7)))
        assertEquals(shown.toString(), 1, shown.size)
        assertTrue(shown.single(), shown.single().contains("12 subscription DNS resolvers"))
    }

    @Test
    fun addingRemovingOrChangingAnEntryWarnsOncePerChange() {
        val subs = (0 until 9).map(::oldSub)
        build(subscriptions = subs)
        repeat(3) { build(subscriptions = subs + oldSub(9)) }      // 新增
        repeat(3) { build(subscriptions = subs.drop(1) + oldSub(9)) } // 删除一条
        val changed = subs.drop(1).toMutableList().also { it[0] = "http://10.8.0.1:8053/dns-query" }
        repeat(3) { build(subscriptions = changed + oldSub(9)) }   // 改一条
        assertEquals(shown.toString(), 4, shown.size)
        assertTrue(shown[1], shown[1].contains("10 subscription DNS resolvers"))
        assertTrue(shown[2], shown[2].contains("9 subscription DNS resolvers"))
        // 恢复到最初的集合：属于再次变化，必须重新提示（不会因历史而永久静默）。
        build(subscriptions = subs)
        assertEquals(5, shown.size)
    }

    @Test
    fun legacyEntriesMixedWithNormalOnesOnlyCountTheLegacyOnes() {
        val subs = (0 until 9).map(::oldSub) + List(20) { "https://dns$it.example/dns-query" }
        repeat(3) { build(subscriptions = subs) }
        assertEquals(1, shown.size)
        assertTrue(shown.single(), shown.single().contains("9 subscription DNS resolvers"))
        // 只改动正常条目，不影响旧地址集合：不再提醒。
        build(subscriptions = subs.take(9) + "tls://1.1.1.1")
        assertEquals(1, shown.size)
    }

    @Test
    fun dedupStateStaysBoundedAndHoldsNoRawAddress() {
        repeat(300) { round ->
            build(
                direct = "http://10.0.${round / 200}.${round % 200 + 1}:8053/dns-query?key=synthQueryTok",
                remote = "http://10.1.${round / 200}.${round % 200 + 1}:8053/x?t=synthQueryTok",
                subscriptions = (0 until 50).map { "http://10.2.$round.$it:8053/q?token=synthQueryTok$it" },
            )
            val keys = notice.retainedKeysSnapshot()
            assertTrue("retained ${keys.size}", keys.size <= LegacyDnsFallbackNotice.MAX_RETAINED)
            // 状态只有「槽位名:24 位十六进制 HMAC 截断」，没有任何地址片段可言。
            keys.forEach { key ->
                assertTrue("dedup key '$key'", Regex("^(DIRECT|REMOTE|SUBSCRIPTION_RESOLVER):[0-9a-f]{24}$").matches(key))
            }
        }
        assertEquals(3, LegacyDnsFallbackNotice.MAX_RETAINED)
        assertEquals(900, shown.size)
        shown.forEach { assertFalse(it, it.contains("synthQueryTok") || it.contains("token=")) }
    }

    @Test
    fun summaryNeverShowsUserinfoPathOrQuery() {
        // 入口层对带凭据地址失败关闭；这里只放敏感查询值与路径。
        build(subscriptions = (0 until 9).map { "http://10.3.0.$it:8053/secret-path?token=synthQueryTok$it" })
        val message = shown.single()
        listOf("synthQueryTok", "secret-path", "token=", "?").forEach { assertFalse("'$it' leaked: $message", message.contains(it)) }
        assertTrue(message, message.contains("http://10.3.0.0:8053/…"))
    }

    @Test
    fun credentialedSubscriptionResolverFailsClosedBeforeAnyWarning() {
        val subs = (0 until 9).map(::oldSub) + "http://synthUser:synthPass7Q@10.4.0.1:8053/dns-query"
        try {
            build(subscriptions = subs)
            fail("credentialed subscription resolver must fail closed")
        } catch (e: UnsupportedDnsCredentialsException) {
            assertFalse(e.message!!, e.message!!.contains("synthUser") || e.message!!.contains("synthPass7Q"))
            assertTrue(e.message!!, e.message!!.contains("subscription DNS resolver"))
        }
        assertEquals(shown.toString(), 0, shown.size)
        // 失败的构建不留下「已提醒」状态：去掉凭据条目后的下一次构建照常提醒。
        build(subscriptions = subs.dropLast(1))
        assertEquals(1, shown.size)
    }

    // ---- 线程模型：buildConfig 在 IO 协程上运行，批量 URL 测试会并发进行 forTest 构建 ----

    @Test
    fun concurrentBuildsWithTheSameSettingsWarnOncePerSlot() {
        val subs = (0 until 12).map(::oldSub)
        val pool = Executors.newFixedThreadPool(8)
        val start = CountDownLatch(1)
        try {
            repeat(64) { i ->
                pool.execute {
                    start.await()
                    // 混合：多数为 forTest 构建（无订阅 resolver），少数为正式构建。
                    build(direct = oldDirect, remote = oldRemote, subscriptions = if (i % 8 == 0) subs.shuffled() else null)
                }
            }
            start.countDown()
        } finally {
            pool.shutdown()
            assertTrue(pool.awaitTermination(10, TimeUnit.SECONDS))
        }
        assertEquals(shown.toString(), 3, shown.size)
        assertEquals(1, shown.count { it.contains("direct DNS") })
        assertEquals(1, shown.count { it.contains("remote DNS") })
        assertEquals(1, shown.count { it.contains("12 subscription DNS resolvers") })
    }
}
