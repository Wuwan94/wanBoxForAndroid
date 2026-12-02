package io.nekohasekai.sagernet.group

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
                listOf(goodVless, brokenVless, unsupported).joinToString("\n"),
                reportUnsupportedSchemes = true,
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
    fun clashMissingServerAndInvalidPortAreReportedWithoutChangingSubscriptionFailureCount() = runBlocking {
        val yaml = """
            proxies:
              - name: ok-socks
                type: socks5
                server: 192.0.2.1
                port: 1080
              - name: missing-server
                type: vless
                port: 443
                uuid: 00000000-0000-0000-0000-000000000001
              - name: invalid-port
                type: trojan
                server: 192.0.2.3
                port: nope
                password: secret
        """.trimIndent()
        val failures = SubscriptionParseFailures()

        val report = kotlinx.coroutines.withContext(failures) {
            RawUpdater.parseRawReport(yaml)
        }

        assertEquals(listOf("ok-socks"), report.proxies.map { it.displayName() })
        assertEquals(listOf(2, 3), report.failures.map { it.position })
        assertEquals(listOf("missing-server", "invalid-port"), report.failures.map { it.label })
        assertEquals(ImportFailure.MISSING_CLASH_SERVER, report.failures[0].reason)
        assertEquals(ImportFailure.INVALID_CLASH_PORT, report.failures[1].reason)
        assertEquals(0, failures.count)
    }

    @Test
    fun scalarClashEntryIsReportedWithoutHidingValidNodes() = runBlocking {
        val yaml = """
            proxies:
              - name: ok-socks
                type: socks5
                server: 192.0.2.1
                port: 1080
              - not-a-proxy
        """.trimIndent()
        val subscriptionFailures = SubscriptionParseFailures()

        val report = kotlinx.coroutines.withContext(subscriptionFailures) {
            RawUpdater.parseRawReport(yaml)
        }

        assertEquals(listOf("ok-socks"), report.proxies.map { it.displayName() })
        assertEquals(2, report.itemCount)
        assertEquals(1, report.failures.size)
        assertEquals(2, report.failures.single().position)
        assertEquals("clash", report.failures.single().kind)
        assertNull(report.failures.single().label)
        assertEquals(ImportFailure.INVALID_CLASH_ENTRY, report.failures.single().reason)
        assertEquals(0, subscriptionFailures.count)
    }

    @Test
    fun legacySubscriptionStopsAtMalformedClashEntryAndKeepsEarlierFailureCount() = runBlocking {
        val yaml = """
            proxies:
              - name: ok-before-malformed
                type: socks5
                server: 192.0.2.1
                port: 1080
              - name: unsupported
                type: unsupported-protocol
                server: 192.0.2.2
                port: 1080
              - not-a-proxy
              - name: ok-after-malformed
                type: socks5
                server: 192.0.2.3
                port: 1080
        """.trimIndent()
        val subscriptionFailures = SubscriptionParseFailures()

        val parsed = kotlinx.coroutines.withContext(subscriptionFailures) {
            RawUpdater.parseRaw(yaml)
        }

        assertEquals(listOf("ok-before-malformed"), parsed.orEmpty().map { it.displayName() })
        assertEquals(0, subscriptionFailures.count)
    }

    @Test
    fun legacySubscriptionDoesNotCountUnsupportedClashTypesWhenNoNodesAreParsed() = runBlocking {
        val yaml = """
            proxies:
              - name: unsupported
                type: unsupported-protocol
                server: 192.0.2.2
                port: 1080
        """.trimIndent()
        val subscriptionFailures = SubscriptionParseFailures()

        val parsed = kotlinx.coroutines.withContext(subscriptionFailures) {
            RawUpdater.parseRaw(yaml)
        }

        assertNull(parsed)
        assertEquals(0, subscriptionFailures.count)
    }

    @Test
    fun legacySubscriptionParseKeepsAcceptingAClashNodeWithBlankServer() = runBlocking {
        val yaml = """
            proxies:
              - name: blank-server
                type: vless
                server: ""
                port: 443
                uuid: 00000000-0000-0000-0000-000000000001
        """.trimIndent()

        val legacy = RawUpdater.parseRaw(yaml)
        val manualReport = RawUpdater.parseRawReport(yaml)

        assertEquals(1, legacy?.size)
        assertTrue(manualReport.proxies.isEmpty())
        assertEquals(ImportFailure.MISSING_CLASH_SERVER, manualReport.failures.single().reason)
    }

    @Test
    fun malformedClashYamlProducesAVisibleFailure() = runBlocking {
        val report = RawUpdater.parseRawReport("proxies: [")

        assertTrue(report.proxies.isEmpty())
        assertEquals(1, report.failures.size)
        assertEquals("clash", report.failures.single().kind)
        assertTrue(report.failures.single().reason.isNotBlank())
    }

    @Test
    fun ordinaryTextMentioningProxiesIsNotReportedAsClashFailure() = runBlocking {
        for (text in listOf(
            "proxies:",
            "说明文字 proxies: 这里不是配置",
            "proxies: hello",
            "proxies: {hello: world}",
        )) {
            val report = RawUpdater.parseRawReport(text)

            assertTrue("Unexpected failures for: $text", report.failures.isEmpty())
            assertEquals("Unexpected item count for: $text", 0, report.itemCount)
        }
    }

    @Test
    fun clashListWithOnlyScalarEntriesReportsEachInvalidItem() = runBlocking {
        val report = RawUpdater.parseRawReport(
            """
                proxies:
                  - not-a-proxy
                  - still-not-a-proxy
            """.trimIndent()
        )

        assertTrue(report.proxies.isEmpty())
        assertEquals(2, report.itemCount)
        assertEquals(listOf(1, 2), report.failures.map { it.position })
        assertEquals(listOf("clash", "clash"), report.failures.map { it.kind })
        assertEquals(
            listOf(ImportFailure.INVALID_CLASH_ENTRY, ImportFailure.INVALID_CLASH_ENTRY),
            report.failures.map { it.reason },
        )
    }

    @Test
    fun naiveHttpsSchemeStillUsesTheExistingParser() = runBlocking {
        val report = RawUpdater.parseRawReport("naive+https://example.com:443#compound")

        assertTrue(report.failures.isEmpty())
        assertEquals(1, report.proxies.size)
    }

    @Test
    fun incompleteClashEndpointsAreReportedForManualImportsOnly() = runBlocking {
        val yaml = """
            proxies:
              - name: anytls-missing-server
                type: anytls
                port: 443
                password: secret
              - name: hysteria-missing-port
                type: hysteria
                server: hysteria.example
              - name: hysteria2-missing-server
                type: hysteria2
                port: 443
              - name: tuic-missing-port
                type: tuic
                server: tuic.example
                uuid: 00000000-0000-0000-0000-000000000001
        """.trimIndent()

        val report = RawUpdater.parseRawReport(yaml)

        assertTrue(report.proxies.isEmpty())
        assertEquals(
            listOf(
                ImportFailure.MISSING_CLASH_SERVER,
                ImportFailure.INVALID_CLASH_PORT,
                ImportFailure.MISSING_CLASH_SERVER,
                ImportFailure.INVALID_CLASH_PORT,
            ),
            report.failures.map { it.reason },
        )
        assertEquals(4, RawUpdater.parseRaw(yaml)?.size)
    }

    @Test
    fun manualClashEndpointValidationCoversOtherEndpointProtocols() = runBlocking {
        val yaml = """
            proxies:
              - name: socks5-missing-server
                type: socks5
                server: ""
                port: 1080
              - name: http-missing-port
                type: http
                server: http.example
              - name: ss-missing-port
                type: ss
                server: ss.example
                cipher: aes-128-gcm
                password: secret
              - name: ssr-missing-port
                type: ssr
                server: ssr.example
              - name: wireguard-missing-server
                type: wireguard
                port: 51820
              - name: snell-missing-port
                type: snell
                server: snell.example
        """.trimIndent()

        val report = RawUpdater.parseRawReport(yaml)

        assertTrue(report.proxies.isEmpty())
        assertEquals(
            listOf(
                ImportFailure.MISSING_CLASH_SERVER,
                ImportFailure.INVALID_CLASH_PORT,
                ImportFailure.INVALID_CLASH_PORT,
                ImportFailure.INVALID_CLASH_PORT,
                ImportFailure.MISSING_CLASH_SERVER,
                ImportFailure.INVALID_CLASH_PORT,
            ),
            report.failures.map { it.reason },
        )
    }

    @Test
    fun wireguardPeersOnlyClashEntryImportsForManualImport() = runBlocking {
        // Clash Meta lets WireGuard put the endpoint inside `peers`; the top level then has no server/port.
        val yaml = """
            proxies:
              - name: wireguard-peers-only
                type: wireguard
                private-key: cGVlcnMtb25seS1wcml2YXRlLWtleS1wbGFjZWhvbGRlcj0=
                ip: 172.16.0.2
                peers:
                  - server: wg.example
                    port: 51820
                    public-key: cGVlcnMtb25seS1wdWJsaWMta2V5LXBsYWNlaG9sZGVyMD0=
                    allowed-ips: ["0.0.0.0/0"]
        """.trimIndent()

        val report = RawUpdater.parseRawReport(yaml, preserveSubscriptionBehavior = false)

        assertTrue(
            "peers-only WireGuard must not be reported: ${report.failures}",
            report.failures.none { it.reason == ImportFailure.MISSING_CLASH_SERVER },
        )
        assertTrue(report.failures.isEmpty())
        val bean = report.proxies.single()
        assertEquals("wireguard-peers-only", bean.displayName())
        assertEquals("wg.example", bean.serverAddress)
        assertEquals(51820, bean.serverPort)
        // Interface fields stay at the top level in this layout and must survive the peers[0] lookup.
        val wireguard = bean as io.nekohasekai.sagernet.fmt.wireguard.WireGuardBean
        assertEquals("cGVlcnMtb25seS1wcml2YXRlLWtleS1wbGFjZWhvbGRlcj0=", wireguard.privateKey)
        assertEquals("172.16.0.2/32", wireguard.localAddress)
        assertEquals("cGVlcnMtb25seS1wdWJsaWMta2V5LXBsYWNlaG9sZGVyMD0=", wireguard.peerPublicKey)
    }

    @Test
    fun truncatedShareLinkWithoutSlashesIsReportedForManualImport() = runBlocking {
        // A copy that lost its "//" (e.g. "vmess:eyJ…") must show up as a failed item, not vanish.
        val truncated = "vmess:eyJhZGQiOiJ0cnVuY2F0ZWQuZXhhbXBsZSIsInBvcnQiOiI0NDMifQ"
        val report = RawUpdater.parseRawReport("$goodVless\n$truncated\nNote: ordinary text")

        assertEquals(listOf("good-vless"), report.proxies.map { it.displayName() })
        val failure = report.failures.single()
        assertEquals(2, failure.position)
        assertEquals("vmess", failure.kind)
        assertEquals(ImportFailure.UNSUPPORTED, failure.reason)
        assertEquals(2, report.itemCount)
    }

    @Test
    fun linkFailureReasonNeverEchoesCredentialsFromTheRawLink() = runBlocking {
        val secretPassword = "Sup3rSecretTrojanPass"
        val secretUuid = "11111111-2222-3333-4444-555555555555"
        val leakyTrojan = "trojan://$secretPassword@secret-host.example:notaport#leaky-trojan"
        val leakyVless = "vless://$secretUuid@secret-host.example:notaport#leaky-vless"

        val report = RawUpdater.parseRawReport(listOf(goodVless, leakyTrojan, leakyVless).joinToString("\n"))

        assertEquals(listOf("good-vless"), report.proxies.map { it.displayName() })
        assertEquals(listOf("leaky-trojan", "leaky-vless"), report.failures.map { it.label })
        for (failure in report.failures) {
            assertTrue(failure.reason.isNotBlank())
            for (secret in listOf(secretPassword, secretUuid, "secret-host.example", "notaport")) {
                assertFalse("reason leaks '$secret': ${failure.reason}", failure.reason.contains(secret))
            }
        }
    }

    @Test
    fun emptyPayloadUnknownSchemeIsReportedAsUnsupported() = runBlocking {
        val report = RawUpdater.parseRawReport("foo://")

        assertTrue(report.proxies.isEmpty())
        assertEquals(1, report.itemCount)
        assertEquals(1, report.failures.single().position)
        assertEquals("foo", report.failures.single().kind)
        assertEquals(ImportFailure.UNSUPPORTED, report.failures.single().reason)
    }

    @Test
    fun aShareLinkAfterPlainTextOnItsLineIsStillImported() = runBlocking {
        val report = RawUpdater.parseRawReport(
            "Friend sent this: $goodVless\nNote: $unsupported\nordinary text"
        )

        assertEquals(listOf("good-vless"), report.proxies.map { it.displayName() })
        assertEquals(listOf("foo"), report.failures.map { it.kind })
        assertEquals(listOf(2), report.failures.map { it.position })
        assertEquals(2, report.itemCount)
    }

    @Test
    fun repeatedSuccessfulLinksRemainSeparateSuccessfulInputItems() = runBlocking {
        val report = RawUpdater.parseRawReport("$goodVless\n$goodVless\n$brokenVless")

        assertEquals(2, report.proxies.size)
        assertEquals(1, report.failures.size)
        assertEquals(3, report.itemCount)
    }

    @Test
    fun manualImportSplitsUnknownSchemesButSubscriptionParsingKeepsLegacyLineResult() = runBlocking {
        val text = "$goodVless $unsupported"

        val legacy = RawUpdater.parseRaw(text).orEmpty()
        val report = RawUpdater.parseRawReport(text)

        assertEquals(1, legacy.size)
        assertTrue(legacy.single().displayName().contains("foo://"))
        assertEquals(listOf("good-vless"), report.proxies.map { it.displayName() })
        assertEquals(listOf(2), report.failures.map { it.position })
        assertEquals(listOf("foo"), report.failures.map { it.kind })
        assertEquals(2, report.itemCount)
    }

    @Test
    fun sameLineHttpProxyAndUnknownSchemeKeepBothItems() = runBlocking {
        val report = RawUpdater.parseRawReport("http://valid.example/ $unsupported")

        assertEquals(1, report.proxies.size)
        assertEquals("valid.example", report.proxies.single().serverAddress)
        assertEquals(listOf("foo"), report.failures.map { it.kind })
        assertEquals(listOf(2), report.failures.map { it.position })
        assertEquals(2, report.itemCount)
    }

    @Test
    fun sameLineHttpSubscriptionUrlAndUnknownSchemeAreBothReported() = runBlocking {
        val report = RawUpdater.parseRawReport("http://valid.example/config foo://bad")

        assertTrue(report.proxies.isEmpty())
        assertEquals(listOf("http", "foo"), report.failures.map { it.kind })
        assertEquals(listOf(1, 2), report.failures.map { it.position })
        assertEquals(2, report.itemCount)
    }

    @Test
    fun schemesInsideVlessQueryAndFragmentDoNotSplitTheLink() = runBlocking {
        val base = goodVless.substringBefore('#')
        val links = listOf(
            "$base&tag=http://query.example/#query-name",
            "$base#http://fragment.example/path",
        )

        for (link in links) {
            val report = RawUpdater.parseRawReport(link)

            assertEquals("Unexpected parse for: $link", 1, report.proxies.size)
            assertTrue("Unexpected failures for: $link", report.failures.isEmpty())
            assertEquals("Unexpected item count for: $link", 1, report.itemCount)
        }
    }

    @Test
    fun schemeLikeTextInsideTrojanUserInfoDoesNotCreateAnotherItem() = runBlocking {
        val report = RawUpdater.parseRawReport("trojan://secret://value@example.org:443#trojan")

        assertEquals(1, report.proxies.size + report.failures.size)
        assertEquals(1, report.itemCount)
    }

    @Test
    fun unknownShareLinksTriggerClipboardPromptButWebPagesAndPlainTextDoNot() {
        assertTrue(ImportFailure.hasShareLinkCandidate("custom+secure://example.com:443#node"))
        assertTrue(ImportFailure.hasShareLinkCandidate("vless://00000000-0000-0000-0000-000000000001@example.com:443"))
        assertTrue(ImportFailure.hasShareLinkCandidate("foo://"))
        assertTrue(ImportFailure.hasShareLinkCandidate("Note: custom+secure://example.com:443#node"))
        assertFalse(ImportFailure.hasShareLinkCandidate("https://example.com/path"))
        assertFalse(ImportFailure.hasShareLinkCandidate("just ordinary text"))
    }

    @Test
    fun qrPlainTextIsNotCountedAsFailure() = runBlocking {
        val text = "ordinary text"
        val report = RawUpdater.parseRawReport(text)
            .withFallbackFailureIfInputBlank(text, "QR", "no share links")

        assertTrue(report.failures.isEmpty())
        assertEquals(0, report.itemCount)
    }

    @Test
    fun emptyQrInputCanBeReportedAsOneFailedImportItem() = runBlocking {
        val report = RawUpdater.parseRawReport("")
            .withFallbackFailureIfInputBlank("", "QR", "no share links")

        assertEquals(1, report.failures.single().position)
        assertEquals("QR", report.failures.single().kind)
        assertEquals(1, report.itemCount)
    }

    @Test
    fun fileFallbackCountsBlankInputButNotOrdinaryText() = runBlocking {
        val ordinaryText = "ordinary text"
        val ordinaryReport = RawUpdater.parseRawReport(ordinaryText)
            .withFallbackFailureIfInputBlank(ordinaryText, "file", "no supported items")
        val blankReport = RawUpdater.parseRawReport("  \n\t")
            .withFallbackFailureIfInputBlank("  \n\t", "file", "no supported items")

        assertTrue(ordinaryReport.failures.isEmpty())
        assertEquals(0, ordinaryReport.itemCount)
        assertEquals(1, blankReport.failures.single().position)
        assertEquals("file", blankReport.failures.single().kind)
        assertEquals(1, blankReport.itemCount)
    }

    @Test
    fun nonLinkLinesDoNotAffectFailurePositionsAndSameLineLinksKeepDistinctPositions() = runBlocking {
        val report = RawUpdater.parseRawReport(
            "ordinary text\nfoo://one.example:1#first bar+tls://two.example:2#second\nmore text"
        )

        assertEquals(listOf(1, 2), report.failures.map { it.position })
        assertEquals(listOf("foo", "bar+tls"), report.failures.map { it.kind })
        // ScannerActivity advances the next image by this count, not by failures alone.
        assertEquals(2, report.itemCount)
    }

    @Test
    fun zipEntryReportsUseOneGlobalPositionSequence() = runBlocking {
        val first = RawUpdater.parseRawReport("$goodVless\n$brokenVless")
        val second = RawUpdater.parseRawReport("$goodTrojan\n$brokenVless")

        val merged = ImportParseReport.merge(
            listOf(
                first to "nodes.zip [1] first.yaml",
                second to "nodes.zip [2] second.yaml",
            )
        )

        assertEquals(listOf("good-vless", "good-trojan"), merged.proxies.map { it.displayName() })
        assertEquals(listOf(2, 4), merged.failures.map { it.position })
        assertEquals(
            listOf("nodes.zip [1] first.yaml", "nodes.zip [2] second.yaml"),
            merged.failures.map { it.source },
        )
        assertEquals(4, merged.itemCount)
    }

    @Test
    fun nonLinkTextDoesNotChangeLegacySingleSubscriptionShortcutBehavior() = runBlocking {
        val report = io.nekohasekai.sagernet.ktx.parseShareLinks(
            "clash://install-config?url=https://sub.example/config\nordinary text"
        )

        assertTrue(report.proxies.isEmpty())
        assertTrue(report.failures.isEmpty())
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
