// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * R4: ConfigBuilder must not launch Toasts through the deprecated GlobalScope
 * wrapper. Config building runs on IO coroutines, so the three warnings are
 * posted on the application-lifetime scope with Dispatchers.Main.immediate.
 */
class ConfigBuilderToastScopeContractTest {

    private fun source(path: String) =
        File("src/main/java/io/nekohasekai/sagernet/$path").readText().replace("\r\n", "\n")

    @Test
    fun configBuilderNoLongerUsesTheGlobalToastWrapper() {
        val builder = source("fmt/ConfigBuilder.kt")
        assertFalse(builder.contains("runOnMainDispatcher"))
        assertFalse(builder.contains("GlobalScope"))
    }

    @Test
    fun configBuilderPostsAllWarningsOnTheApplicationScope() {
        val builder = source("fmt/ConfigBuilder.kt")
        assertTrue(builder.contains("applicationScope.launch(Dispatchers.Main.immediate)"))
        // Count call sites only; the `private fun showToastOnMain(` declaration
        // line does not start with the call.
        val calls = builder.lines().count { it.trimStart().startsWith("showToastOnMain(") }
        assertEquals(6, calls) // P2-3 新增规则集条目跳过提示一处；v3.0.22 复审 P2-1 新增 direct/remote 明文 HTTP DNS 回退提示两处
    }

    @Test
    fun globalScopeBaselineIsEmpty() {
        val baseline = File("../tools/global_scope_baseline.json").readText().trim()
        assertEquals("{}", baseline)
    }
}
