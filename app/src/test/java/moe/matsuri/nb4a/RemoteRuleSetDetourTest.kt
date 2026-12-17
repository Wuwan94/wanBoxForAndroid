package moe.matsuri.nb4a

import moe.matsuri.nb4a.SingBoxOptions.RuleSet
import org.junit.Assert.assertEquals
import org.junit.Test

/** preview.9 复审 P2-6：远程规则集的 download_detour 必须是实际的主出站 tag，而非写死 "proxy"。 */
class RemoteRuleSetDetourTest {

    @Test fun downloadDetourFollowsTheMainProxyTag() {
        val ruleSets = mutableListOf<RuleSet>()
        val tag = generateRemoteRuleSet(
            "https://raw.githubusercontent.com/MetaCubeX/meta-rules-dat/sing/geo/geosite/cn.srs",
            ruleSets, "1d", "geosite-cn", downloadDetour = "香港 01",
        )
        assertEquals("geosite-cn", tag)
        assertEquals("香港 01", ruleSets.single().download_detour)
        assertEquals("remote", ruleSets.single().type)
    }

    @Test fun localRuleSetsHaveNoDetour() {
        val ruleSets = mutableListOf<RuleSet>()
        generateRemoteRuleSet("/data/local/rules/clip.srs", ruleSets, "1d", "local-clip", downloadDetour = "香港 01")
        assertEquals("local", ruleSets.single().type)
        assertEquals(null, ruleSets.single().download_detour)
    }
}
