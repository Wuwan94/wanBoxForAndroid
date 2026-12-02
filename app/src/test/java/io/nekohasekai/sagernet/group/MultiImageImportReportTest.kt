package io.nekohasekai.sagernet.group

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Multi-image QR import (ScannerActivity photo picker): every image takes one
 * "QR image N" label, and image-level failures and per-link failures share one
 * 1-based item sequence across the whole batch.
 */
class MultiImageImportReportTest {

    private val goodVless =
        "vless://00000000-0000-0000-0000-000000000001@example.com:443?encryption=none&security=tls#good-vless"
    private val brokenVless = "vless://00000000-0000-0000-0000-000000000002@example.net:notaport#broken-vless"
    private val unsupported = "foo://bar.example:1#mystery"

    @Test
    fun mixedImageFailuresShareOneItemSequenceAndImageNumbering() = runBlocking {
        val batch = MultiImageImportReport()

        // Image 1: one good link, one broken link (two items).
        batch.addParsed(batch.nextImageSource(), RawUpdater.parseRawReport("$goodVless\n$brokenVless"))
        // Image 2: no QR code could be decoded (one item).
        batch.addImageFailure(batch.nextImageSource(), "QR code not found")
        // Image 3: QR holds ordinary text, no share links (zero items, not a failure).
        batch.addParsed(batch.nextImageSource(), RawUpdater.parseRawReport("ordinary text"))
        // Image 4: unknown scheme (one item).
        batch.addParsed(batch.nextImageSource(), RawUpdater.parseRawReport(unsupported))

        assertEquals(listOf("good-vless"), batch.pendingProxies.map { it.displayName() })
        assertEquals(listOf(2, 3, 4), batch.failures.map { it.position })
        assertEquals(listOf("vless", "QR", "foo"), batch.failures.map { it.kind })
        assertEquals(
            listOf("QR image 1", "QR image 2", "QR image 4"),
            batch.failures.map { it.source },
        )
        assertEquals(4, batch.itemCount)
    }

    @Test
    fun independentBatchesDoNotShareState() = runBlocking {
        // N1 regression: batch state is per-batch. Interleaving two batches must
        // not reset, renumber or merge each other's items.
        val first = MultiImageImportReport()
        val second = MultiImageImportReport()

        first.addParsed(first.nextImageSource(), RawUpdater.parseRawReport(goodVless))
        second.addImageFailure(second.nextImageSource(), "QR code not found")
        first.addImageFailure(first.nextImageSource(), "QR code not found")

        assertEquals(listOf("good-vless"), first.pendingProxies.map { it.displayName() })
        assertEquals(listOf(2), first.failures.map { it.position })
        assertEquals(listOf("QR image 2"), first.failures.map { it.source })
        assertEquals(2, first.itemCount)

        assertTrue(second.pendingProxies.isEmpty())
        assertEquals(listOf(1), second.failures.map { it.position })
        assertEquals(listOf("QR image 1"), second.failures.map { it.source })
        assertEquals(1, second.itemCount)
    }

    @Test
    fun emptyReportHasNoItemsOrFailures() {
        val batch = MultiImageImportReport()

        assertTrue(batch.pendingProxies.isEmpty())
        assertTrue(batch.failures.isEmpty())
        assertEquals(0, batch.itemCount)
    }

    @Test
    fun resetStartsNumberingAndPositionsAgain() = runBlocking {
        val batch = MultiImageImportReport()
        batch.addImageFailure(batch.nextImageSource(), "QR code not found")
        batch.addParsed(batch.nextImageSource(), RawUpdater.parseRawReport(goodVless))

        batch.reset()
        batch.addImageFailure(batch.nextImageSource(), "QR code not found")

        assertTrue(batch.pendingProxies.isEmpty())
        assertEquals(listOf(1), batch.failures.map { it.position })
        assertEquals(listOf("QR image 1"), batch.failures.map { it.source })
        assertEquals(1, batch.itemCount)
    }
}
