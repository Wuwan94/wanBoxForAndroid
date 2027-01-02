// @author 雾晚
package io.nekohasekai.sagernet

import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Build
import android.view.LayoutInflater
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.view.ContextThemeWrapper
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.material.card.MaterialCardView
import io.nekohasekai.sagernet.bg.BaseService
import io.nekohasekai.sagernet.ui.OverviewStatus
import io.nekohasekai.sagernet.ui.OverviewStatusBinder
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * UI 全面重设计（批次 2）：概览真实 XML 在浅/深/纯黑主题 × 字号 1.0/1.3/2.0 × 宽度 320/412/600dp 下的渲染。
 * 断言读得到、点得到（≥48dp）、不截断、对比度 ≥4.5:1、忙碌时不可点；PNG 存入 additional_test_output/overview-console
 * 作为「可运行的预览」（离屏渲染，非真机实屏，也不代表模块真实运行）。合成数据，不含用户配置。
 */
class OverviewRenderTest {
    private fun status(state: BaseService.State, phase: String = "", health: String = "", error: String = "", comm: Int = 0) =
        OverviewStatus.resolve(OverviewStatus.Input(state, phase, health, error, "", comm))

    // 发布通道（R8 压缩、跨 APK 调用）不跑渲染预览：OverviewStatus 的 Companion 会被 R8 内联移除（run 52948693861
    // NoSuchFieldError），且发布通道断言恰好 72 张玻璃 PNG。预览证据由调试通道产出；lazy 保证 assume 先于取值。
    private val samples by lazy { linkedMapOf(
        "stopped" to status(BaseService.State.Stopped),
        "connecting" to status(BaseService.State.Connecting),
        "connected" to status(BaseService.State.Connected, phase = "running", health = "ok"),
        "stopping" to status(BaseService.State.Stopping),
        "suspended" to status(BaseService.State.Suspended),
        "root-denied" to status(BaseService.State.Stopped, phase = "failed", error = "root_required"),
        "module-missing" to status(BaseService.State.Stopped, phase = "failed", error = "module_disabled_or_missing"),
        "bundle-mismatch" to status(BaseService.State.Stopped, error = "module_bundle_mismatch"),
        "module-failed" to status(BaseService.State.Stopped, phase = "failed", error = "startup_timeout"),
        "unreachable" to status(BaseService.State.Connected, phase = "running", comm = 3),
        "degraded" to status(BaseService.State.Connected, phase = "running", health = "degraded"),
    ) }

    @Test fun overviewRendersEveryStatusReadablyAcrossThemesScalesAndWidths() {
        org.junit.Assume.assumeTrue("overview render previews run in the debug lane only", BuildConfig.DEBUG)
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            val base = instrumentation.targetContext
            val collected = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")
            val outputRoot = collected?.let { File(it) } ?: if (Build.VERSION.SDK_INT >= 29)
                base.externalMediaDirs.firstOrNull()?.resolve("additional_test_output") else base.getExternalFilesDir(null)
            val output = File(checkNotNull(outputRoot), "overview-console").apply { check(mkdirs() || isDirectory) }
            val failures = mutableListOf<String>()
            for ((theme, style) in listOf("light" to R.style.Theme_SagerNet, "night" to R.style.Theme_SagerNet,
                "black" to R.style.Theme_SagerNet_Black)) {
                for (scale in listOf(1f, 1.3f, 2f)) for (widthDp in listOf(320, 412, 600)) {
                    val full = scale == 1f && widthDp == 412
                    val names = if (full) samples.keys.toList() else listOf("stopped", "connected", "bundle-mismatch")
                    val config = Configuration(base.resources.configuration).apply {
                        fontScale = scale; densityDpi = 320; screenWidthDp = widthDp
                        uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
                            if (theme == "light") Configuration.UI_MODE_NIGHT_NO else Configuration.UI_MODE_NIGHT_YES
                    }
                    val context = ContextThemeWrapper(base.createConfigurationContext(config), style)
                    for (name in names) {
                        val sample = samples.getValue(name)
                        val tag = "${theme}_${scale}_${widthDp}_$name"
                        val root = LayoutInflater.from(context).inflate(R.layout.layout_dashboard, null, false)
                        root.findViewById<TextView>(R.id.nodeName).text = "日本 01 · Example long node name for wrapping"
                        root.findViewById<TextView>(R.id.nodeInfo).text = "订阅 A · Shadowsocks · " +
                            context.getString(R.string.overview_node_last_test, 28)
                        val detail = OverviewStatusBinder.detail(context, sample,
                            uptimeSeconds = 4329L, commFailures = if (name == "unreachable") 3 else 0)
                        OverviewStatusBinder.bind(root, sample, detail)
                        if (sample.reason == OverviewStatus.Reason.CONNECTED) {
                            // preview.6 复审 P2-2：live region 的朗读文案不含在线时长；时长每秒变化时不重写。
                            val header = root.findViewById<View>(R.id.statusHeader)
                            val spoken = header.contentDescription?.toString().orEmpty()
                            val expected = context.getString(R.string.overview_status_a11y,
                                context.getString(OverviewStatusBinder.titleRes(sample.reason)),
                                context.getString(R.string.home_hint_connected_plain))
                            if (Regex("""\d{2}:\d{2}:\d{2}""").containsMatchIn(spoken)) failures += "$tag: a11y speaks uptime: $spoken"
                            if (spoken != expected) failures += "$tag: a11y '$spoken' != '$expected'"
                            val before = header.contentDescription
                            OverviewStatusBinder.bind(root, sample, OverviewStatusBinder.detail(context, sample,
                                uptimeSeconds = 4330L, commFailures = 0))
                            if (header.contentDescription !== before) failures += "$tag: a11y rewritten on uptime tick"
                            OverviewStatusBinder.bind(root, sample, detail) // 恢复原截图文案，既有 PNG 内容不变
                            if (root.findViewById<TextView>(R.id.statusDetail).importantForAccessibility != View.IMPORTANT_FOR_ACCESSIBILITY_NO) {
                                failures += "$tag: statusDetail must not be read separately"
                            }
                        }
                        val density = context.resources.displayMetrics.density
                        val width = (widthDp * density).toInt()
                        root.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
                        root.layout(0, 0, root.measuredWidth, root.measuredHeight)

                        val button = root.findViewById<MaterialCardView>(R.id.connectButton)
                        val minTarget = (48 * density).toInt()
                        if (button.height < minTarget) failures += "$tag: primary action ${button.height}px < 48dp"
                        if (button.isEnabled != sample.actionEnabled) failures += "$tag: enabled=${button.isEnabled}"
                        listOf(R.id.modeRule, R.id.modeGlobal, R.id.modeDirect, R.id.btnTestConnection, R.id.btnUpdateSubscription)
                            .forEach { id -> if (root.findViewById<View>(id).height < minTarget) failures += "$tag: target $id < 48dp" }
                        val glyph = root.findViewById<ImageView>(R.id.statusGlyph)
                        if (glyph.tag != sample.tone.name) failures += "$tag: glyph tag ${glyph.tag}"

                        val band = root.findViewById<MaterialCardView>(R.id.statusBand).cardBackgroundColor.defaultColor
                        val fill = button.cardBackgroundColor.defaultColor
                        for ((id, surface) in listOf(R.id.statusText to band, R.id.statusDetail to band, R.id.connectLabel to fill)) {
                            val text = root.findViewById<TextView>(id)
                            val ratio = contrast(text.currentTextColor, surface)
                            if (ratio < 4.5) failures += "$tag: contrast $id ${"%.2f".format(ratio)}"
                            val layout = text.layout
                            if (layout == null || layout.getEllipsisCount(layout.lineCount - 1) > 0) failures += "$tag: text $id truncated"
                        }
                        val glyphColor = glyph.imageTintList!!.defaultColor
                        if (contrast(glyphColor, band) < 3.0) failures += "$tag: glyph contrast ${"%.2f".format(contrast(glyphColor, band))}"

                        val bitmap = Bitmap.createBitmap(width, root.measuredHeight, Bitmap.Config.ARGB_8888)
                        try {
                            root.draw(Canvas(bitmap))
                            File(output, "$tag.png").outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
                        } finally { bitmap.recycle() }
                    }
                }
            }
            assertEquals(failures.joinToString("\n"), 0, failures.size)
        }
    }

    private fun luminance(color: Int): Double {
        fun channel(v: Int): Double { val c = v / 255.0; return if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4) }
        return 0.2126 * channel((color shr 16) and 0xFF) + 0.7152 * channel((color shr 8) and 0xFF) + 0.0722 * channel(color and 0xFF)
    }

    private fun contrast(a: Int, b: Int): Double {
        val la = luminance(a); val lb = luminance(b)
        return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
    }
}
