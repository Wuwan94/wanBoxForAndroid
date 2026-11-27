package io.nekohasekai.sagernet.ui

import android.content.Context
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.group.ImportFailure

/**
 * @author 雾晚: per-item result of a manual batch import. Shown only when some
 * item failed; a clean import keeps the existing "N added" snackbar.
 */
object ImportReportDialog {

    fun failureLines(context: Context, failures: List<ImportFailure>): String {
        val unsupported = context.getString(R.string.import_report_unsupported)
        val localized = failures.map {
            if (it.reason == ImportFailure.UNSUPPORTED) it.copy(reason = unsupported) else it
        }
        return ImportFailure.describe(localized) { context.getString(R.string.import_report_more, it) }
    }

    fun message(context: Context, added: Int, failures: List<ImportFailure>): String =
        context.getString(R.string.import_report_summary, added, failures.size) +
            "\n\n" + failureLines(context, failures)

    /** Returns false (and shows nothing) when no item failed. */
    fun showIfFailed(context: Context, added: Int, failures: List<ImportFailure>): Boolean {
        if (failures.isEmpty()) return false
        MaterialAlertDialogBuilder(context)
            .setTitle(R.string.import_report_title)
            .setMessage(message(context, added, failures))
            .setPositiveButton(android.R.string.ok, null)
            .show()
        return true
    }
}
