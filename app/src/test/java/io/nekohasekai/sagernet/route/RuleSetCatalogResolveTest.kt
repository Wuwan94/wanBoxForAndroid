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
        File(rulesDir, "my-ip.srs").writeBytes(byteArrayOf(1))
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

    @Test fun explicitLocalTypePrefixesOverrideFilenameHeuristic() {
        // preview.1 复审 P2-4：显式类型前缀优先于文件名启发式；
        // 旧 local: 语义不变（my-ip.srs 仍按域名规则集，遗留行为明示）。
        assertTrue(resolve("local-ip:my-ip.srs").second)
        assertFalse(resolve("local-domain:geoip-lan.srs").second)
        assertFalse(resolve("local:my-ip.srs").second)
    }

    @Test fun explicitLocalTypePrefixesKeepSameTag() {
        val legacy = resolve("local:geoip-lan.srs").third
        assertEquals(legacy, resolve("local-ip:geoip-lan.srs").third)
        assertEquals(legacy, resolve("local-domain:geoip-lan.srs").third)
        assertEquals("local-geoip-lan", legacy)
    }

    @Test fun explicitLocalTypePrefixesStillFailClosed() {
        assertThrows(IllegalArgumentException::class.java) { resolve("local-ip:../outside.srs") }
        assertThrows(IllegalArgumentException::class.java) { resolve("local-domain:/etc/hosts") }
        assertThrows(IllegalArgumentException::class.java) { resolve("local-ip:") }
        assertThrows(IllegalArgumentException::class.java) { resolve("local-domain:") }
    }

    @Test fun filesDirRootFilesAreOutsideTheWhitelist() {
        // preview.1 复审 P2-5：白名单只有 rulesets/ 子目录，
        // filesDir 根目录下的文件（订阅缓存、备份等）一律拒绝。
        assertThrows(IllegalArgumentException::class.java) {
            RuleSetCatalog.requireInsideRuleSetDirs(File(root, "outside.srs"), listOf(rulesDir))
        }
        assertThrows(IllegalArgumentException::class.java) {
            RuleSetCatalog.requireInsideRuleSetDirs(rulesDir, listOf(rulesDir))
        }
        val inside = RuleSetCatalog.requireInsideRuleSetDirs(
            File(rulesDir, "clip.srs"), listOf(rulesDir)
        )
        assertEquals(File(rulesDir, "clip.srs").canonicalPath, inside.path)
    }

    @Test fun nestedTraversalOutOfRulesetsDirIsRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            resolve("local:sub/../../outside.srs")
        }
        // rulesets/ 子目录内的文件仍可正常解析。
        assertEquals(false, resolve("local:clip.srs").second)
    }
}
