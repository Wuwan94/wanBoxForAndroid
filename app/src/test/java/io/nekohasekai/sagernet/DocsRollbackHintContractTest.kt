// @author 雾晚
package io.nekohasekai.sagernet

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 复审 #7：回退到正式版 v3.0.19 的提示必须说明 Android 降级限制——v3.0.19 APK
 * 版本码 10220 低于当前版本，系统默认拒绝覆盖安装，需要先卸载或 `adb install -d`。
 * 当前版本号从 BuildConfig 动态读取，避免每次升版漂移。
 */
class DocsRollbackHintContractTest {
    @Test fun rollbackHintExplainsAndroidDowngradeRestriction() {
        val docs = File("src/main/java/io/nekohasekai/sagernet/ui/DocsFragment.kt").readText()
        val hint = docs.lines().first { it.contains("回退请成套安装正式版 v3.0.19") }
        assertTrue(hint, hint.contains("卸载"))
        assertTrue(hint, hint.contains("adb install -d"))
        assertTrue(hint, hint.contains("10220") && hint.contains("BuildConfig.VERSION_CODE"))
    }
}
