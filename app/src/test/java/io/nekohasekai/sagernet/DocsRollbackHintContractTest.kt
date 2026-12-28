// @author 雾晚
package io.nekohasekai.sagernet

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Properties

/**
 * 复审 #7 / preview23-1 复审 P3-1：TUN 回退提示的契约只断言不变量，不写死任何具体版本号。
 *
 * - 回退目标必须是 `docs/current-version.zh-CN.md`「上一正式版（回退目标）」行里仍保留的正式版，
 *   提示中写的目标 APK 版本码必须与该行登记的一致（发布事实只有一处来源）。
 * - 回退目标必须严格低于当前正式线 APK 版本码（`VERSION_CODE × 5`），且不是当前正式版本身，
 *   否则「降级需卸载」的说明就是错的或已过时。
 * - 当前版本只能经 `BuildConfig` 动态注入，提示里不得写死当前正式 / 预览版本名或版本码。
 * - 必须说明 Android 降级限制：先卸载（清数据）、`adb install -d` 仅可调试系统有效。
 */
class DocsRollbackHintContractTest {
    private val docs = File("src/main/java/io/nekohasekai/sagernet/ui/DocsFragment.kt").readText()
    private val props = Properties().apply { File("../nb4a.properties").reader().use { load(it) } }
    private val hint = docs.lines().single { it.contains("回退请成套安装") }

    private data class Formal(val version: String, val apkCode: Int)

    private fun rollbackTarget(): Formal {
        val version = Regex("""回退请成套安装[^v]*正式版 v(\d+\.\d+\.\d+)(?![-.\w])""").find(hint)
            ?.groupValues?.get(1) ?: error("提示未写明回退目标正式版: $hint")
        val code = Regex("""v${Regex.escape(version)} APK 版本码 (\d+)""").find(hint)
            ?.groupValues?.get(1)?.toInt() ?: error("提示未写明回退目标 APK 版本码: $hint")
        return Formal(version, code)
    }

    private fun retainedFormals(): List<Formal> {
        val row = File("../docs/current-version.zh-CN.md").readLines()
            .single { it.startsWith("| 上一正式版（回退目标）") }
        val cells = row.split("|").map { it.trim() }
        val versions = Regex("""\[v(\d+\.\d+\.\d+)]""").findAll(cells[2]).map { it.groupValues[1] }.toList()
        val codes = Regex("""`(\d+) / \d+`""").findAll(cells[3]).map { it.groupValues[1].toInt() }.toList()
        assertEquals(row, versions.size, codes.size)
        assertTrue(row, versions.isNotEmpty())
        return versions.zip(codes) { v, c -> Formal(v, c) }
    }

    @Test fun rollbackTargetIsARetainedFormalWithMatchingCode() {
        val target = rollbackTarget()
        val retained = retainedFormals()
        assertTrue("回退目标 v${target.version} 不在当前文档保留的正式版列表 $retained 中",
            retained.any { it.version == target.version })
        assertEquals("回退目标 APK 版本码与 current-version 文档登记不一致",
            retained.first { it.version == target.version }.apkCode, target.apkCode)
    }

    @Test fun rollbackTargetIsADowngradeFromCurrentFormal() {
        val target = rollbackTarget()
        val currentFormalApk = props.getProperty("VERSION_CODE").trim().toInt() * 5
        assertTrue("回退目标 ${target.apkCode} 必须低于当前正式线 APK $currentFormalApk",
            target.apkCode < currentFormalApk)
        assertFalse("回退目标不能是当前正式版本身",
            target.version == props.getProperty("VERSION_NAME").trim())
    }

    @Test fun currentVersionIsInjectedNotHardCoded() {
        assertTrue(hint, hint.contains("\${BuildConfig.VERSION_NAME}"))
        assertTrue(hint, hint.contains("\${BuildConfig.VERSION_CODE}"))
        val formalCode = props.getProperty("VERSION_CODE").trim().toInt()
        val preCode = props.getProperty("PRE_VERSION_CODE").trim().toInt()
        val forbidden = listOf(
            props.getProperty("VERSION_NAME").trim(),
            props.getProperty("PRE_VERSION_NAME").trim(),
            (formalCode * 5).toString(),
        ) + (preCode * 5 + 1..preCode * 5 + 4).map { it.toString() }
        forbidden.forEach { assertFalse("提示写死了当前版本 $it: $hint", Regex("""(?<![\d.])${Regex.escape(it)}(?![\d])""").containsMatchIn(hint)) }
    }

    @Test fun rollbackHintExplainsAndroidDowngradeRestriction() {
        assertTrue(hint, hint.contains("卸载"))
        assertTrue(hint, hint.contains("adb install -d"))
        assertTrue(hint, hint.contains("APK 与 Root 模块同一 Release"))
    }
}
