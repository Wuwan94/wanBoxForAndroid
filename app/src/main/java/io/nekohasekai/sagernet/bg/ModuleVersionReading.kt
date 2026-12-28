// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet.bg

/**
 * moduleVersionFlow 的取值规则（纯函数，便于脱离 Android 测试）。
 *
 * 复审 #8：反映「当前连接的模块」，不是历史最大值。模块 Status() 每次现读 module.prop 报
 * moduleVersionCode，这个值可升可降（降级/换装旧模块后必须跟着降）。不再从 events 里的历史
 * 热更新事件回退，避免降级后取到旧的热更码造成显示误导。
 *
 * 复审 P3-5：不带 moduleVersionCode 的响应按 configProtocol 区分来源——
 * - 两字段由同一提交（fe39910，v3.0.22-preview.9 / 模块 2053）一起引入，且 rootmodule
 *   Runtime.Status() 每次无条件写 configProtocol；所有走 Status 信封的成功响应（status /
 *   dashboard / logs / channel / clash endpoint / node tags 及回环通道）都由 Status() 生成。
 * - configProtocol > 0、码缺失：同一代模块偶发读不到 module.prop（如热更新换目录瞬间）→ 保持上一值。
 * - 两者都缺：只可能是 preview.9 之前的旧模块（降级换装）→ 归 0（未知），界面隐藏版本号，
 *   不再滞留上一个更高的码；这类模块本就过不了 RootModuleBundle 成套校验（fail-closed）。
 */
internal object ModuleVersionReading {
    fun next(previous: Int, reported: Int, configProtocol: Int): Int = when {
        reported > 0 -> reported
        configProtocol > 0 -> previous
        else -> 0
    }
}
