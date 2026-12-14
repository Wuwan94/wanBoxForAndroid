package io.nekohasekai.sagernet.core

import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows

class CoreRuntimeTest {

    @Test
    fun thinManagerRejectsAmneziaWGBeforeLoadingJni() {
        assertFalse(CoreRuntime.available)
        // No native library exists on the JVM: reaching Libcore would throw a
        // LinkageError instead of this actionable, user-facing exception.
        for (prepare in listOf(false, true)) {
            val error = assertThrows(UnsupportedOperationException::class.java) {
                CoreRuntime.startAmneziaWG("{}", 1080, "test-password", prepare)
            }
            assertEquals("AmneziaWG 本地桥 需要完整版 APK（含内嵌核心）", error.message)
        }
    }

    @Test
    fun loggingDoesNotLetPlatformLoggerFailureEscape() {
        CoreRuntime.log("test log message")
    }
}
