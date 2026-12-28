// @author 雾晚
package io.nekohasekai.sagernet.bg

import org.junit.Assert.assertEquals
import org.junit.Test

/** 复审 #8：moduleVersionFlow 反映当前连接模块，而不是历史最大值。 */
class ModuleVersionReadingTest {
    @Test fun reportedCodeFollowsModuleDowngrade() {
        assertEquals(2053, ModuleVersionReading.next(previous = 2074, reported = 2053, configProtocol = 2))
    }

    @Test fun reportedCodeWinsWhenReportedIsPresent() {
        assertEquals(2074, ModuleVersionReading.next(previous = 2053, reported = 2074, configProtocol = 2))
    }

    @Test fun missingReportedCodeKeepsCurrentValue() {
        // 同一代（报 configProtocol 的）模块偶发读不到 module.prop（如热更新换目录瞬间）：
        // 保持上一值，不从历史热更新事件回退旧码。
        assertEquals(2053, ModuleVersionReading.next(previous = 2053, reported = 0, configProtocol = 2))
        assertEquals(2074, ModuleVersionReading.next(previous = 2074, reported = 0, configProtocol = 2))
    }

    @Test fun responseWithoutVersionFieldsKeepsCurrentValue() {
        assertEquals(2053, ModuleVersionReading.next(previous = 2053, reported = 0, configProtocol = 2))
    }

    /**
     * 复审 P3-5：两个字段由同一提交（fe39910，v3.0.22-preview.9 / 模块 2053）一起引入，且新模块
     * Status() 每次都写 configProtocol。两者都不报的响应只可能来自更早的旧模块（降级换装），
     * 这时不得继续显示上一个（更高的）版本码，回到「未知」(0)，界面隐藏版本号。
     */
    @Test fun downgradeToModuleThatReportsNeitherFieldClearsTheStaleCode() {
        assertEquals(0, ModuleVersionReading.next(previous = 2074, reported = 0, configProtocol = 0))
        assertEquals(0, ModuleVersionReading.next(previous = 0, reported = 0, configProtocol = 0))
    }

    @Test fun parsedStatusFromAnOldModuleClearsTheFlowAfterANewOne() {
        RootModuleClient.parseResponse("""{"schemaVersion":1,"ok":true,"state":{"phase":"stopped","moduleVersionCode":2074,"configProtocol":2}}""")
        assertEquals(2074, RootModuleClient.moduleVersionFlow.value)
        RootModuleClient.parseResponse("""{"schemaVersion":1,"ok":true,"state":{"phase":"stopped","configProtocol":2}}""")
        assertEquals(2074, RootModuleClient.moduleVersionFlow.value)
        RootModuleClient.parseResponse("""{"schemaVersion":1,"ok":true,"state":{"phase":"stopped"}}""")
        assertEquals(0, RootModuleClient.moduleVersionFlow.value)
        RootModuleClient.parseResponse("""{"schemaVersion":1,"ok":true,"state":{"phase":"stopped","moduleVersionCode":2056,"configProtocol":2}}""")
        assertEquals(2056, RootModuleClient.moduleVersionFlow.value)
    }
}
