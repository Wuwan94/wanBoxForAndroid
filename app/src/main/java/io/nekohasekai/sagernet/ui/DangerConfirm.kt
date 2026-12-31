// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet.ui

import android.content.Context
import android.content.DialogInterface
import androidx.annotation.StringRes
import androidx.appcompat.app.AlertDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.nekohasekai.sagernet.R

/**
 * UI 重设计（批次 7）：危险操作确认的统一写法。
 *
 * - 标题说明**对象**（「删除分组「X」？」），正文说明**后果**（删什么、能否撤销、何时生效）；
 * - 确认按钮用具体动词（删除／清空／重置），不用「是」「确定」；取消是 `android.R.string.cancel`；
 * - 仍是一次确认，不改变原有授权与确认语义（例如 `confirmProfileDelete` 关闭时照旧直接删）。
 */
object DangerConfirm {

    /** 给 [AlertDialog.Builder]（含 AlertDialogFragment 的 prepare）套上统一的危险确认内容。 */
    fun AlertDialog.Builder.dangerContent(
        title: CharSequence,
        consequence: CharSequence,
        @StringRes action: Int,
        onConfirm: () -> Unit,
    ): AlertDialog.Builder = setTitle(title)
        .setMessage(consequence)
        .setPositiveButton(action) { _, _ -> onConfirm() }
        .setNegativeButton(android.R.string.cancel, null)

    /** 立即显示；确认按钮着错误色（文字仍是动词，不只靠颜色区分）。 */
    fun show(
        context: Context,
        title: CharSequence,
        consequence: CharSequence,
        @StringRes action: Int,
        onConfirm: () -> Unit,
    ): AlertDialog {
        val dialog = MaterialAlertDialogBuilder(context)
            .dangerContent(title, consequence, action, onConfirm)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(DialogInterface.BUTTON_POSITIVE)
                ?.setTextColor(context.getColor(R.color.wb_status_error))
        }
        dialog.show()
        return dialog
    }
}
