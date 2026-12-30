// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet.bg

import android.content.Context
import io.nekohasekai.sagernet.R

/** Fixed error codes only: never render exception messages containing user data. @author 雾晚 */
object RootModuleErrors {
    /** 与 rootmodule/runtime.go 的稳定错误码保持一致。 */
    const val BootSettingsInvalid = "boot_settings_invalid"
    const val BootSettingsUnreadable = "boot_settings_unreadable"
    internal fun resource(code: String): Int = when (code) {
        "install_data_update_pending", "data_update_pending" -> R.string.root_module_data_pending
        "stop_node_tests_before_update" -> R.string.root_module_data_test_busy
        "stop_subscription_updates_before_update", "subscription_cancel_timeout" -> R.string.root_module_data_subscription_busy
        "install_data_selection_changed", "install_data_selection_invalid" -> R.string.root_module_data_selection_error
        "installer_journal_corrupt" -> R.string.root_module_data_journal_corrupt
        "node_tag_not_found", "node_select_failed",
        "node_select_unsupported", "clash_api_disabled", "module_not_running" -> R.string.root_module_node_switch_failed
        // C3：未确认与「热切换失败」不同——前者是模块没确认，节点根本没切，
        // 归到通用失败文案会让用户以为已回退到完整应用。
        "node_select_not_confirmed", "node_switch_not_confirmed" -> R.string.root_module_node_switch_not_confirmed
        // C3：另有操作在跑，给出「等待后重试」而不是笼统失败。
        "module_busy" -> R.string.root_module_busy
        "revision_conflict" -> R.string.root_module_revision_conflict
        // phase2: core watchdog / health codes get plain-language messages
        "core_exited", "plugin_exited", "core_killed_after_timeout", "core_retry" -> R.string.module_reason_core_exit
        "retry_limit_reached" -> R.string.module_reason_retry_limit
        "startup_timeout" -> R.string.module_reason_startup_timeout
        "group_editor_recovery_required" -> R.string.group_editor_recovery_required
        // N2 fail-closed fallback: name the fix instead of a generic failure.
        "duplicate_tag" -> R.string.root_module_duplicate_tag
        "cleanup_required" -> R.string.module_reason_cleanup_required
        "cleanup_unrecoverable" -> R.string.module_reason_cleanup_unrecoverable
        "root_required" -> R.string.module_reason_root_required
        "module_protocol_mismatch" -> R.string.module_reason_protocol_mismatch
        // 配套校验（APK 侧启动前 / 模块侧快照与安装包 manifest）：要求成套更新。
        RootModuleBundle.MISMATCH, "package_bundle_metadata_missing", "package_version_mismatch",
        "package_build_metadata_invalid" -> R.string.module_reason_bundle_mismatch
        "module_disabled_or_missing" -> R.string.module_reason_disabled
        "node_failover_no_candidate" -> R.string.module_failover_no_candidate
        // 开机自启：下发后回读不一致 / 没有取得可用结论——都已回滚为原设置。
        "module_autostart_not_applied" -> R.string.autostart_module_not_applied
        "module_autostart_unconfirmed" -> R.string.autostart_module_unconfirmed
        // 模块 boot 配置损坏/不可读：不是“已生效”也不是“已关闭”，给待处理提示。
        BootSettingsInvalid -> R.string.autostart_boot_config_invalid
        BootSettingsUnreadable -> R.string.autostart_boot_config_unreadable
        // 复审 #6：诊断导出失败各自给出原因，不再落到「请授予 Root…」的通用文案。
        "diagnostics_target_exists" -> R.string.diagnostics_reason_target_exists
        "diagnostics_publish_failed" -> R.string.diagnostics_reason_publish_failed
        "diagnostics_destination_unavailable", "diagnostics_target_not_regular",
        "diagnostics_invalid_request" -> R.string.diagnostics_reason_destination
        "diagnostics_export_failed" -> R.string.diagnostics_reason_export_failed
        // 复审 #9：文件已写入 Download，只是目录同步失败——提示先检查文件，避免盲目重试。
        "diagnostics_dir_sync_failed" -> R.string.diagnostics_reason_dir_sync_failed
        else -> R.string.root_module_action_failed
    }

    /** phase2: disconnect reason categories (module events disconnect_* / reconnect_*). */
    fun reasonCategory(code: String): Int? = when (code.substringBefore(':').removePrefix("reconnect_").let { if (it.startsWith("disconnect_")) it else "disconnect_" + it }) {
        "disconnect_core_exit" -> R.string.module_cat_core_exit
        "disconnect_network_change" -> R.string.module_cat_network_change
        "disconnect_node_fail" -> R.string.module_cat_node_fail
        "disconnect_tun_fail" -> R.string.module_cat_tun_fail
        "disconnect_unknown" -> R.string.module_cat_unknown
        else -> null
    }

    /** Human text for a module event code (events.json); unknown codes are shown verbatim. */
    fun eventLabel(context: Context, code: String): String {
        val base = code.substringBefore(':')
        reasonCategory(base)?.takeIf { base.startsWith("disconnect_") }?.let {
            return context.getString(R.string.module_event_disconnect, context.getString(it))
        }
        return when {
            base == "reconnect_ok" -> context.getString(R.string.module_event_reconnect)
            base.startsWith("core_exit_") -> context.getString(R.string.module_event_core_exit, base.removePrefix("core_exit_"))
            base == "node_unhealthy" -> context.getString(R.string.module_event_node_unhealthy)
            base == "node_failover" || base == "node_failover_manual" -> context.getString(R.string.module_event_failover)
            base == "tun_rebuilt" -> context.getString(R.string.module_event_tun_rebuilt)
            base == "network_changed" -> context.getString(R.string.module_cat_network_change)
            else -> code
        }
    }

    fun message(context: Context, code: String): String {
        val safe = code.takeIf { it.matches(Regex("[a-z_]{1,80}")) } ?: "module_operation_failed"
        return context.getString(resource(safe)) + " ($safe)"
    }

    /** 模块给出的（已脱敏的）底层原因；没有则 null。 */
    fun detail(error: Throwable): String? =
        generateSequence(error) { it.cause }.filterIsInstance<ModuleCommandError>().firstOrNull()
            ?.detail?.takeIf { it.isNotEmpty() }

    fun message(context: Context, error: Exception): String {
        // preview.3 复审 PR-2：DNS 地址带 user:password@ 时 buildConfig 失败关闭；它的消息已脱敏，
        // 但不是 `[a-z_]+:` 稳定码，safeError 会把它吞成 module_operation_failed。先识别，给出
        // 固定文案 + 槽位与脱敏地址，让用户知道去哪里改。不写 Logcat。
        io.nekohasekai.sagernet.fmt.dnsCredentialsFailureDetail(error)?.let { detail ->
            return context.getString(R.string.dns_credentials_unsupported) + "\n" + detail
        }
        val code = RootModuleClient.safeError(error)
        if (error !is InstallerDataCommit.Failure || resource(code) != R.string.root_module_action_failed)
            return message(context, code) + (detail(error)?.let { "\n$it" } ?: "")
        val stage = when (error.stage) {
            InstallerDataCommit.Stage.QUIESCE -> R.string.root_module_stage_quiesce
            InstallerDataCommit.Stage.BACKUP -> R.string.root_module_stage_backup
            InstallerDataCommit.Stage.JOURNAL -> R.string.root_module_stage_journal
            InstallerDataCommit.Stage.MODULE_PREPARE -> R.string.root_module_stage_prepare
            InstallerDataCommit.Stage.APP_RESTORE -> R.string.root_module_stage_restore
            InstallerDataCommit.Stage.MODULE_FINISH -> R.string.root_module_stage_finish
            InstallerDataCommit.Stage.ACKNOWLEDGE -> R.string.root_module_stage_acknowledge
            InstallerDataCommit.Stage.REFRESH -> R.string.root_module_stage_refresh
        }
        return context.getString(R.string.root_module_data_stage_failed, context.getString(stage), code)
    }
}
