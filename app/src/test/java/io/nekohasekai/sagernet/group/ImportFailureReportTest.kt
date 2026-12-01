package io.nekohasekai.sagernet.group

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Batch import (clipboard / QR / file) reports every item that failed instead of
 * silently dropping it, while the items that parsed are still returned for saving.
 */
class ImportFailureReportTest {

    private val goodVless =
        "vless://00000000-0000-0000-0000-000000000001@example.com:443?encryption=none&security=tls#good-vless"
    private val goodTrojan = "trojan://secret@example.org:443?security=tls#good-trojan"
    private val brokenVless = "vless://00000000-0000-0000-0000-000000000002@example.net:notaport#broken-vless"
    private val unsupported = "foo://bar.example:1#mystery"

    @Test
    fun mixedShareLinksKeepSuccessesAndReportEachFailure() = runBlocking {
        val report = RawUpdater.parseRawReport(
            listOf(goodVless, brokenVless, goodTrojan, unsupported).joinToString("\n")
        )

        assertEquals(listOf("good-vless", "good-trojan"), report.proxies.map { it.displayName() })
        assertEquals(2, report.failures.size)

        val broken = report.failures[0]
        assertEquals(2, broken.position)
        assertEquals("vless", broken.kind)
        assertEquals("broken-vless", broken.label)
        assertTrue(broken.reason.isNotBlank())

        val unknown = report.failures[1]
        assertEquals(4, unknown.position)
        assertEquals("foo", unknown.kind)
        assertEquals(ImportFailure.UNSUPPORTED, unknown.reason)
    }

    @Test
    fun subscriptionFailureCounterExcludesUnsupportedSchemes() = runBlocking {
        val failures = SubscriptionParseFailures()
        val report = kotlinx.coroutines.withContext(failures) {
            io.nekohasekai.sagernet.ktx.parseShareLinks(
                listOf(goodVless, brokenVless, unsupported).joinToString("\n")
            )
        }

        assertEquals(1, report.proxies.size)
        assertEquals(2, report.failures.size)
        assertEquals(1, failures.count)
    }

    @Test
    fun allBrokenLinksReturnNoProxiesButKeepTheReasons() = runBlocking {
        val text = listOf(brokenVless, unsupported).joinToString("\n")

        val report = RawUpdater.parseRawReport(text)

        assertTrue(report.proxies.isEmpty())
        assertEquals(listOf(1, 2), report.failures.map { it.position })
        // The legacy entry point keeps its contract: nothing parsed means null.
        assertNull(RawUpdater.parseRaw(text))
    }

    @Test
    fun cleanInputHasNoFailuresAndParsesExactlyAsBefore() = runBlocking {
        val text = listOf(goodVless, goodTrojan).joinToString("\n")

        val report = RawUpdater.parseRawReport(text)

        assertTrue(report.failures.isEmpty())
        assertEquals(
            RawUpdater.parseRaw(text)!!.map { it.displayName() },
            report.proxies.map { it.displayName() }
        )
        assertEquals(listOf("good-vless", "good-trojan"), report.proxies.map { it.displayName() })
    }

    @Test
    fun clashFileReportsTheProxyThatCouldNotBeRead() = runBlocking {
        val yaml = """
            proxies:
              - name: ok-socks
                type: socks5
                server: 192.0.2.1
                port: 1080
              - name: bad-socks
                type: socks5
                server: 192.0.2.2
                port: not-a-number
        """.trimIndent()

        val report = RawUpdater.parseRawReport(yaml)

        assertEquals(listOf("ok-socks"), report.proxies.map { it.displayName() })
        assertEquals(1, report.failures.size)
        assertEquals(2, report.failures[0].position)
        assertEquals("socks5", report.failures[0].kind)
        assertEquals("bad-socks", report.failures[0].label)
    }

    @Test
    fun clashMissingAndUnsupportedTypesAreReportedWithoutDroppingSuccessesOrChangingCounts() = runBlocking {
        val yaml = """
            proxies:
              - name: ok-socks
                type: socks5
                server: 192.0.2.1
                port: 1080
              - name: unknown
                type: unsupported-protocol
                server: 192.0.2.2
                port: 1080
              - name: missing-type
                server: 192.0.2.3
                port: 1080
        """.trimIndent()
        val failures = SubscriptionParseFailures()

        val report = kotlinx.coroutines.withContext(failures) {
            RawUpdater.parseRawReport(yaml)
        }

        assertEquals(listOf("ok-socks"), report.proxies.map { it.displayName() })
        assertEquals(listOf(2, 3), report.failures.map { it.position })
        assertEquals("unsupported-protocol", report.failures[0].kind)
        assertEquals(ImportFailure.UNSUPPORTED_CLASH_TYPE, report.failures[0].reason)
        assertEquals("clash", report.failures[1].kind)
        assertEquals(ImportFailure.MISSING_CLASH_TYPE, report.failures[1].reason)
        assertEquals(0, failures.count)
    }

    @Test
    fun compoundSchemeIsPreservedForUnsupportedLinks() = runBlocking {
        val report = RawUpdater.parseRawReport("naive+https://example.com:443#compound")

        assertEquals("naive+https", report.failures.single().kind)
    }

    @Test
    fun failureLineIncludesArchiveEntrySourceWhenAvailable() {
        val failure = ImportFailure(2, "vless", "bad-node", "invalid port", "nodes.zip [3] dir/nodes.yaml")

        assertEquals(
            "#2 [nodes.zip [3] dir/nodes.yaml] vless「bad-node」: invalid port",
            failure.line()
        )
    }

    @Test
    fun failureLinesAreCappedWithAMoreLine() {
        val failures = (1..5).map { ImportFailure(it, "vless", "n$it", "bad port") }

        val text = ImportFailure.describe(failures, maxLines = 3) { more -> "+$more" }

        assertEquals(
            listOf("#1 vless「n1」: bad port", "#2 vless「n2」: bad port", "#3 vless「n3」: bad port", "+2"),
            text.lines()
        )
    }

    @Test
    fun failureLineOmitsMissingLabelAndTrimsLongReasons() {
        val long = "x".repeat(200)

        val line = ImportFailure.describe(listOf(ImportFailure(7, "ss", null, long))) { "" }

        assertEquals("#7 ss: " + "x".repeat(ImportFailure.MAX_REASON) + "…", line)
    }
}
