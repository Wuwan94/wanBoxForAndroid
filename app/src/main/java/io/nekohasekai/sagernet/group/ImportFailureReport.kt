package io.nekohasekai.sagernet.group

import io.nekohasekai.sagernet.fmt.AbstractBean
import java.net.URLDecoder

/**
 * @author 雾晚: one item of a batch import (share links, clipboard, QR, file) that
 * could not become a node. [position] is 1-based within the batch, [kind] is the
 * link scheme or Clash `type`, [label] the node name when the item carried one.
 */
data class ImportFailure(
    val position: Int,
    val kind: String,
    val label: String?,
    val reason: String,
    val source: String? = null,
) {
    companion object {
        /** Reason recorded for a `scheme://` item no parser handles. */
        const val UNSUPPORTED = "unsupported"
        const val MISSING_CLASH_TYPE = "missing_clash_type"
        const val UNSUPPORTED_CLASH_TYPE = "unsupported_clash_type"
        const val MAX_REASON = 120
        private const val MAX_LABEL = 40

        private val linkPattern = Regex("^[A-Za-z][A-Za-z0-9+.-]*://\\S+")

        fun looksLikeLink(text: String): Boolean = linkPattern.containsMatchIn(text)

        fun ofLink(position: Int, link: String, reason: String) =
            ImportFailure(position, schemeOf(link), labelOf(link), reason)

        fun unsupported(position: Int, link: String) = ofLink(position, link, UNSUPPORTED)

        /**
         * One line per failure, capped at [maxLines]; the rest collapse into a
         * single line produced by [more] from the hidden count.
         */
        fun describe(
            failures: List<ImportFailure>,
            maxLines: Int = 10,
            more: (Int) -> String,
        ): String {
            val lines = failures.take(maxLines).map { it.line() }.toMutableList()
            if (failures.size > maxLines) lines.add(more(failures.size - maxLines))
            return lines.joinToString("\n")
        }

        private fun schemeOf(link: String): String = link.substringBefore("://").lowercase()

        private fun labelOf(link: String): String? {
            if (!link.contains('#')) return null
            val raw = link.substringAfterLast('#')
            val decoded = runCatching { URLDecoder.decode(raw, "UTF-8") }.getOrDefault(raw)
            return decoded.trim().takeIf { it.isNotEmpty() }?.take(MAX_LABEL)
        }
    }

    fun line(): String {
        val origin = source?.takeIf { it.isNotBlank() }?.let { " [$it]" } ?: ""
        val name = label?.let { "「$it」" } ?: ""
        val shown = if (reason.length > MAX_REASON) reason.take(MAX_REASON) + "…" else reason
        return "#$position$origin $kind$name: $shown"
    }
}

/** Nodes that parsed, in input order, plus every item that did not. */
class ImportParseReport(
    val proxies: List<AbstractBean>,
    val failures: List<ImportFailure>,
)
