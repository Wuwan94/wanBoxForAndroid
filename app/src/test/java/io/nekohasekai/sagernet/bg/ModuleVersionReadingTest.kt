// @author 雾晚
package io.nekohasekai.sagernet.bg

import org.junit.Assert.assertEquals
import org.junit.Test

/** 复审 #8：moduleVersionFlow 反映当前连接模块，而不是历史最大值。 */
class ModuleVersionReadingTest {
    @Test fun reportedCodeFollowsModuleDowngrade() {
        assertEquals(2053, ModuleVersionReading.next(previous = 2074, reported = 2053, hotUpdateCodes = emptyList()))
    }

    @Test fun reportedCodeWinsOverStaleHotUpdateEventsInTheSameResponse() {
        // 事件环形缓冲里还留着降级前的热更新记录，但 module.prop 现读值才是当前模块。
        assertEquals(2053, ModuleVersionReading.next(previous = 2074, reported = 2053, hotUpdateCodes = listOf(2074)))
    }

    @Test fun upgradeAndHotUpdateStillAdvance() {
        assertEquals(2074, ModuleVersionReading.next(previous = 2053, reported = 2074, hotUpdateCodes = emptyList()))
        // 不带 moduleVersionCode 的响应（旧模块 / 非 Status() 响应）：以本次最新热更新事件为准。
        assertEquals(2080, ModuleVersionReading.next(previous = 2074, reported = 0, hotUpdateCodes = listOf(2075, 2080)))
    }

    @Test fun responseWithoutVersionFieldsKeepsCurrentValue() {
        assertEquals(2053, ModuleVersionReading.next(previous = 2053, reported = 0, hotUpdateCodes = emptyList()))
    }
}
