// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet.route

import moe.matsuri.nb4a.utils.listByLineOrComma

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

internal fun redactRuleSetEntryForLog(entry: String, maxLength: Int = 120): String =
    entry.take(maxLength.coerceAtLeast(0))

internal fun digestRuleSetFailures(
    failures: List<RuleSetEntryFailure>,
    maxItems: Int = 2,
    maxEntryChars: Int = 60,
    maxTextChars: Int = 200,
): RuleSetFailureDigest = RuleSetFailureDigest("", 0, failures.size)
