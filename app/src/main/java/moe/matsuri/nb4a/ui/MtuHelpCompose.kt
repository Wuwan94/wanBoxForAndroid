package moe.matsuri.nb4a.ui

import android.content.Context
import android.util.AttributeSet
import android.widget.FrameLayout
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import io.nekohasekai.sagernet.R

/**
 * MTU 帮助对话框正文。Compose 试点：仅由 layout_mtu_help.xml 的 ComposeView 承载，
 * 其余设置页仍保持 View/AppCompat 实现。
 */
@Composable
internal fun MtuHelpContent(modifier: Modifier = Modifier) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()
    ) {
        Text(
            text = stringResource(R.string.mtu_help),
            textAlign = TextAlign.Center,
            modifier = modifier.fillMaxWidth()
        )
    }
}

/**
 * AndroidX Preference 的 dialogLayoutResource 只会 inflate XML 并回调
 * PreferenceDialogFragmentCompat.onBindDialogView；MTUPreference 继承的
 * ListPreference 对话框由库内 fragment 托管，没有可覆写的绑定入口。
 * 因此用这个最小 XML 宿主在挂载时找到子 ComposeView 并绑定内容，
 * 保持 MTUPreference 与其余设置页不变。
 */
class MtuHelpHost @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    private var contentBound = false

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (contentBound) return
        val composeView = findViewById<ComposeView>(R.id.mtu_help_compose) ?: return
        contentBound = true
        composeView.setContent {
            MtuHelpContent()
        }
    }
}

@Preview(showBackground = true, widthDp = 360)
@Composable
private fun MtuHelpPreview() {
    MtuHelpContent()
}
