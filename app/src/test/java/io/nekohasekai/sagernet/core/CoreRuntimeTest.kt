package io.nekohasekai.sagernet.core

import org.junit.Test

class CoreRuntimeTest {

    @Test
    fun loggingDoesNotLetPlatformLoggerFailureEscape() {
        CoreRuntime.log("test log message")
    }
}
