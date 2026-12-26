// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet.group.editor

import com.google.gson.JsonObject
import java.io.IOException

/**
 * 旧代次基线的配套协议兼容。
 *
 * preview.8 及更早模块写出的 `generations/<rev>/snapshot.json`、升级前遗留的群组草稿日志里
 * 没有 `configProtocol`；而模块侧 `DecodeSnapshot` 要求重新提交的快照 `configProtocol==2`。
 * - 缺字段：视为旧代次的同协议快照，补齐为 [CURRENT]（原文其余字段不动）。
 * - 等于 [CURRENT]：原样保留。
 * - 其它值：fail-closed（`module_bundle_mismatch`），绝不改写成当前协议。
 */
object SnapshotProtocol {
    /** 即 APK ↔ 模块配套协议（与 rootmodule/runtime.go ConfigProtocolVersion 交叉校验）。 */
    const val CURRENT = io.nekohasekai.sagernet.bg.RootModuleBundle.CONFIG_PROTOCOL

    @Throws(IOException::class)
    fun upgradeLegacy(snapshot: JsonObject): JsonObject {
        val field = snapshot["configProtocol"]
        if (field == null || field.isJsonNull) {
            snapshot.addProperty("configProtocol", CURRENT)
            return snapshot
        }
        // 只接受字面量为整数 CURRENT 的 JSON 数字（与模块 Go 侧解码进 int 一致）：
        // 字符串 "2"、2.0、2.5 等在这里就 fail-closed，不交给模块再以解码错误拒绝。
        val exact = field.isJsonPrimitive && field.asJsonPrimitive.isNumber && field.asString == CURRENT.toString()
        if (!exact) throw IOException("module_bundle_mismatch")
        return snapshot
    }
}
