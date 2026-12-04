package io.nekohasekai.sagernet.ui

import android.app.Dialog
import android.content.DialogInterface
import android.os.Bundle
import android.widget.Toast
import androidx.fragment.app.DialogFragment
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.SagerNet
import io.nekohasekai.sagernet.bg.OutboundReferenceWarning

/** Arguments contain only the sanitized warning text and its one-use token. */
class OutboundReferenceWarningDialog : DialogFragment() {
    val requestToken: String get() = requireArguments().getString("token").orEmpty()
    val isResult: Boolean get() = requireArguments().getBoolean("result")

    override fun onStart() {
        super.onStart()
        if (dialog?.isShowing == true) arguments?.getString("pending_review_id")?.let {
            (activity as? MainActivity)?.acknowledgeOutboundReview(it)
        }
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val builder = MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.outbound_reference_title)
            .setMessage(requireArguments().getString("message"))
        if (isResult) return builder
            .setPositiveButton(android.R.string.ok) { _, _ -> cancelWarning() }
            .setNeutralButton(R.string.outbound_reference_review) { _, _ ->
                cancelWarning()
                (activity as? MainActivity)?.displayFragmentWithId(R.id.nav_route)
            }.create()
        return builder
            .setNegativeButton(android.R.string.cancel) { _, _ -> cancelWarning() }
            .setNeutralButton(R.string.outbound_reference_review) { _, _ ->
                if (SagerNet.commandController.cancelOutboundConfirmation(requestToken)) {
                    (activity as? MainActivity)?.displayFragmentWithId(R.id.nav_route)
                }
            }
            .setPositiveButton(R.string.outbound_reference_continue) { _, _ ->
                if (!SagerNet.commandController.continueOutboundConfirmation(requestToken)) {
                    Toast.makeText(requireContext(), R.string.outbound_reference_expired, Toast.LENGTH_LONG).show()
                }
            }
            .create()
    }

    override fun onCancel(dialog: DialogInterface) {
        cancelWarning()
        super.onCancel(dialog)
    }

    private fun cancelWarning() {
        if (isResult) {
            val state = SagerNet.commandController.state.value as?
                io.nekohasekai.sagernet.bg.ServiceCommandController.CommandState.Confirmed
            if (state?.warningResult?.requestToken == requestToken) SagerNet.commandController.acknowledge()
        } else {
            // C1：这条确认是为「切换到目标节点」弹出的。取消后目标未生效，
            // 用户仍停留在原节点——必须明确告知，不能静默结束让人以为切换成功了。
            val hadTarget = requireArguments().getBoolean("has_target")
            if (SagerNet.commandController.cancelOutboundConfirmation(requestToken) && hadTarget) {
                Toast.makeText(requireContext(), R.string.outbound_reference_cancelled_target, Toast.LENGTH_LONG).show()
            }
        }
    }

    companion object {
        fun newResult(warning: OutboundReferenceWarning) = newWarning(warning, result = true)

        fun newWarning(warning: OutboundReferenceWarning, result: Boolean = false, pendingReviewId: String? = null) =
            OutboundReferenceWarningDialog().apply {
                val context = SagerNet.application
                arguments = Bundle().apply {
                    putString("token", warning.requestToken)
                    putBoolean("result", result)
                    putBoolean("has_target", warning.targetProfileId != null)
                    putString("pending_review_id", pendingReviewId)
                    putString("message", context.getString(if (result) R.string.outbound_reference_result
                        else R.string.outbound_reference_message) + "\n\n" + warning.issues.joinToString("\n") {
                        // N6：策略组缺失的类型文案用“策略组”，与节点/策略组出站区分。
                        val type = when (it.kind) {
                            io.nekohasekai.sagernet.route.OutboundReferenceValidator.ReferenceKind.POLICY_GROUP ->
                                context.getString(R.string.route_policy_group)
                            else -> context.getString(R.string.outbound_reference_type)
                        }
                        context.getString(R.string.outbound_reference_item, it.ruleName, it.ruleId, type, it.missingId)
                    })
                }
            }
    }
}
