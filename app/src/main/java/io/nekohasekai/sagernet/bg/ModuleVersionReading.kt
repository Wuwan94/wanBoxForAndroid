// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet.bg

/**
 * moduleVersionFlow 的取值规则（纯函数，便于脱离 Android 测试）。
 *
 * 复审 #8：反映「当前连接的模块」，不是历史最大值。模块 Status() 每次现读 module.prop 报
 * moduleVersionCode，这个值可升可降（降级/换装旧模块后必须跟着降）；只有不带该字段的响应
 * （旧模块、非 Status() 响应）才参考本次响应里最新的热更新提交事件，否则保持原值。
 */
internal object ModuleVersionReading {
    fun next(previous: Int, reported: Int, hotUpdateCodes: List<Int>): Int = when {
        reported > 0 -> reported
        hotUpdateCodes.isNotEmpty() -> hotUpdateCodes.last()
        else -> previous
    }
}
