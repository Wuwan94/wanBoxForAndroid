package io.nekohasekai.sagernet.widget

import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.utils.LandingIpManager
import android.widget.LinearLayout
import android.widget.ScrollView
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.view.LayoutInflater
import android.widget.TextView
import android.widget.Toast
import android.content.res.ColorStateList
import android.graphics.Color
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.ktx.getColorAttr
import io.nekohasekai.sagernet.utils.LandingIpInfo

object LandingIpBottomSheet {

    fun show(
        activity: FragmentActivity,
        info: LandingIpInfo,
        onRefresh: () -> Unit,
    ) {
        val dialog = BottomSheetDialog(activity)
        val view = LayoutInflater.from(activity).inflate(R.layout.layout_landing_ip_details, null)
        dialog.setContentView(view)

        val tvLocation = view.findViewById<TextView>(R.id.tv_location)
        val tvFullIp = view.findViewById<TextView>(R.id.tv_full_ip)
        val tvIsp = view.findViewById<TextView>(R.id.tv_isp)
        val tvAsn = view.findViewById<TextView>(R.id.tv_asn)
        val tvDuration = view.findViewById<TextView>(R.id.tv_duration)
        val btnCopyIp = view.findViewById<MaterialButton>(R.id.btn_copy_ip)
        val btnRetest = view.findViewById<MaterialButton>(R.id.btn_retest)
        val btnDismiss = view.findViewById<MaterialButton>(R.id.btn_dismiss)

        tvLocation.text = info.locationText
        tvFullIp.text = info.ip
        tvIsp.text = if (info.isp.isNotBlank()) info.isp else activity.getString(R.string.unknown)
        tvAsn.text = if (info.asn.isNotBlank()) info.asn else activity.getString(R.string.unknown)
        tvDuration.text = "${info.durationMs} ms"

        val isNight = io.nekohasekai.sagernet.utils.Theme.usingNightMode()

        // phase2: colors follow the active theme (light/dark, 外观主题色) instead of fixed hex per mode.
        val cardBgColor: Int? = activity.getColor(R.color.minimal_card)
        val strokeColor: Int? = activity.getColor(R.color.minimal_line)
        val primaryTextColor: Int? = activity.getColor(R.color.minimal_text)
        val secondaryTextColor: Int? = activity.getColor(R.color.minimal_secondary)

        if (cardBgColor != null) {
            view.findViewById<com.google.android.material.card.MaterialCardView>(R.id.card_ip)?.setCardBackgroundColor(cardBgColor)
            view.findViewById<com.google.android.material.card.MaterialCardView>(R.id.card_details)?.setCardBackgroundColor(cardBgColor)
        }
        if (strokeColor != null) {
            view.findViewById<com.google.android.material.card.MaterialCardView>(R.id.card_ip)?.strokeColor = strokeColor
            view.findViewById<com.google.android.material.card.MaterialCardView>(R.id.card_details)?.strokeColor = strokeColor
            view.findViewById<android.view.View>(R.id.divider1)?.setBackgroundColor(strokeColor)
            view.findViewById<android.view.View>(R.id.divider2)?.setBackgroundColor(strokeColor)
        }
        if (primaryTextColor != null) {
            view.findViewById<TextView>(R.id.tv_title)?.setTextColor(primaryTextColor)
            tvFullIp.setTextColor(primaryTextColor)
            tvIsp.setTextColor(primaryTextColor)
            tvAsn.setTextColor(primaryTextColor)
            tvDuration.setTextColor(primaryTextColor)
        }
        if (secondaryTextColor != null) {
            tvLocation.setTextColor(secondaryTextColor)
            view.findViewById<TextView>(R.id.tv_label_ip)?.setTextColor(secondaryTextColor)
            view.findViewById<TextView>(R.id.tv_label_isp)?.setTextColor(secondaryTextColor)
            view.findViewById<TextView>(R.id.tv_label_asn)?.setTextColor(secondaryTextColor)
            view.findViewById<TextView>(R.id.tv_label_duration)?.setTextColor(secondaryTextColor)
        }

        val primaryColor = activity.getColorAttr(R.attr.colorPrimary)
        val primaryStateList = ColorStateList.valueOf(primaryColor)

        btnCopyIp.setTextColor(primaryStateList)
        btnCopyIp.strokeColor = primaryStateList
        btnCopyIp.iconTint = primaryStateList

        btnRetest.setTextColor(primaryStateList)
        btnRetest.strokeColor = primaryStateList

        btnDismiss.backgroundTintList = primaryStateList
        btnDismiss.setTextColor(Color.WHITE)

        btnCopyIp.setOnClickListener {
            val clipboard = activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val clip = ClipData.newPlainText("IP", info.ip)
            clipboard.setPrimaryClip(clip)
            Toast.makeText(activity, activity.getString(R.string.copy_success), Toast.LENGTH_SHORT).show()
        }

        btnRetest.setOnClickListener {
            dialog.dismiss()
            onRefresh()
        }

        btnDismiss.setOnClickListener {
            dialog.dismiss()
        }

        val generation = LandingIpManager.exitGeneration
        val profile = DataStore.currentProfile
        val riskButton = view.findViewById<MaterialButton>(R.id.btn_ip_risk)
        var riskJob: Job? = null
        riskButton.setOnClickListener {
            riskJob = activity.lifecycleScope.launch {
                riskButton.isEnabled = false
                try {
                    val report = LandingIpManager.queryCurrentRisk(info, generation, profile)
                    if (!dialog.isShowing || generation != LandingIpManager.exitGeneration ||
                        profile != DataStore.currentProfile || !DataStore.serviceState.connected
                    ) return@launch
                    if (report == null) {
                        Toast.makeText(activity, R.string.landing_risk_unavailable, Toast.LENGTH_SHORT).show()
                        return@launch
                    }
                    val accent = Color.parseColor(report.severity.colorHex)
                    fun dp(value: Int) = (value * activity.resources.displayMetrics.density).toInt()
                    val panel = LinearLayout(activity).apply {
                        orientation = LinearLayout.VERTICAL
                        setPadding(dp(24), dp(12), dp(24), dp(16))
                        addView(RiskScoreGaugeView(activity).apply {
                            setScore(report.score, accent, cardBgColor ?: Color.WHITE)
                            importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO
                        }, -1, dp(130))
                        addView(RiskGradientBarView(activity).apply {
                            setScore(report.score, accent)
                            importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO
                        }, -1, dp(28))
                        addView(TextView(activity).apply { text = report.scoreBreakdownNote })
                    }
                    MaterialAlertDialogBuilder(activity)
                        .setTitle(activity.getString(R.string.landing_risk_title, info.ip))
                        .setView(ScrollView(activity).apply { addView(panel) })
                        .setPositiveButton(android.R.string.ok, null)
                        .show()
                } finally {
                    riskButton.isEnabled = true
                }
            }
        }
        dialog.setOnDismissListener { riskJob?.cancel() }

        dialog.show()
        dialog.window?.let { window ->
            WindowInsetsPolicy.configureWindow(window, lightSystemBars = !isNight)
            WindowInsetsPolicy.applySafeAreaPadding(view, includeTop = false)
        }
    }
}
