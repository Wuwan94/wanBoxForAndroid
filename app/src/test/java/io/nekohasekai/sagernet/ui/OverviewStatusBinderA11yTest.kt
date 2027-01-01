// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet.ui

import io.nekohasekai.sagernet.bg.BaseService.State
import io.nekohasekai.sagernet.ui.OverviewStatus.Action
import io.nekohasekai.sagernet.ui.OverviewStatus.Reason
import io.nekohasekai.sagernet.ui.OverviewStatus.Tone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * preview.6 复审 P2-2：状态带是 polite live region，朗读文案不得含每秒变化的在线时长，
 * 且只在状态身份（tone/reason/errorCode）或朗读文字变化时才重写 contentDescription。
 * 真机 TalkBack 播报未验证。
 */
class OverviewStatusBinderA11yTest {
    private val clock = Regex("""\d{2}:\d{2}:\d{2}""")
    private val connected = OverviewStatus(Tone.RUNNING, Reason.CONNECTED, Action.DISCONNECT)
    private val plain = "代理运行中"

    @Test fun connectedA11yDetailDropsUptime() {
        val a = OverviewStatusBinder.a11yDetail(connected, "已连接 · 00:12:35", plain)
        val b = OverviewStatusBinder.a11yDetail(connected, "已连接 · 00:00:00", plain)
        assertEquals(a.toString(), b.toString())
        assertEquals(plain, a.toString())
        assertFalse(clock.containsMatchIn(a))
    }

    @Test fun otherReasonsKeepTheirDetail() {
        for (status in listOf(
            OverviewStatus(Tone.BUSY, Reason.CONNECTING, Action.NONE),
            OverviewStatus(Tone.BUSY, Reason.STOPPING, Action.NONE, busyStopping = true),
            OverviewStatus(Tone.STOPPED, Reason.STOPPED, Action.CONNECT),
            OverviewStatus(Tone.ERROR, Reason.MODULE_UNREACHABLE, Action.NONE),
            OverviewStatus(Tone.ERROR, Reason.MODULE_FAILED, Action.RETRY, errorCode = "startup_timeout"),
            OverviewStatus(Tone.ERROR, Reason.DEGRADED, Action.DISCONNECT, showFailover = true),
        )) {
            assertEquals(status.reason.name, "原因文案", OverviewStatusBinder.a11yDetail(status, "原因文案", plain).toString())
        }
    }

    @Test fun identityFollowsToneReasonAndErrorCodeOnly() {
        val s1 = OverviewStatus.resolve(OverviewStatus.Input(State.Connected, modulePhase = "running", moduleHealth = "ok"))
        val s2 = OverviewStatus.resolve(OverviewStatus.Input(State.Connected, modulePhase = "running", moduleHealth = "ok", commFailures = 1))
        assertEquals(OverviewStatusBinder.a11yIdentity(s1), OverviewStatusBinder.a11yIdentity(s2))
        assertEquals(OverviewStatusBinder.a11yIdentity(connected), OverviewStatusBinder.a11yIdentity(connected.copy(showFailover = true)))
        assertNotEquals(OverviewStatusBinder.a11yIdentity(connected),
            OverviewStatusBinder.a11yIdentity(OverviewStatus(Tone.RUNNING, Reason.DEGRADED, Action.DISCONNECT)))
        assertNotEquals(OverviewStatusBinder.a11yIdentity(connected),
            OverviewStatusBinder.a11yIdentity(OverviewStatus(Tone.ERROR, Reason.CONNECTED, Action.DISCONNECT)))
        val failedA = OverviewStatus(Tone.ERROR, Reason.MODULE_FAILED, Action.RETRY, errorCode = "startup_timeout")
        assertNotEquals(OverviewStatusBinder.a11yIdentity(failedA),
            OverviewStatusBinder.a11yIdentity(failedA.copy(errorCode = "root_required")))
    }
}
