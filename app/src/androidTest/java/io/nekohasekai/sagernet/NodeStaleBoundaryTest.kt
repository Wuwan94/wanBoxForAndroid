// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet

import android.content.Intent
import android.widget.TextView
import androidx.test.platform.app.InstrumentationRegistry
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.database.ProxyGroup
import io.nekohasekai.sagernet.database.SagerDatabase
import io.nekohasekai.sagernet.database.ProfileManager
import io.nekohasekai.sagernet.fmt.shadowsocks.ShadowsocksBean
import io.nekohasekai.sagernet.database.GroupManager
import io.nekohasekai.sagernet.ui.MainActivity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * preview.6 复审 P3-3：停留在概览页时，当前节点的测速结果跨过 30 分钟边界要自动变为「已过期」，
 * 不需要切换节点或重进页面。合成节点（保留的 .invalid 主机），不联网、不启动服务。
 */
class NodeStaleBoundaryTest {
    @Test fun dashboardNodeInfoFlipsToStaleAfterBoundaryWithoutReload() {
        assumeTrue("stale boundary check runs in the debug lane only", BuildConfig.DEBUG)
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val oldSelected = DataStore.selectedProxy
        val oldGroup = DataStore.selectedGroup
        var groupId = 0L
        var activity: MainActivity? = null
        val ping = 37
        try {
            runBlocking {
                groupId = SagerDatabase.groupDao.createGroup(ProxyGroup(name = "过期边界", type = GroupType.BASIC, userOrder = 9000L))
                val bean = ShadowsocksBean().apply {
                    initializeDefaultValues(); name = "边界 01"
                    serverAddress = "node.invalid"; serverPort = 443
                    method = "aes-128-gcm"; password = "public-ui-fixture"
                }
                val profile = ProfileManager.createProfile(groupId, bean)
                profile.status = 1; profile.ping = ping
                // 20 秒后跨过 30 分钟边界：先看到「上次测速」，停留后变为「已过期」。
                profile.lastTestedAt = System.currentTimeMillis() - 30 * 60_000L + 20_000L
                ProfileManager.updateProfile(profile)
                DataStore.selectedProxy = profile.id
                DataStore.selectedGroup = groupId
            }
            activity = instrumentation.startActivitySync(
                Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
            val host = activity!!

            fun nodeInfo(): String {
                var text = ""
                instrumentation.runOnMainSync { text = host.findViewById<TextView>(R.id.nodeInfo)?.text?.toString().orEmpty() }
                return text
            }
            fun await(label: String, timeoutMs: Long, predicate: (String) -> Boolean) {
                val deadline = System.currentTimeMillis() + timeoutMs
                while (System.currentTimeMillis() < deadline) {
                    if (predicate(nodeInfo())) return
                    Thread.sleep(200)
                }
                fail("Timed out waiting for $label after ${timeoutMs}ms; nodeInfo='${nodeInfo()}'")
            }
            val fresh = host.getString(R.string.overview_node_last_test, ping)
            val stale = host.getString(R.string.node_stale_test_ms, ping)
            await("fresh last-test label", 15_000) { it.contains(fresh) }
            await("stale label after boundary", 35_000) { it.contains(stale) }
        } finally {
            activity?.let { host -> instrumentation.runOnMainSync { host.finish() } }
            if (groupId > 0) runBlocking { GroupManager.deleteGroup(groupId) }
            DataStore.selectedProxy = oldSelected; DataStore.selectedGroup = oldGroup
        }
    }
}
