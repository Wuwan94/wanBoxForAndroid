package io.nekohasekai.sagernet.route

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

/** preview.9 复审 P2-3/P2-6：规则集条目判定、Fail-Closed 与 local: 路径收口。 */
class RuleSetCatalogResolveTest {

    private lateinit var root: File
    private lateinit var rulesDir: File
    private val catalog = RuleSetCatalog(listOf(
        "geosite-cn" to "https://example.com/geo/geosite/cn.srs",
        "geoip-cn" to "https://example.com/geo/geoip/cn.srs",
    ))

    @Before fun setUp() {
        root = Files.createTempDirectory("ruleset-resolve").toFile()
        rulesDir = File(root, "rulesets").apply { mkdirs() }
        File(rulesDir, "clip.srs").writeBytes(byteArrayOf(1))
        File(rulesDir, "geoip-lan.srs").writeBytes(byteArrayOf(1))
        File(root, "outside.srs").writeBytes(byteArrayOf(1))
    }

    @After fun tearDown() { root.deleteRecursively() }

    private fun resolve(entry: String) = RuleSetCatalog.resolveEntry(entry, listOf(rulesDir), catalog)

    @Test fun localNamesContainingIpAreNotIpRuleSets() {
        assertFalse(resolve("local:clip.srs").second)
        assertFalse(resolve("clip.srs").second)
    }

    @Test fun geoipPrefixedLocalFilesAreIpRuleSets() {
        assertTrue(resolve("local:geoip-lan.srs").second)
        assertTrue(resolve("geoip-lan.srs").second)
    }

    @Test fun catalogAndGeoFallbacksStillResolve() {
        assertEquals(Triple("https://example.com/geo/geosite/cn.srs", false, "geosite-cn"), resolve("geosite:cn"))
        assertTrue(resolve("geoip:cn").second)
        assertEquals(false, resolve("geosite:google").second)
        assertTrue(resolve("geoip:jp").second)
    }

    @Test fun unknownEntriesFailClosed() {
        assertThrows(IllegalArgumentException::class.java) { resolve("not-a-ruleset") }
        assertThrows(IllegalArgumentException::class.java) { resolve("clip") }
    }

    @Test fun localPathsMustStayInsideRuleSetDirectories() {
        assertThrows(IllegalArgumentException::class.java) { resolve("local:../outside.srs") }
        assertThrows(IllegalArgumentException::class.java) { resolve("local:" + File(root, "outside.srs").absolutePath) }
        assertThrows(IllegalArgumentException::class.java) { resolve("local:/etc/hosts") }
        assertThrows(IllegalArgumentException::class.java) { resolve("local:") }
        val inside = resolve("local:" + File(rulesDir, "clip.srs").absolutePath)
        assertEquals(File(rulesDir, "clip.srs").canonicalPath, File(inside.first).canonicalPath)
    }

    @Test fun absolutePathOutsideDirectoriesIsNotTreatedAsLocalFile() {
        // 未带 local: 前缀的绝对路径同样不能越出规则集目录；无法识别即 Fail-Closed。
        assertThrows(IllegalArgumentException::class.java) { resolve(File(root, "outside.srs").absolutePath) }
    }
}
