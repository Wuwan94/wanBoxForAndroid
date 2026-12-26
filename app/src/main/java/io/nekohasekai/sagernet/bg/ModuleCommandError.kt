// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet.bg

import org.json.JSONObject
import java.io.IOException

/**
 * 结果型命令（diagnostics export / node urltest / node speedtest）的失败。
 *
 * 复审 #6：[code] 是稳定错误码（只放行 [a-z_]，用于文案映射）；[detail] 是 wanboxctl
 * 已脱敏的底层原因（如 FUSE 返回的 PathError），供日志与失败提示显示，不再被吞掉。
 * message 形如 "<code>: <detail>"，RootModuleClient.safeError 取冒号前缀即得稳定码。
 */
class ModuleCommandError(val code: String, val detail: String) :
    IOException(if (detail.isEmpty()) code else "$code: $detail") {
    companion object {
        private val stableCode = Regex("[a-z_]{1,80}")
        private const val MAX_DETAIL = 512

        fun fromResult(json: JSONObject): ModuleCommandError? {
            val raw = json.optString("error").takeIf { it.isNotEmpty() } ?: return null
            val code = raw.takeIf { it.matches(stableCode) } ?: "module_operation_failed"
            val detail = json.optString("detail")
                .map { if (it < ' ' || it == '\u007f') ' ' else it }.joinToString("")
                .trim().take(MAX_DETAIL)
            return ModuleCommandError(code, detail)
        }
    }
}
