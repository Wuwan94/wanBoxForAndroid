package io.nekohasekai.sagernet.ui

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * preview.9 复审 P1-3（方案 B）：thin 构建没有进程内核心，Root 端点也尚未提供拓扑探测；
 * 在端点补齐前，拓扑弹窗必须在构建任何探测之前明确告知不支持，
 * 不得再显示「未测到本机公网 IP / 未测到此节点的落地 IP」这类误导结论。
 */
class NodeTopologyThinGateContractTest {

    private val source = File("src/main/java/io/nekohasekai/sagernet/ui/NodeTopologyPopup.kt").readText()

    @Test fun showRefusesBeforeBuildingAnyProbeWhenCoreIsAbsent() {
        val show = source.substringAfter("fun show(activity: MainActivity, profileId: Long) {")
        val gate = show.indexOf("if (!CoreRuntime.available)")
        val overlay = show.indexOf("CoroutineScope(")
        assertTrue("thin gate missing", gate >= 0)
        assertTrue("gate must run before the probe scope is created", gate < overlay)
        assertTrue(show.substring(gate, overlay).contains("R.string.node_topology_thin_unsupported"))
    }

    @Test fun unsupportedMessageIsLocalised() {
        for (path in listOf("src/main/res/values/strings.xml", "src/main/res/values-zh-rCN/strings.xml")) {
            assertTrue(path, File(path).readText().contains("name=\"node_topology_thin_unsupported\""))
        }
    }
}
