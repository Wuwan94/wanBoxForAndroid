// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet.bg

import io.nekohasekai.sagernet.BuildConfig
import java.io.IOException

/**
 * APK ↔ Root 模块配套校验。
 *
 * - [CONFIG_PROTOCOL] 必须与 rootmodule/runtime.go 的 ConfigProtocolVersion、
 *   rootmodule/pack.py 的 CONFIG_PROTOCOL_VERSION 相同（tools 测试交叉校验）。
 * - 模块状态必须同时报告 configProtocol 与 moduleVersionCode；旧模块不报（=0）即视为
 *   不配套，fail-closed，提示「请从同一 Release 成套更新 APK 和 Root 模块」。
 * - 模块版本码不得低于本 APK 所属 Release 的模块码 [requiredModuleVersion]。
 */
object RootModuleBundle {
    const val CONFIG_PROTOCOL = 2
    const val MISMATCH = "module_bundle_mismatch"

    /** 预览 flavor 用 PRE_VERSION_CODE，正式渠道用 VERSION_CODE（与 pack.py 选码一致）。 */
    fun requiredModuleVersion(
        preCode: Int = BuildConfig.PRE_VERSION_CODE_RAW,
        formalCode: Int = BuildConfig.VERSION_CODE_RAW,
    ): Int = if (preCode > 0) preCode else formalCode

    fun isCompatible(moduleVersionCode: Int, configProtocol: Int, required: Int = requiredModuleVersion()): Boolean =
        configProtocol == CONFIG_PROTOCOL && moduleVersionCode > 0 && moduleVersionCode >= required

    @Throws(IOException::class)
    fun requireCompatible(moduleVersionCode: Int, configProtocol: Int, required: Int = requiredModuleVersion()) {
        if (!isCompatible(moduleVersionCode, configProtocol, required)) throw IOException(MISMATCH)
    }
}
