// @author 雾晚
package io.nekohasekai.sagernet.ui

import io.nekohasekai.sagernet.utils.LandingIpInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** F2（参考 Throne 1.4.5）：节点卡片的出口 IP 项只来自仪表盘现有的落地 IP 结果。 */
class ProfileExitIpItemTest {

    @Test
    fun connectedCurrentNodeShowsLandingIpFromDashboardResult() {
        assertEquals(
            ProfileExitIpItem(ip = "203.0.113.7", countryCode = "HK"),
            profileExitIpItem(isCurrentProfile = true, connected = true, landing = landing("203.0.113.7", "HK")),
        )
    }

    @Test
    fun currentNodeWithoutLandingResultHasNoExitIpItem() {
        assertNull(profileExitIpItem(isCurrentProfile = true, connected = true, landing = null))
        assertNull(profileExitIpItem(isCurrentProfile = true, connected = true, landing = landing("  ", "HK")))
    }

    @Test
    fun nonCurrentNodeNeverShowsAnExitIpEvenWhenAResultExists() {
        assertNull(profileExitIpItem(isCurrentProfile = false, connected = true, landing = landing("203.0.113.7", "HK")))
    }

    @Test
    fun currentNodeWhileDisconnectedHasNoExitIpItem() {
        assertNull(profileExitIpItem(isCurrentProfile = true, connected = false, landing = landing("203.0.113.7", "HK")))
    }

    @Test
    fun missingCountryCodeLeavesOnlyTheIp() {
        val item = profileExitIpItem(isCurrentProfile = true, connected = true, landing = landing("2001:db8::1", ""))
        assertEquals(ProfileExitIpItem(ip = "2001:db8::1", countryCode = ""), item)
        assertEquals("2001:db8::1", item?.label())
        assertEquals("HK 203.0.113.7", ProfileExitIpItem("203.0.113.7", "HK").label())
    }

    private fun landing(ip: String, countryCode: String) = LandingIpInfo(
        ip = ip,
        country = "",
        countryCode = countryCode,
        countryFlag = "",
        city = "",
        region = "",
        isp = "",
        org = "",
        asn = "",
        durationMs = 0,
    )
}
