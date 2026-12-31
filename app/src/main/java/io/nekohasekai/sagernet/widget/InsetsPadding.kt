package io.nekohasekai.sagernet.widget

/** Pixel padding on each edge, independent of Android View APIs. */
data class InsetsPadding(
    val left: Int = 0,
    val top: Int = 0,
    val right: Int = 0,
    val bottom: Int = 0,
)

/**
 * Resolves safe-area padding from the view's original layout padding and the latest system insets.
 * Callers must always pass the original padding so repeated inset dispatch is idempotent.
 */
fun calculateSafeAreaPadding(
    originalPadding: InsetsPadding,
    safeInsets: InsetsPadding,
): InsetsPadding = InsetsPadding(
    left = originalPadding.left + safeInsets.left,
    top = originalPadding.top + safeInsets.top,
    right = originalPadding.right + safeInsets.right,
    bottom = originalPadding.bottom + safeInsets.bottom,
)

/** 底边避让结果：[padding] 叠加到原始底边距上，[margin] 作为内容根的底外边距。 */
data class BottomAvoidance(val padding: Int, val margin: Int)

/**
 * UI 重设计（批次 7）：边到边窗口里 adjustResize 不再自动生效，表单页需要自己避让输入法。
 * 输入法可见时用底外边距把内容根整体抬到键盘之上（内容根高度变小，ScrollView 会把焦点输入框滚回可见区），
 * 此时不再叠加导航栏内边距（键盘已覆盖导航栏）；不可见时退回原来的导航栏内边距。
 * [avoidIme] 为 false 时行为与旧版完全一致。
 */
fun resolveBottomAvoidance(
    navigationBottom: Int,
    imeBottom: Int,
    includeBottom: Boolean,
    avoidIme: Boolean,
): BottomAvoidance = when {
    avoidIme && imeBottom > 0 -> BottomAvoidance(padding = 0, margin = imeBottom)
    includeBottom -> BottomAvoidance(padding = navigationBottom, margin = 0)
    else -> BottomAvoidance(padding = 0, margin = 0)
}
