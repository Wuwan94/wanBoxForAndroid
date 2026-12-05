package moe.matsuri.nb4a.ui

import android.content.Context
import android.widget.TextView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.ktx.Logs
import io.nekohasekai.sagernet.ktx.readableMessage
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import io.nekohasekai.sagernet.SagerNet
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

object Dialogs {
    // P2-13: a dialog needs a live window, so it follows its screen's lifecycle when it has one.
    private fun scopeOf(context: Context): CoroutineScope =
        (context as? LifecycleOwner)?.lifecycleScope ?: SagerNet.application.applicationScope

    fun logExceptionAndShow(context: Context, e: Exception, callback: Runnable) {
        Logs.e(e)
        scopeOf(context).launch(Dispatchers.Main.immediate) {
            MaterialAlertDialogBuilder(context)
                .setTitle(R.string.error_title)
                .setMessage(e.readableMessage)
                .setCancelable(false)
                .setPositiveButton(android.R.string.ok) { _, _ ->
                    callback.run()
                }
                .show()
        }
    }

    fun message(context: Context, title: String, message: String) {
        scopeOf(context).launch(Dispatchers.Main.immediate) {
            val dialog = MaterialAlertDialogBuilder(context)
                .setTitle(title)
                .setMessage(message)
                .setCancelable(true)
                .show()
            dialog.findViewById<TextView>(android.R.id.message)?.apply {
                setTextIsSelectable(true)
            }
        }
    }
}