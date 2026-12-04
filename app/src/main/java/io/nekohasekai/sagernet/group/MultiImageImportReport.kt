package io.nekohasekai.sagernet.group

import io.nekohasekai.sagernet.fmt.AbstractBean

/**
 * @author 雾晚: running result of a multi-image QR import. A single counter numbers the
 * images ("QR image N") and a single offset numbers the items, so an image that could
 * not be decoded and the links inside a decoded image share one 1-based position
 * sequence, the same way [ImportParseReport.merge] numbers archive entries.
 *
 * One instance belongs to exactly one import batch and is confined to that batch's
 * single coroutine; it is not thread-safe and must never be shared between batches
 * or kept as Activity-level state.
 */
class MultiImageImportReport {
    private val failureList = mutableListOf<ImportFailure>()
    private val pendingList = mutableListOf<AbstractBean>()
    private var imageCount = 0

    /** Items seen so far (links plus undecodable images); the next item is `itemCount + 1`. */
    var itemCount = 0
        private set

    val failures: List<ImportFailure> get() = failureList

    /** Parsed nodes waiting to be saved once the whole batch has been read. */
    val pendingProxies: List<AbstractBean> get() = pendingList

    /** Label for the next image; every image takes exactly one number, decoded or not. */
    fun nextImageSource(): String = "QR image ${++imageCount}"

    /** Adds what one decoded image parsed to, shifting its failures past the earlier items. */
    fun addParsed(source: String, report: ImportParseReport) {
        pendingList.addAll(report.proxies)
        report.failures.mapTo(failureList) { failure ->
            failure.copy(position = failure.position + itemCount, source = source)
        }
        itemCount += report.itemCount
    }

    /** Records an image that produced no parse report at all (no QR code, unreadable file). */
    fun addImageFailure(source: String, reason: String) {
        itemCount++
        failureList.add(ImportFailure(itemCount, "QR", null, reason, source))
    }

    fun clearPending() = pendingList.clear()

    fun reset() {
        failureList.clear()
        pendingList.clear()
        imageCount = 0
        itemCount = 0
    }
}
