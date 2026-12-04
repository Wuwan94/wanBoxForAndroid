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
        const val INVALID_CLASH_ENTRY = "invalid_clash_entry"
        const val MISSING_CLASH_TYPE = "missing_clash_type"
        const val UNSUPPORTED_CLASH_TYPE = "unsupported_clash_type"
        const val MISSING_CLASH_SERVER = "missing_clash_server"
        const val INVALID_CLASH_PORT = "invalid_clash_port"
        const val MAX_REASON = 120
        private const val MAX_LABEL = 40

        private val linkPattern = Regex("^[A-Za-z][A-Za-z0-9+.-]*://(?:\\S+)?")
        private val schemePattern = Regex("[A-Za-z][A-Za-z0-9+.-]*://", RegexOption.IGNORE_CASE)

        /** Share-link schemes the batch parser knows; used to spot copies that lost their `//`. */
        private val truncatedLinkPattern = Regex(
            "^(ss|ssr|vmess|vless|trojan|trojan-go|socks|socks4|socks4a|socks5|hysteria|hysteria2|hy2|" +
                "tuic|juicity|snell|anytls|awg|wireguard|sn|naive\\+https?):(?!//)\\S+",
            RegexOption.IGNORE_CASE,
        )

        fun looksLikeLink(text: String): Boolean = linkPattern.containsMatchIn(text)

        /** A known scheme followed by `:` but missing `//`, such as a truncated `vmess:eyJ…` copy. */
        fun looksLikeTruncatedLink(text: String): Boolean = truncatedLinkPattern.matches(text)

        /** Avoid clipboard prompts for ordinary web pages while allowing unknown share-link schemes. */
        fun hasShareLinkCandidate(text: String): Boolean = text.lineSequence().any { rawLine ->
            schemePattern.findAll(rawLine).any { match ->
                val scheme = match.value.substringBefore("://").lowercase()
                scheme != "http" && scheme != "https"
            }
        }

        fun ofLink(position: Int, link: String, reason: String) =
            ImportFailure(position, schemeOf(link), labelOf(link), reason)

        fun unsupported(position: Int, link: String) = ofLink(position, link, UNSUPPORTED)

        /**
         * Reason shown for a link whose parser threw. Parser messages often quote the whole
         * input (passwords, UUIDs, hosts), so only the exception type is ever reported.
         */
        fun reasonOf(error: Throwable): String =
            error.javaClass.simpleName.takeIf { it.isNotBlank() } ?: "Exception"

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

        private fun schemeOf(link: String): String =
            (if (link.contains("://")) link.substringBefore("://") else link.substringBefore(':')).lowercase()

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

/**
 * Nodes that parsed, in input order, plus every item that did not.
 *
 * [itemCount] is the number of source positions this report spans: every item that took
 * a position in the input, including items that were skipped without becoming a node or a
 * failure (such as a subscription link). Producers keep every failure position within
 * `1..itemCount`, and [merge] advances the next source's positions by exactly this count, so merged
 * failures keep their original positions.
 */
class ImportParseReport(
    val proxies: List<AbstractBean>,
    val failures: List<ImportFailure>,
    val itemCount: Int = proxies.size + failures.size,
) {
    fun withFallbackFailureIfEmpty(kind: String, reason: String): ImportParseReport =
        if (proxies.isEmpty() && failures.isEmpty() && itemCount == 0) {
            ImportParseReport(proxies, listOf(ImportFailure(1, kind, null, reason)), 1)
        } else {
            this
        }

    fun withFallbackFailureIfInputBlank(
        input: String,
        kind: String,
        reason: String,
    ): ImportParseReport =
        if (input.isBlank()) withFallbackFailureIfEmpty(kind, reason) else this

    companion object {
        /** A source whose [count] items were all skipped: no node, no failure, positions kept. */
        fun skippedItems(count: Int) = ImportParseReport(emptyList(), emptyList(), count)

        /** Merge per-file reports while assigning a single 1-based position sequence. */
        fun merge(reports: Iterable<Pair<ImportParseReport, String>>): ImportParseReport {
            val proxies = mutableListOf<AbstractBean>()
            val failures = mutableListOf<ImportFailure>()
            var itemOffset = 0
            for ((report, source) in reports) {
                proxies.addAll(report.proxies)
                failures.addAll(
                    report.failures.map { failure ->
                        failure.copy(position = failure.position + itemOffset, source = source)
                    }
                )
                itemOffset += report.itemCount
            }
            return ImportParseReport(proxies, failures, itemOffset)
        }
    }
}
