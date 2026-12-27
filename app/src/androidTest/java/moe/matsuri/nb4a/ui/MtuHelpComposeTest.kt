package moe.matsuri.nb4a.ui

import android.view.LayoutInflater
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import io.nekohasekai.sagernet.R
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test

/** Compose 试点：XML 宿主中的 ComposeView 能绑定并显示 MTU 帮助文案。 */
class MtuHelpComposeTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun xmlHostRendersMtuHelpThroughComposeView() {
        lateinit var host: View
        composeRule.runOnUiThread {
            host = LayoutInflater.from(composeRule.activity)
                .inflate(R.layout.layout_mtu_help, null)
            assertNotNull(host.findViewById<ComposeView>(R.id.mtu_help_compose))
            composeRule.activity.setContentView(host)
        }
        composeRule.onNodeWithText(composeRule.activity.getString(R.string.mtu_help))
            .assertIsDisplayed()
    }
}
