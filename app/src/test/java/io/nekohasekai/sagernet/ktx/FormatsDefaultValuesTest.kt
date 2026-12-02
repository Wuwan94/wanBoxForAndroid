// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet.ktx

import io.nekohasekai.sagernet.fmt.trojan.TrojanBean
import io.nekohasekai.sagernet.group.RawUpdater
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * L4: Formats.kt 的坏链接空壳比较已删除，但空壳条件里的
 * initializeDefaultValues() 副作用必须保留：两个候选列表在选择前被显式
 * 初始化。本测试锁定解析结果的默认值与批次快照，防止清理时把初始化一起删掉。
 * 测试使用 trojan 链接，因为 ss 解析依赖 JVM 单元测试无法提供的原生 base64 工具。
 */
class FormatsDefaultValuesTest {

    private val goodTrojan = "trojan://secret@example.org:443?security=tls#good-trojan"
    private val brokenVless =
        "vless://00000000-0000-0000-0000-000000000002@example.net:notaport#broken-vless"

    @Test
    fun trojanLinkWithoutPortOrNameGetsDefaultsApplied() = runBlocking {
        val report = RawUpdater.parseRawReport("trojan://secret@example.com")

        assertTrue(report.failures.isEmpty())
        assertEquals(1, report.proxies.size)
        val bean = report.proxies.single() as TrojanBean
        assertEquals("example.com", bean.serverAddress)
        assertEquals(443, bean.serverPort)
        assertEquals("", bean.name)
        assertEquals("example.com", bean.finalAddress)
        assertEquals(443, bean.finalPort)
        assertEquals("secret", bean.password)
        assertEquals("tls", bean.security)
    }

    @Test
    fun mixedBatchSnapshotKeepsCountsSelectionAndDefaults() = runBlocking {
        val report = RawUpdater.parseRawReport(
            listOf("trojan://secret@example.com:8443#tj-one", brokenVless, goodTrojan).joinToString("\n")
        )

        // 成功项的选择与顺序不变，字段是初始化后的快照
        assertEquals(
            listOf(
                Triple("tj-one", "example.com", 8443),
                Triple("good-trojan", "example.org", 443),
            ),
            report.proxies.map { Triple(it.displayName(), it.finalAddress, it.finalPort) },
        )
        // 失败项计数与位置不变
        assertEquals(1, report.failures.size)
        assertEquals(2, report.failures.single().position)
        assertEquals("vless", report.failures.single().kind)
    }

    @Test
    fun emptyInputParsesToEmptyReport() = runBlocking {
        val report = RawUpdater.parseRawReport("")
        assertTrue(report.proxies.isEmpty())
        assertTrue(report.failures.isEmpty())
    }

    @Test
    fun formatsSourceHasNoDeadBadLinkShell() {
        val source = File("src/main/java/io/nekohasekai/sagernet/ktx/Formats.kt")
            .readText().replace("\r\n", "\n")
        assertFalse(source.contains("isBadLink"))
        assertFalse(source.contains("run test@"))
        assertFalse(source.contains("return@test"))
        // 两个候选列表必须在选择前被显式初始化（保留原 onEach 的副作用）
        assertTrue(source.contains("entities.forEach { it.initializeDefaultValues() }"))
        assertTrue(source.contains("entitiesByLine.forEach { it.initializeDefaultValues() }"))
    }
}
