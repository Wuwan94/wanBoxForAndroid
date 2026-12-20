// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet.route

import moe.matsuri.nb4a.utils.listByLineOrComma
import java.net.URI

/** preview.1 复审 P2-3：一条无法识别的规则集条目（已跳过，不生成规则集）。 */
internal data class RuleSetEntryFailure(val ruleName: String, val entry: String)

internal data class RuleSetFailureDigest(
    val text: String,
    val shownCount: Int,
    val omittedCount: Int,
)

/** preview.1 复审 P2-3：一条成功解析的规则集条目，字段与 resolveEntry 三元组对应。 */
internal data class RuleSetEntrySuccess(
    val ruleId: Long?,
    val ruleName: String,
    val entry: String,
    val url: String,
    val isIPRuleset: Boolean,
    val preferredTag: String,
)

/**
 * 逐条解析一条规则的规则集条目：成功的保序返回，失败的记录规则名与原文后跳过。
 * 单条失败不外泄异常、不拖垮整份配置；失败条目绝不拼猜 URL、绝不回落直连
 * （Fail-Closed 的方向不变，只是粒度从整份配置收细到单条）。
 */
internal fun resolveRuleSetEntries(
    ruleId: Long?,
    ruleName: String,
    raw: String,
    resolve: (String) -> Triple<String, Boolean, String>,
): Pair<List<RuleSetEntrySuccess>, List<RuleSetEntryFailure>> {
    val successes = ArrayList<RuleSetEntrySuccess>()
    val failures = ArrayList<RuleSetEntryFailure>()
    for (entry in raw.listByLineOrComma()) {
        val resolved = runCatching { resolve(entry) }.getOrNull()
        if (resolved == null) {
            failures.add(RuleSetEntryFailure(ruleName, entry))
        } else {
            successes.add(
                RuleSetEntrySuccess(
                    ruleId = ruleId,
                    ruleName = ruleName,
                    entry = entry,
                    url = resolved.first,
                    isIPRuleset = resolved.second,
                    preferredTag = resolved.third,
                )
            )
        }
    }
    return successes to failures
}

internal fun redactRuleSetEntryForLog(entry: String, maxLength: Int = 120): String {
    val trimmed = entry.trim()
    val redacted = runCatching {
        if ("://" !in trimmed) {
            trimmed.substringBefore('?').substringBefore('#')
        } else {
            val uri = URI(trimmed)
            val scheme = uri.scheme ?: error("missing_scheme")
            val host = uri.host ?: error("missing_host")
            buildString {
                append(scheme)
                append("://")
                append(host)
                if (uri.port >= 0) append(":${uri.port}")
                append(uri.rawPath.orEmpty())
            }
        }
    }.getOrElse {
        val withoutUserInfo = trimmed.replace(
            Regex("^([A-Za-z][A-Za-z0-9+.-]*://)[^/?#]*@"),
            "$1",
        )
        withoutUserInfo.substringBefore('?').substringBefore('#')
    }
    return redacted.take(maxLength.coerceAtLeast(0))
}

internal fun digestRuleSetFailures(
    failures: List<RuleSetEntryFailure>,
    maxItems: Int = 2,
    maxEntryChars: Int = 60,
    maxTextChars: Int = 200,
): RuleSetFailureDigest {
    val shown = failures.take(maxItems.coerceAtLeast(0))
    val text = shown.joinToString(", ") { failure ->
        "${failure.ruleName.take(32)}: ${redactRuleSetEntryForLog(failure.entry, maxEntryChars)}"
    }.take(maxTextChars.coerceAtLeast(0))
    return RuleSetFailureDigest(
        text = text,
        shownCount = shown.size,
        omittedCount = (failures.size - shown.size).coerceAtLeast(0),
    )
}
