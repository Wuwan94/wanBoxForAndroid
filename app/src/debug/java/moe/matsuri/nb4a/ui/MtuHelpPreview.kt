package moe.matsuri.nb4a.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview

/**
 * Android Studio 预览，仅在 debug 源集编译；ui-tooling-preview 为 debugImplementation，
 * 不进入 release/benchmark（见 tools/test_compose_tooling_release_contract.py）。
 */
@Preview(showBackground = true, widthDp = 360)
@Composable
private fun MtuHelpPreview() {
    MtuHelpContent()
}
