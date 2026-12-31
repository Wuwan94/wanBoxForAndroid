package io.nekohasekai.sagernet.widget

import android.graphics.Color
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.view.Window
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import java.util.WeakHashMap

/** Shared edge-to-edge window setup and safe-area padding for app-owned content roots. */
object WindowInsetsPolicy {
    private val originalPaddingByView = WeakHashMap<View, InsetsPadding>()

    fun configureWindow(window: Window, lightSystemBars: Boolean? = null) {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isStatusBarContrastEnforced = false
            window.isNavigationBarContrastEnforced = false
        }
        lightSystemBars?.let { light ->
            WindowCompat.getInsetsController(window, window.decorView).apply {
                isAppearanceLightStatusBars = light
                isAppearanceLightNavigationBars = light
            }
        }
    }

    /**
     * Applies system-bar and display-cutout insets to a view's padding while preserving its XML or
     * programmatic baseline. Insets are not consumed, so deliberate child consumers (such as the
     * config editor's IME container) can still combine keyboard and navigation-bar geometry.
     */
    fun applySafeAreaPadding(
        view: View,
        includeTop: Boolean = true,
        includeHorizontal: Boolean = true,
        includeBottom: Boolean = true,
        avoidIme: Boolean = false,
    ) {
        val originalPadding = synchronized(originalPaddingByView) {
            originalPaddingByView.getOrPut(view) {
                InsetsPadding(
                    left = view.paddingLeft,
                    top = view.paddingTop,
                    right = view.paddingRight,
                    bottom = view.paddingBottom,
                )
            }
        }

        val originalBottomMargin = (view.layoutParams as? ViewGroup.MarginLayoutParams)?.bottomMargin ?: 0
        ViewCompat.setOnApplyWindowInsetsListener(view) { target, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            val bottom = resolveBottomAvoidance(
                navigationBottom = bars.bottom,
                imeBottom = if (avoidIme) insets.getInsets(WindowInsetsCompat.Type.ime()).bottom else 0,
                includeBottom = includeBottom,
                avoidIme = avoidIme,
            )
            val safeInsets = InsetsPadding(
                left = if (includeHorizontal) bars.left else 0,
                top = if (includeTop) bars.top else 0,
                right = if (includeHorizontal) bars.right else 0,
                bottom = bottom.padding,
            )
            val padding = calculateSafeAreaPadding(originalPadding, safeInsets)
            target.setPadding(padding.left, padding.top, padding.right, padding.bottom)
            if (avoidIme) {
                (target.layoutParams as? ViewGroup.MarginLayoutParams)?.let { params ->
                    val margin = originalBottomMargin + bottom.margin
                    if (params.bottomMargin != margin) {
                        params.bottomMargin = margin
                        target.layoutParams = params
                    }
                }
            }
            insets
        }
        ViewCompat.requestApplyInsets(view)
    }
}
