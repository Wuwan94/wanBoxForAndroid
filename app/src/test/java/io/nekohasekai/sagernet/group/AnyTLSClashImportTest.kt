package io.nekohasekai.sagernet.group

import kotlinx.coroutines.runBlocking
import moe.matsuri.nb4a.proxy.anytls.AnyTLSBean
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Clash / mihomo 订阅里的 AnyTLS `client-metadata` 必须进 Bean（NetProxy #345 同类缺口）。 */
class AnyTLSClashImportTest {

    @Test
    fun clashAnyTlsKeepsClientMetadata() = runBlocking {
        val bean = importSingle("client-metadata: mihomo")
        assertEquals("mihomo", bean.clientMetadata)
    }

    @Test
    fun clashAnyTlsAcceptsUnderscoreSpelling() = runBlocking {
        val bean = importSingle("client_metadata: mihomo")
        assertEquals("mihomo", bean.clientMetadata)
    }

    @Test
    fun clashAnyTlsWithoutClientMetadataLeavesItEmpty() = runBlocking {
        val bean = importSingle(null)
        assertTrue(bean.clientMetadata.isNullOrEmpty())
        assertEquals("pw", bean.password)
        assertEquals("anytls.example", bean.sni)
    }

    private suspend fun importSingle(extraLine: String?): AnyTLSBean {
        val extra = extraLine?.let { "\n    $it" } ?: ""
        val yaml = """
proxies:
  - name: anytls-meta
    type: anytls
    server: anytls.example
    port: 443
    password: pw
    sni: anytls.example$extra
""".trimStart()
        val report = RawUpdater.parseRawReport(yaml)
        assertEquals(emptyList<Any>(), report.failures)
        return report.proxies.single() as AnyTLSBean
    }
}
