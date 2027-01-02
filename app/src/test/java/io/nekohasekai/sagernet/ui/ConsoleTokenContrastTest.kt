// @author 雾晚
package io.nekohasekai.sagernet.ui

import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * UI 全面重设计（批次 1）：控制台语义色令牌的 WCAG 对比度。
 * 状态文字对页面底色与自身状态底色 ≥ 4.5:1；按钮文字对按钮底 ≥ 4.5:1。
 * 底色取各主题的实际背景（浅：白 / 奶茶底；深：纯黑 / 奶茶深底 / 深卡片）。
 */
class ConsoleTokenContrastTest {
    private val statuses = listOf("running", "busy", "stopped", "error")
    private val actions = listOf("primary", "neutral", "error")

    @Test fun lightTokensMeetTextContrast() = check(
        "src/main/res/values/colors_console.xml", listOf("#FFFFFF", "#FFF8F5", "#FEF2EE"),
    )

    @Test fun darkTokensMeetTextContrast() = check(
        "src/main/res/values-night/colors_console.xml", listOf("#000000", "#1B1514", "#231C1B", "#271F1E"),
    )

    private fun check(path: String, surfaces: List<String>) {
        val colors = parse(path)
        val failures = mutableListOf<String>()
        fun need(fg: String, bg: String, label: String) {
            val ratio = contrast(colors[fg] ?: error("missing $fg in $path"), bg.let { colors[it] ?: it })
            if (ratio < 4.5) failures += "$label: $fg on $bg = ${"%.2f".format(ratio)}"
        }
        statuses.forEach { s ->
            surfaces.forEach { need("wb_status_$s", it, "status on page") }
            need("wb_status_$s", "wb_status_${s}_container", "status on its container")
            need("wb_on_status_container", "wb_status_${s}_container", "title on container")
        }
        actions.forEach { a -> need("wb_action_${a}_on", "wb_action_$a", "action label") }
        // 批 C-1：日志关键字命中文字对命中底色 ≥ 4.5:1（配对令牌，仅作高亮底上的文字色）。
        need("wb_logcat_hit_text", "wb_logcat_hit_bg", "logcat hit")
        // 批 C-2：设置搜索命中词着色对页面/卡片底 ≥ 4.5:1。
        surfaces.forEach { need("wb_search_hit", it, "search hit on page") }
        // 非文字：中性按钮底与页面几乎同色，靠 1dp 轮廓区分，轮廓对页面 ≥ 3:1（WCAG 1.4.11）。
        surfaces.forEach { bg ->
            val ratio = contrast(colors.getValue("wb_action_outline"), bg)
            if (ratio < 3.0) failures += "outline on $bg = ${"%.2f".format(ratio)}"
        }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    private fun parse(path: String): Map<String, String> {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File(path))
        val nodes = doc.getElementsByTagName("color")
        val raw = (0 until nodes.length).associate { i ->
            val e = nodes.item(i) as Element
            e.getAttribute("name") to e.textContent.trim()
        }
        return raw.mapValues { (_, v) -> resolve(v, raw) }
    }

    private fun resolve(value: String, raw: Map<String, String>): String =
        if (value.startsWith("@color/")) resolve(raw.getValue(value.removePrefix("@color/")), raw) else value

    private fun luminance(hex: String): Double {
        val h = hex.removePrefix("#").let { if (it.length == 8) it.substring(2) else it }
        fun channel(i: Int): Double {
            val c = h.substring(i, i + 2).toInt(16) / 255.0
            return if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * channel(0) + 0.7152 * channel(2) + 0.0722 * channel(4)
    }

    private fun contrast(a: String, b: String): Double {
        val la = luminance(a); val lb = luminance(b)
        return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
    }
}
