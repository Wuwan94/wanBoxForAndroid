// @author 雾晚
package io.nekohasekai.sagernet.bg

import org.junit.Assert.assertEquals
import org.junit.Test

/** 复审 #8：moduleVersionFlow 反映当前连接模块，而不是历史最大值。 */
class ModuleVersionReadingTest {
    @Test fun reportedCodeFollowsModuleDowngrade() {
        assertEquals(2053, ModuleVersionReading.next(previous = 2074, reported = 2053))
    }

    @Test fun reportedCodeWinsWhenReportedIsPresent() {
        assertEquals(2074, ModuleVersionReading.next(previous = 2053, reported = 2074))
    }

    @Test fun missingReportedCodeKeepsCurrentValue() {
        // 不带 moduleVersionCode 的旧模块响应：保持上一值，不从历史热更新事件回退旧码。
        assertEquals(2053, ModuleVersionReading.next(previous = 2053, reported = 0))
        assertEquals(2074, ModuleVersionReading.next(previous = 2074, reported = 0))
    }

    @Test fun responseWithoutVersionFieldsKeepsCurrentValue() {
        assertEquals(2053, ModuleVersionReading.next(previous = 2053, reported = 0))
    }
}
