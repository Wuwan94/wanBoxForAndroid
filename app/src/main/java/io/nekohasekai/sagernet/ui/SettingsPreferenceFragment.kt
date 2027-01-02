// @author 雾晚
package io.nekohasekai.sagernet.ui

import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.View
import android.widget.EditText
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.DrawableCompat
import androidx.core.graphics.ColorUtils
import androidx.preference.*
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.nekohasekai.sagernet.bg.AutoStartSettings
import io.nekohasekai.sagernet.bg.AutoStartSync
import io.nekohasekai.sagernet.bg.AutoStartUiGate
import io.nekohasekai.sagernet.bg.ModuleDiagnostics
import io.nekohasekai.sagernet.bg.RootModuleErrors
import io.nekohasekai.sagernet.bg.NotificationGate
import io.nekohasekai.sagernet.bg.SmartAutoStopNotifications
import io.nekohasekai.sagernet.Key
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.SagerNet
import io.nekohasekai.sagernet.SpeedTestSettings
import io.nekohasekai.sagernet.core.CoreRuntime
import io.nekohasekai.sagernet.fmt.dnsAddressHasUserInfo
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.database.preference.EditTextPreferenceModifiers
import io.nekohasekai.sagernet.database.preference.OnPreferenceDataStoreChangeListener
import io.nekohasekai.sagernet.ktx.*
import io.nekohasekai.sagernet.group.SubscriptionPolicy
import io.nekohasekai.sagernet.utils.AppLocale
import io.nekohasekai.sagernet.utils.Theme
import moe.matsuri.nb4a.ui.*
import android.widget.Toast
import java.io.File
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle

class SettingsPreferenceFragment : PreferenceFragmentCompat(), OnPreferenceDataStoreChangeListener {


    private val notificationPermission = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { granted ->
        val available = granted && SmartAutoStopNotifications.availability(requireContext()) == NotificationGate.AVAILABLE
        setAutoStopEnabled(available)
        if (!available) {
            Toast.makeText(requireContext(), R.string.smart_auto_stop_permission_denied, Toast.LENGTH_LONG).show()
        }
        updateAutoStopPermission()
    }

    private fun setAutoStopEnabled(enabled: Boolean) {
        findPreference<SwitchPreference>(Key.SMART_AUTO_STOP_ENABLED)?.let { preference ->
            // Update the switch before publishing settings, without persisting a second time.
            val wasPersistent = preference.isPersistent
            preference.isPersistent = false
            try {
                preference.isChecked = enabled
            } finally {
                preference.isPersistent = wasPersistent
            }
        }
        if (DataStore.smartAutoStopEnabled != enabled) {
            DataStore.smartAutoStopEnabled = enabled
        }
    }

    // B6（N4）：共享接管开关与 setAutoStopEnabled 同款写法（先改 UI 再落库，避免二次持久化）。
    private fun setSharedInterceptionEnabled(enabled: Boolean) {
        findPreference<SwitchPreference>(Key.SHARED_INTERCEPTION_ENABLED)?.let { preference ->
            val wasPersistent = preference.isPersistent
            preference.isPersistent = false
            try {
                preference.isChecked = enabled
            } finally {
                preference.isPersistent = wasPersistent
            }
        }
        if (DataStore.sharedInterceptionEnabled != enabled) {
            DataStore.sharedInterceptionEnabled = enabled
        }
    }

    private fun sharedConfig(): io.nekohasekai.sagernet.bg.SharedInterceptionConfig =
        io.nekohasekai.sagernet.bg.SharedInterception.parse(DataStore.sharedInterceptionConfig)
            .getOrDefault(io.nekohasekai.sagernet.bg.SharedInterception.defaults())

    private fun saveSharedConfig(cfg: io.nekohasekai.sagernet.bg.SharedInterceptionConfig) {
        DataStore.sharedInterceptionConfig = io.nekohasekai.sagernet.bg.SharedInterception.serialize(
            cfg.copy(
                enabled = DataStore.sharedInterceptionEnabled,
                defaultInterface = DataStore.sharedInterceptionDefaultInterface,
            )
        )
    }

    // B6（N4）：下游接口多选（Root 枚举候选，失败回退本地枚举；loopback 不得入选）。
    private fun showSharedInterfacePicker() {
        lifecycleScope.launch {
            val candidates = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                io.nekohasekai.sagernet.bg.SharedInterception.listCandidateInterfaces()
            }
            val activity = activity
            if (activity == null || activity.isFinishing || activity.isDestroyed) return@launch
            if (candidates.isEmpty()) {
                Toast.makeText(requireContext(), R.string.shared_interception_no_candidate, Toast.LENGTH_LONG).show()
                return@launch
            }
            val current = sharedConfig().interfaces.toSet()
            val checked = candidates.map { it in current }.toBooleanArray()
            val selected = current.toMutableSet()
            MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.shared_interception_interfaces)
                .setMultiChoiceItems(candidates.toTypedArray(), checked) { _, which, isChecked ->
                    if (isChecked) selected.add(candidates[which]) else selected.remove(candidates[which])
                }
                .setPositiveButton(R.string.confirm) { _, _ ->
                    saveSharedConfig(sharedConfig().copy(interfaces = selected.sorted()))
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        }
    }

    // B6（N4）：数据平面二选一；预检失败不得自动切换（此处只保存用户选择）。
    private fun showSharedDataPlanePicker() {
        val options = listOf(
            io.nekohasekai.sagernet.bg.SharedInterceptionConfig.DATA_PLANE_SOCKET_ASSIGN to
                getString(R.string.shared_interception_data_plane_socket_assign),
            io.nekohasekai.sagernet.bg.SharedInterceptionConfig.DATA_PLANE_PACKET_REWRITE to
                getString(R.string.shared_interception_data_plane_packet_rewrite),
        )
        val current = sharedConfig().dataPlane
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.shared_interception_data_plane)
            .setSingleChoiceItems(
                options.map { it.second }.toTypedArray(),
                options.indexOfFirst { it.first == current }.coerceAtLeast(0),
            ) { dialog, which ->
                saveSharedConfig(sharedConfig().copy(dataPlane = options[which].first))
                dialog.dismiss()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun bindSharedTextPreference(key: String, initial: String, onValue: (String) -> Boolean) {
        val preference = findPreference<EditTextPreference>(key) ?: return
        preference.text = initial
        preference.setOnPreferenceChangeListener { _, value ->
            onValue(value as String)
        }
    }

    private fun bindSharedListPreference(
        key: String,
        initial: List<String>,
        onSave: (List<String>) -> Unit,
    ) {
        val preference = findPreference<EditTextPreference>(key) ?: return
        preference.text = initial.joinToString(", ")
        preference.setOnBindEditTextListener {
            it.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            it.setSingleLine(false)
        }
        preference.setOnPreferenceChangeListener { _, value ->
            val values = (value as String).split(",").map { it.trim() }.filter { it.isNotEmpty() }
            // 先校验合并后的完整配置，非法时拒绝保存并提示。
            val merged = when (key) {
                "sharedInterceptionIncludeCidr" -> sharedConfig().copy(includeSourceCidr = values)
                "sharedInterceptionExcludeCidr" -> sharedConfig().copy(excludeSourceCidr = values)
                "sharedInterceptionIncludeMac" -> sharedConfig().copy(includeMacAddress = values)
                "sharedInterceptionExcludeMac" -> sharedConfig().copy(excludeMacAddress = values)
                else -> sharedConfig()
            }
            val error = io.nekohasekai.sagernet.bg.SharedInterception.validate(merged).exceptionOrNull()
            if (error != null) {
                Toast.makeText(
                    requireContext(),
                    getString(R.string.shared_interception_invalid, error.message ?: "invalid"),
                    Toast.LENGTH_LONG,
                ).show()
                false
            } else {
                onSave(values)
                true
            }
        }
    }

    private fun updateAutoStopPermission() {
        val available = SmartAutoStopNotifications.availability(requireContext()) == NotificationGate.AVAILABLE
        if (!available) setAutoStopEnabled(false)
        findPreference<Preference>("smartAutoStopPermission")?.isVisible = !available || DataStore.smartAutoStopEnabled
    }

    private lateinit var globalCustomConfig: EditConfigPreference
    private var moduleAutoStart: SwitchPreference? = null
    private var autoStartDefaultSummary: CharSequence? = null

    /** Phase 1（P1.4）：图标语义着色。默认 onSurfaceVariant；主要入口 primary；
     *  破坏性操作 error；不安全/风险开关 warning。XML 行与动态行都走这里。 */
    private enum class IconTone { NORMAL, EMPHASIS, DESTRUCTIVE, WARNING }

    private fun toneColor(tone: IconTone): Int {
        val context = requireContext()
        return when (tone) {
            IconTone.NORMAL -> MaterialColors.getColor(
                context, com.google.android.material.R.attr.colorOnSurfaceVariant, Color.GRAY
            )
            IconTone.EMPHASIS -> Theme.getPrimaryColor(context)
            IconTone.DESTRUCTIVE -> MaterialColors.getColor(
                context, com.google.android.material.R.attr.colorError, Color.RED
            )
            IconTone.WARNING -> ContextCompat.getColor(context, R.color.wb_warning)
        }
    }

    private fun iconToneOf(key: String?): IconTone = when (key) {
        Key.NETWORK_RULES, "healthCheckMode", "healthCheckFailoverNow" -> IconTone.EMPHASIS
        Key.CLEAR_CACHE, "confirmProfileDelete", "resetSettings", "moduleConfigRollback" -> IconTone.DESTRUCTIVE
        Key.GLOBAL_ALLOW_INSECURE, Key.ALLOW_INSECURE_ON_REQUEST -> IconTone.WARNING
        else -> IconTone.NORMAL
    }

    private fun tintPreferenceIcons(group: PreferenceGroup) {
        for (i in 0 until group.preferenceCount) {
            val pref = group.getPreference(i)
            if (pref is PreferenceGroup) {
                tintPreferenceIcons(pref)
            } else {
                tintIcon(pref, iconToneOf(pref.key))
            }
        }
    }

    private fun tintIcon(pref: Preference, tone: IconTone) {
        val icon = pref.icon ?: return
        val tinted = icon.mutate()
        DrawableCompat.setTint(tinted, toneColor(tone))
        pref.icon = tinted
    }

    /** 动态行（模块状态/诊断/动作）没有 XML 图标，这里按语义补齐并着色。 */
    private fun applyIcon(pref: Preference, resId: Int, tone: IconTone = IconTone.NORMAL) {
        val drawable = AppCompatResources.getDrawable(requireContext(), resId)?.mutate() ?: return
        DrawableCompat.setTint(drawable, toneColor(tone))
        pref.icon = drawable
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        DataStore.configurationStore.registerChangeListener(this)
        listView.layoutManager = FixedLinearLayoutManager(listView)
        setDivider(null)
        setDividerHeight(0)
        listView.clipToPadding = false
        listView.setPadding(0, dp2px(8), 0, dp2px(16))
        observeAutoStart()

        // Phase 3 §P3.2：设置搜索跳转——applySection 与动态行挂载完成后滚动到目标行。
        val requestedKey = arguments?.getString(SettingsFragment.ARG_SCROLL_KEY)
        if (!requestedKey.isNullOrEmpty()) {
            arguments?.remove(SettingsFragment.ARG_SCROLL_KEY)
            view.post { scrollToPreferenceKey(requestedKey) }
        }
    }

    private val highlightHandler = Handler(Looper.getMainLooper())
    private var highlightRunnable: Runnable? = null
    private var highlightView: View? = null
    private var highlightPreviousForeground: Drawable? = null

    /**
     * 批 C-2：折叠组祖先先展开，再滚动并给目标行 1.8 秒圆角描边提示。
     * 只做一次性视觉提示，不改变任何持久状态；绝不调用 performClick()/触发 onPreferenceClick。
     */
    private fun scrollToPreferenceKey(key: String) {
        val preference = findPreference<Preference>(key) ?: return
        var parent = preference.parent
        while (parent != null) {
            if (parent is ExpandablePreferenceCategory && !parent.isExpanded) parent.setExpanded(true)
            parent = parent.parent
        }
        listView.post {
            val position = (listView.adapter as? PreferenceGroupAdapter)
                ?.getPreferenceAdapterPosition(key) ?: return@post
            if (position < 0) return@post
            val manager = listView.layoutManager as? LinearLayoutManager
            // 目标行当前已在可视区时不滚动，避免不必要跳动。
            val existing = listView.findViewHolderForAdapterPosition(position)?.itemView
            val visible = existing != null && existing.isShown &&
                existing.top >= listView.paddingTop &&
                existing.bottom <= listView.height - listView.paddingBottom
            if (!visible) {
                if (position <= 2 || manager == null) {
                    listView.scrollToPosition(position)
                } else {
                    // 42dp 顶部留白，让描边与上方分组标题同时可见。
                    manager.scrollToPositionWithOffset(position, dp2px(42))
                }
            }
            var attempts = 0
            fun attachHighlight() {
                val holder = listView.findViewHolderForAdapterPosition(position)
                if (holder != null) {
                    showRowHighlight(holder.itemView)
                } else if (attempts++ < 3) {
                    // 滚动后的 layout 尚未完成时再等一次 post。
                    listView.post { attachHighlight() }
                }
            }
            listView.post { attachHighlight() }
        }
    }

    /** 1.8 秒圆角描边：不改 itemView.background（保留 ripple/卡片底），用 foreground 叠加后恢复原值。 */
    private fun showRowHighlight(itemView: View) {
        clearRowHighlight()
        val primary = MaterialColors.getColor(
            listView, com.google.android.material.R.attr.colorPrimary, Color.TRANSPARENT,
        )
        val density = resources.displayMetrics.density
        val outline = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 12f * density
            setColor(ColorUtils.setAlphaComponent(primary, 0x22))
            setStroke((2f * density).toInt().coerceAtLeast(1), ColorUtils.setAlphaComponent(primary, 0xA6))
        }
        highlightView = itemView
        highlightPreviousForeground = itemView.foreground
        itemView.foreground = outline
        val runnable = Runnable {
            if (highlightView === itemView) clearRowHighlight()
        }
        highlightRunnable = runnable
        highlightHandler.postDelayed(runnable, HIGHLIGHT_DURATION_MS)
    }

    private fun clearRowHighlight() {
        highlightRunnable?.let { highlightHandler.removeCallbacks(it) }
        highlightRunnable = null
        highlightView?.let { view -> view.foreground = highlightPreviousForeground }
        highlightView = null
        highlightPreviousForeground = null
    }

    override fun onDestroyView() {
        clearRowHighlight()
        DataStore.configurationStore.unregisterChangeListener(this)
        super.onDestroyView()
    }

    override fun onPreferenceDataStoreChanged(store: PreferenceDataStore, key: String) {
        if (key == Key.MTU && DataStore.serviceState.started) {
            // The persisted MTU needs a new module snapshot, without recreating MainActivity.
            SagerNet.reloadService()
        }
        // B6（N3/N4）：统一按网络规则表与共享接管配置变更后重载（失败弹可读错误）。
        // 通知门禁复核只属于按网络规则开关；共享配置变更不得误关规则开关。
        if (key == Key.SMART_AUTO_STOP_ENABLED || key == Key.NETWORK_RULES) {
            updateAutoStopPermission()
        }
        if (key == Key.SMART_AUTO_STOP_ENABLED || key == Key.NETWORK_RULES ||
            key == Key.SHARED_INTERCEPTION_ENABLED || key == Key.SHARED_INTERCEPTION_CONFIG ||
            key == Key.SHARED_INTERCEPTION_DEFAULT_INTERFACE
        ) {
            SagerNet.reloadService { error ->
                // P2-13: the alert targets the activity, which may outlive this fragment (app scope).
                SagerNet.application.applicationScope.launch(Dispatchers.Main.immediate) {
                    val activity = activity
                    if (activity != null && !activity.isFinishing && !activity.isDestroyed) {
                        activity.alert(io.nekohasekai.sagernet.bg.SmartAutoStopApplyErrors.message(activity, error)).tryToShow()
                    }
                }
            }
        }
        if (key == Key.PROFILE_CARD_STYLE) {
            lifecycleScope.launch(Dispatchers.Main.immediate) {
                listView?.adapter?.notifyDataSetChanged()
            }
        }
        if (key == Key.PERSIST_ACROSS_REBOOT) {
            // 任何来源（开关、备份恢复、旧版本升级）改了持久值，都立刻让
            // BOOT_COMPLETED 接收器跟上，不等下一次服务启动。
            io.nekohasekai.sagernet.bg.AutoStartSettings.syncBootReceiver()
        }
    }

    private val reloadListener = Preference.OnPreferenceChangeListener { _, _ ->
        needReload()
        true
    }

    private fun setupSubscriptionConnectionPolicy() {
        val preference = findPreference<Preference>(Key.SUBSCRIPTION_CONNECTION_POLICY) ?: return
        val modes = SubscriptionPolicy.entries
        val labels = modes.map { mode ->
            getString(when (mode) {
                SubscriptionPolicy.ProxyOnly -> R.string.subscription_connection_proxy_only
                SubscriptionPolicy.ProxyThenDirect -> R.string.subscription_connection_proxy_then_direct
                SubscriptionPolicy.DirectOnly -> R.string.subscription_connection_direct_only
            })
        }.toTypedArray()
        fun selected() = SubscriptionPolicy.fromPreference(DataStore.subscriptionConnectionPolicy)
        fun select(mode: SubscriptionPolicy, acknowledged: Boolean) {
            val value = mode.preferenceValue(acknowledged) ?: return
            DataStore.subscriptionConnectionPolicy = value
            preference.summary = labels[modes.indexOf(selected())]
        }
        preference.summary = labels[modes.indexOf(selected())]
        preference.setOnPreferenceClickListener {
            MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.subscription_connection_policy)
                .setSingleChoiceItems(labels, modes.indexOf(selected())) { dialog, index ->
                    dialog.dismiss()
                    val mode = modes[index]
                    if (mode.requiresDirectConsent) {
                        MaterialAlertDialogBuilder(requireContext())
                            .setTitle(labels[index])
                            .setMessage(R.string.subscription_connection_real_ip_warning)
                            .setNegativeButton(android.R.string.cancel, null)
                            .setPositiveButton(R.string.subscription_connection_allow_direct) { _, _ -> select(mode, true) }
                            .show()
                    } else {
                        select(mode, false)
                    }
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
            true
        }
    }

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        preferenceManager.preferenceDataStore = DataStore.configurationStore
        DataStore.initGlobal()
        addPreferencesFromResource(R.xml.global_preferences)

        tintPreferenceIcons(preferenceScreen)

        setupSubscriptionConnectionPolicy()

        val nightTheme = findPreference<SimpleMenuPreference>(Key.NIGHT_THEME)!!
        nightTheme.setOnPreferenceChangeListener { _, newTheme ->
            Theme.currentNightMode = (newTheme as String).toInt()
            Theme.applyNightTheme()
            true
        }
        val appLanguage = findPreference<SimpleMenuPreference>(Key.APP_LANGUAGE)!!
        appLanguage.setOnPreferenceChangeListener { _, newValue ->
            AppLocale.apply(newValue as String)
            true
        }
        val mixedPort = findPreference<EditTextPreference>(Key.MIXED_PORT)!!
        val disableMixedInbound = findPreference<SwitchPreference>(Key.DISABLE_MIXED_INBOUND)!!
        val mixedAuthConfig = findPreference<Preference>(Key.MIXED_AUTH_CONFIG)!!
        val dnsHosts = findPreference<EditTextPreference>(Key.DNS_HOSTS)!!
        val strictRoute = findPreference<SwitchPreference>(Key.STRICT_ROUTE)!!
        val speedTestMode = findPreference<SimpleMenuPreference>(Key.SPEED_TEST_MODE)!!
        val speedTestTimeout = findPreference<EditTextPreference>(Key.SPEED_TEST_TIMEOUT_MS)!!
        val simpleDownloadURL = findPreference<EditTextPreference>(Key.SIMPLE_DOWNLOAD_URL)!!
        // B6（N3）：首次打开设置页时把 F1 旧规则迁移进统一规则表（失败保留原数据）。
        io.nekohasekai.sagernet.bg.NetworkRules.migrateIfNeeded()
        // B6（N3）：统一规则表入口（取代 F1 独立规则编辑框）；单规则表、单开关。
        findPreference<Preference>("networkRules")?.setOnPreferenceClickListener {
            startActivity(Intent(requireContext(), NetworkRulesActivity::class.java))
            true
        }
        findPreference<SwitchPreference>(Key.SHARED_INTERCEPTION_ENABLED)?.setOnPreferenceChangeListener { _, enabled ->
            if (enabled == true) {
                // 开启前先跑 eBPF 能力预检预览；未通过不开启、不切换数据平面。
                // 预检跑不通（如无 Root）时放行，由 Root apply 门禁兜底。
                lifecycleScope.launch {
                    val missing = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        io.nekohasekai.sagernet.bg.SharedInterception.preflight(sharedConfig().dataPlane)
                    }
                    val activity = activity
                    if (activity == null || activity.isFinishing || activity.isDestroyed) return@launch
                    if (missing != null && missing.isNotEmpty()) {
                        Toast.makeText(
                            requireContext(),
                            getString(R.string.shared_interception_preflight_failed, missing.joinToString(", ")),
                            Toast.LENGTH_LONG,
                        ).show()
                        setSharedInterceptionEnabled(false)
                    } else {
                        setSharedInterceptionEnabled(true)
                    }
                }
                return@setOnPreferenceChangeListener false
            }
            true
        }
        findPreference<Preference>("sharedInterceptionInterfaces")?.setOnPreferenceClickListener {
            showSharedInterfacePicker()
            true
        }
        findPreference<Preference>("sharedInterceptionDataPlane")?.setOnPreferenceClickListener {
            showSharedDataPlanePicker()
            true
        }
        // B6（N4）：UDP 超时与源筛选均为非持久化编辑框，值写入共享配置 JSON。
        bindSharedTextPreference("sharedInterceptionUdpTimeout", sharedConfig().udpTimeoutSeconds.toString()) { value ->
            val seconds = value.trim().toLongOrNull()
            if (seconds == null || seconds < io.nekohasekai.sagernet.bg.SharedInterceptionConfig.MIN_UDP_TIMEOUT_SECONDS) {
                Toast.makeText(
                    requireContext(),
                    getString(R.string.shared_interception_invalid, "shared_udp_timeout_invalid"),
                    Toast.LENGTH_LONG,
                ).show()
                false
            } else {
                saveSharedConfig(sharedConfig().copy(udpTimeoutSeconds = seconds))
                true
            }
        }
        bindSharedListPreference("sharedInterceptionIncludeCidr", sharedConfig().includeSourceCidr) { values ->
            saveSharedConfig(sharedConfig().copy(includeSourceCidr = values))
        }
        bindSharedListPreference("sharedInterceptionExcludeCidr", sharedConfig().excludeSourceCidr) { values ->
            saveSharedConfig(sharedConfig().copy(excludeSourceCidr = values))
        }
        bindSharedListPreference("sharedInterceptionIncludeMac", sharedConfig().includeMacAddress) { values ->
            saveSharedConfig(sharedConfig().copy(includeMacAddress = values))
        }
        bindSharedListPreference("sharedInterceptionExcludeMac", sharedConfig().excludeMacAddress) { values ->
            saveSharedConfig(sharedConfig().copy(excludeMacAddress = values))
        }
        findPreference<SwitchPreference>(Key.SMART_AUTO_STOP_ENABLED)?.setOnPreferenceChangeListener { _, enabled ->
            if (enabled == true) {
                when (SmartAutoStopNotifications.availability(requireContext())) {
                    NotificationGate.REQUEST_PERMISSION -> {
                        notificationPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                        return@setOnPreferenceChangeListener false
                    }
                    NotificationGate.OPEN_SETTINGS -> {
                        setAutoStopEnabled(false)
                        updateAutoStopPermission()
                        Toast.makeText(requireContext(), R.string.smart_auto_stop_permission_denied, Toast.LENGTH_LONG).show()
                        return@setOnPreferenceChangeListener false
                    }
                    NotificationGate.AVAILABLE -> Unit
                }
            }
            true
        }
        findPreference<Preference>("smartAutoStopPermission")?.setOnPreferenceClickListener {
            startActivity(SmartAutoStopNotifications.settingsIntent(requireContext()))
            true
        }
        val ipv6Mode = findPreference<Preference>(Key.IPV6_MODE)!!
        val trafficSniffing = findPreference<Preference>(Key.TRAFFIC_SNIFFING)!!
        val blockQuic = findPreference<SwitchPreference>(Key.BLOCK_QUIC)!!

        val bypassLan = findPreference<SwitchPreference>(Key.BYPASS_LAN)!!
        val bypassLanInCore = findPreference<SwitchPreference>(Key.BYPASS_LAN_IN_CORE)!!

        val remoteDns = findPreference<EditTextPreference>(Key.REMOTE_DNS)!!
        val directDns = findPreference<EditTextPreference>(Key.DIRECT_DNS)!!
        val enableDnsRouting = findPreference<SwitchPreference>(Key.ENABLE_DNS_ROUTING)!!
        val enableFakeDns = findPreference<SwitchPreference>(Key.ENABLE_FAKEDNS)!!

        val enableTLSFragment = findPreference<SwitchPreference>(Key.ENABLE_TLS_FRAGMENT)!!

        val logLevel = findPreference<LongClickListPreference>(Key.LOG_LEVEL)!!
        val mtu = findPreference<MTUPreference>(Key.MTU)!!
        globalCustomConfig = findPreference(Key.GLOBAL_CUSTOM_CONFIG)!!
        globalCustomConfig.useConfigStore(Key.GLOBAL_CUSTOM_CONFIG)

        logLevel.dialogLayoutResource = R.layout.layout_loglevel_help
        logLevel.setOnPreferenceChangeListener { _, _ ->
            needRestart()
            true
        }
        // remove(D16): 长按设置日志缓冲 logBufSize 已删除（仅内嵌核心生效，瘦管理器无效；键保留不读写）

        mixedPort.setOnBindEditTextListener(EditTextPreferenceModifiers.Port)
        dnsHosts.setOnBindEditTextListener(EditTextPreferenceModifiers.Hosts)
        dnsHosts.summaryProvider = ListSummaryProvider(maxLines = 1)

        findPreference<EditTextPreference>(Key.UDP_PROBE_SERVER)?.setOnPreferenceChangeListener { _, value ->
            val endpoint = (value as String).trim()
            if (endpoint.isNotEmpty() && io.nekohasekai.sagernet.fmt.normalizeUdpProbeServer(endpoint) == null) {
                Toast.makeText(requireContext(), R.string.udp_probe_server_invalid, Toast.LENGTH_SHORT).show()
                false
            } else true
        }
        speedTestMode.setOnPreferenceChangeListener { _, newValue ->
            SpeedTestSettings.isValidMode(newValue.toString())
        }
        speedTestTimeout.setOnBindEditTextListener(EditTextPreferenceModifiers.Number)
        speedTestTimeout.setOnPreferenceChangeListener { _, newValue ->
            val valid = SpeedTestSettings.isValidTimeout(newValue.toString())
            if (!valid) {
                Toast.makeText(requireContext(), R.string.speed_test_timeout_invalid, Toast.LENGTH_SHORT).show()
            }
            valid
        }
        simpleDownloadURL.setOnBindEditTextListener { editText ->
            editText.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            editText.setSingleLine()
        }
        simpleDownloadURL.setOnPreferenceChangeListener { preference, newValue ->
            val value = newValue.toString().trim()
            val valid = SpeedTestSettings.isValidHttpUrl(value)
            if (!valid) {
                Toast.makeText(requireContext(), R.string.speed_test_url_invalid, Toast.LENGTH_SHORT).show()
            } else if (value != newValue) {
                (preference as EditTextPreference).text = value
                return@setOnPreferenceChangeListener false
            }
            valid
        }



        // preview.17: TUN 实现固定为 Sing-Tun，不再提供选择入口
        val resolveDestination = findPreference<SwitchPreference>(Key.RESOLVE_DESTINATION)!!

        val rulesProvider = findPreference<SimpleMenuPreference>(Key.RULES_PROVIDER)!!
        // @author 雾晚：自定义规则库地址只在“自定义”来源（4）下显示
        fun updateRulesUrlVisibility(provider: Int = DataStore.rulesProvider) {
            findPreference<Preference>(Key.RULES_GEOSITE_URL)?.isVisible = provider == 4
            findPreference<Preference>(Key.RULES_GEOIP_URL)?.isVisible = provider == 4
        }
        rulesProvider.setOnPreferenceChangeListener { _, newValue ->
            updateRulesUrlVisibility((newValue as String).toInt())
            true
        }

        // 禁用混合入站时代理端口及身份验证设置项变灰。
        fun updateMixedPortState(disabled: Boolean = DataStore.disableMixedInbound) {
            mixedPort.isEnabled = !disabled
            mixedAuthConfig.isEnabled = !disabled
            if (disabled) {
                mixedPort.summaryProvider = null
                mixedPort.summary = getString(R.string.mixed_inbound_disabled)
            } else {
                mixedPort.summaryProvider = EditTextPreference.SimpleSummaryProvider.getInstance()
            }
        }
        updateMixedPortState()
        disableMixedInbound.setOnPreferenceChangeListener { _, newValue ->
            val disabled = newValue as Boolean
            updateMixedPortState(disabled)
            needReload()
            true
        }
        // 配置身份验证：弹窗编辑混合入站用户名/密码，两项均留空则不启用认证
        fun updateMixedAuthSummary() {
            mixedAuthConfig.summary = DataStore.mixedUsername.takeIf { it.isNotBlank() }
                ?.let { getString(R.string.mixed_auth_enabled_sum, it) }
                ?: getString(R.string.mixed_auth_no_auth)
        }
        updateMixedAuthSummary()
        mixedAuthConfig.setOnPreferenceClickListener {
            val view = layoutInflater.inflate(R.layout.layout_mixed_auth_dialog, null)
            val usernameEdit = view.findViewById<EditText>(R.id.mixed_username_edit)
            val passwordEdit = view.findViewById<EditText>(R.id.mixed_password_edit)
            usernameEdit.setText(DataStore.mixedUsername)
            passwordEdit.setText(DataStore.mixedPassword)
            MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.mixed_auth_config)
                .setView(view)
                .setPositiveButton(android.R.string.ok) { _, _ ->
                    DataStore.mixedUsername = usernameEdit.text.toString().trim()
                    DataStore.mixedPassword = passwordEdit.text.toString()
                    updateMixedAuthSummary()
                    needReload()
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
            true
        }

        mixedPort.onPreferenceChangeListener = reloadListener
        dnsHosts.onPreferenceChangeListener = reloadListener
        strictRoute.onPreferenceChangeListener = reloadListener
        trafficSniffing.onPreferenceChangeListener = reloadListener
        blockQuic.onPreferenceChangeListener = reloadListener
        bypassLan.onPreferenceChangeListener = reloadListener
        bypassLanInCore.onPreferenceChangeListener = reloadListener
        mtu.setOnPreferenceChangeListener { _, newValue ->
            newValue.toString().toIntOrNull()?.let { it in 1000..10000 } == true
        }

        val dualNetworkAcceleration = findPreference<SwitchPreference>(Key.DUAL_NETWORK_ACCELERATION)!!
        dualNetworkAcceleration.onPreferenceChangeListener = reloadListener
        findPreference<SwitchPreference>(Key.CONCURRENT_DIAL)?.onPreferenceChangeListener = reloadListener
        findPreference<SwitchPreference>(Key.AUTO_SELECT_LOWEST_LATENCY)?.onPreferenceChangeListener = reloadListener

        enableFakeDns.onPreferenceChangeListener = reloadListener
        fun containsPlainHttpDns(value: Any?): Boolean = value?.toString().orEmpty().lineSequence()
            .any { it.trim().startsWith("http://", ignoreCase = true) }
        // 复审 P2：带 user:password@ 的 DNS 地址内核无法发送认证，生成配置时会失败关闭；输入时先拦下。
        fun containsDnsCredentials(value: Any?): Boolean = value?.toString().orEmpty().lineSequence()
            .any { dnsAddressHasUserInfo(it) }
        if (containsPlainHttpDns(remoteDns.text) || containsPlainHttpDns(directDns.text)) {
            Toast.makeText(requireContext(), R.string.remote_dns_https_required, Toast.LENGTH_LONG).show()
        }
        if (containsDnsCredentials(remoteDns.text) || containsDnsCredentials(directDns.text)) {
            Toast.makeText(requireContext(), R.string.dns_credentials_unsupported, Toast.LENGTH_LONG).show()
        }
        remoteDns.setOnPreferenceChangeListener { _, newValue ->
            if (containsPlainHttpDns(newValue)) {
                Toast.makeText(requireContext(), R.string.remote_dns_https_required, Toast.LENGTH_LONG).show()
                false
            } else if (containsDnsCredentials(newValue)) {
                Toast.makeText(requireContext(), R.string.dns_credentials_unsupported, Toast.LENGTH_LONG).show()
                false
            } else {
                reloadListener.onPreferenceChange(remoteDns, newValue)
            }
        }
        directDns.setOnPreferenceChangeListener { _, newValue ->
            if (containsPlainHttpDns(newValue)) {
                Toast.makeText(requireContext(), R.string.remote_dns_https_required, Toast.LENGTH_LONG).show()
                false
            } else if (containsDnsCredentials(newValue)) {
                Toast.makeText(requireContext(), R.string.dns_credentials_unsupported, Toast.LENGTH_LONG).show()
                false
            } else {
                reloadListener.onPreferenceChange(directDns, newValue)
            }
        }
        enableDnsRouting.onPreferenceChangeListener = reloadListener

        ipv6Mode.onPreferenceChangeListener = reloadListener

        resolveDestination.onPreferenceChangeListener = reloadListener
        // preview.17: TUN 实现固定为 Sing-Tun，移除选择器
        // Root-inapplicable controls are absent from XML; their historical
        // persisted keys remain available to backup/restore without mutation.
        enableTLSFragment.onPreferenceChangeListener = reloadListener

        // 恢复默认设置功能
        val resetSettings = findPreference<Preference>("resetSettings")!!
        // Phase 2 §4.4：破坏性操作整行用 error 语义（图标着色仍在 tintPreferenceIcons）。
        resetSettings.layoutResource = R.layout.preference_wanbox_row_destructive
        resetSettings.setOnPreferenceClickListener {
            MaterialAlertDialogBuilder(requireContext()).apply {
                setTitle(R.string.confirm)
                setMessage(R.string.reset_settings_message)
                setNegativeButton(R.string.no, null)
                setPositiveButton(R.string.yes) { _, _ ->
                    DataStore.configurationStore.reset()
                    triggerFullRestart(requireContext())
                }
            }.show()
            true
        }

        // 清理缓存功能
        val clearCache = findPreference<Preference>(Key.CLEAR_CACHE)!!
        clearCache.setOnPreferenceClickListener {
            MaterialAlertDialogBuilder(requireContext()).apply {
                setTitle(R.string.clear_cache)
                setMessage(R.string.clear_cache_confirm)
                setPositiveButton(android.R.string.ok) { _, _ ->
                    clearAppCache()
                }
                setNegativeButton(android.R.string.cancel, null)
            }.show()
            true
        }

        // 局域网共享
        val lanSharingPref = findPreference<Preference>("lanSharing")

        fun getLocalIps(): String {
            val ips = runCatching {
                java.net.NetworkInterface.getNetworkInterfaces()?.toList()
                    ?.filter { !it.isLoopback && it.isUp }
                    ?.flatMap { it.inetAddresses.toList() }
                    ?.filter { !it.isLoopbackAddress && it is java.net.Inet4Address }
                    ?.mapNotNull { it.hostAddress }
                    ?.distinct()
            }.getOrNull() ?: emptyList()
            return when {
                ips.isEmpty() -> "192.168.43.1"
                ips.any { it.startsWith("192.168.43.") } -> ips.first { it.startsWith("192.168.43.") }
                else -> ips.joinToString(" / ")
            }
        }

        fun updateLanSharingSummary() {
            val enabled = DataStore.allowAccess
            if (enabled) {
                val localIp = getLocalIps()
                val port = DataStore.mixedPort
                lanSharingPref?.summary = getString(R.string.lan_sharing_enabled_sum, localIp, port)
            } else {
                lanSharingPref?.summary = getString(R.string.lan_sharing_disabled_sum)
            }
        }
        updateLanSharingSummary()

        lanSharingPref?.setOnPreferenceClickListener {
            startActivity(Intent(requireContext(), LanSharingActivity::class.java))
            true
        }
        // Keep the original bindings; the explicit ownership table only moves the controls.
        val section = SettingsSections.resolve(arguments?.getString("section"))
        applySection(section)
        updateRulesUrlVisibility()
        if (section == "appearance") {
            val colors = ColorPickerPreference(requireContext()).apply {
                key = "minimalThemePicker"
                title = getString(R.string.theme)
                order = -1
                applyIcon(this, R.drawable.ic_minimal_brush)
                setOnPreferenceChangeListener { _, value ->
                    val selection = value as ColorPickerPreference.Selection
                    selection.customColor?.let { DataStore.customThemeColor = it }
                    DataStore.appTheme = selection.themeId
                    Theme.applyNightTheme()
                    requireActivity().recreate()
                    true
                }
            }
            preferenceScreen.addPreference(colors)
        }
        if (section == "connection") bindAutoStartPreference()
        if (section == "core") addCoreSection()
    }

    /** Phase 2 §4.3：core 页三组动态行（模块状态与诊断 / 健康检查 / 模块操作），order 10000/20000/30000 段。
     *  静态 key 归 connection/dns/network 等页，这里只挂动态行；slim 与 full 两种构建都显示。 */
    private fun addCoreSection() {
        val ctx = requireContext()
        val statusCategory = PreferenceCategory(ctx).apply {
            key = "categoryCoreStatus"
            setTitle(R.string.core_module_status)
            order = 10000
            isIconSpaceReserved = false
        }.also { preferenceScreen.addPreference(it) }
        val healthCategory = PreferenceCategory(ctx).apply {
            key = "categoryCoreHealth"
            setTitle(R.string.health_check_title)
            order = 20000
            isIconSpaceReserved = false
        }.also { preferenceScreen.addPreference(it) }
        val actionsCategory = PreferenceCategory(ctx).apply {
            key = "categoryCoreActions"
            setTitle(R.string.core_module_actions)
            order = 30000
            isIconSpaceReserved = false
        }.also { preferenceScreen.addPreference(it) }

        // v3.0.15: module status row follows hot updates live — the
        // versionCode comes from RootModuleClient.moduleVersionFlow,
        // which jumps when a no-reboot switch commits.
        val moduleStatus = Preference(ctx).apply {
            key = "hotUpdateModuleStatus"
            setTitle(R.string.core_module_status)
            summary = "—"
            order = 10010
            isSelectable = false
            applyIcon(this, R.drawable.ic_minimal_memory)
        }
        statusCategory.addPreference(moduleStatus)
        val diagnosticPreferences = mutableListOf<Preference>()
        fun renderDiagnostics(status: io.nekohasekai.sagernet.bg.RootModuleClient.Status) {
            diagnosticPreferences.forEach { statusCategory.removePreference(it) }
            diagnosticPreferences.clear()
            val dateFormat = java.text.DateFormat.getDateTimeInstance()
            ModuleDiagnostics.format(status).forEachIndexed { index, line ->
                val label = when (line.kind) {
                    ModuleDiagnostics.Kind.HEALTH -> R.string.module_diagnostics_health
                    ModuleDiagnostics.Kind.EXIT_REASON -> R.string.module_diagnostics_exit_reason
                    ModuleDiagnostics.Kind.EXIT_CODE -> R.string.module_diagnostics_exit_code
                    ModuleDiagnostics.Kind.EXIT_TIME -> R.string.module_diagnostics_exit_time
                    ModuleDiagnostics.Kind.RETRY_COUNT -> R.string.module_diagnostics_retry_count
                    ModuleDiagnostics.Kind.EVENT -> R.string.module_diagnostics_event
                }
                val time = if (line.epochSeconds > 0L) {
                    // Clamp malformed timestamps before converting protocol seconds to milliseconds.
                    dateFormat.format(java.util.Date(line.epochSeconds.coerceAtMost(Long.MAX_VALUE / 1000) * 1000))
                } else ""
                val preference = Preference(ctx).apply {
                    key = "moduleDiagnostic$index"
                    setTitle(label)
                    summary = listOf(time, line.value).filter { it.isNotEmpty() }.joinToString(" · ")
                    order = 10020 + index
                    isSelectable = false
                    isPersistent = false
                    applyIcon(this, R.drawable.ic_minimal_info)
                }
                diagnosticPreferences += preference
                statusCategory.addPreference(preference)
            }
        }
        var stateText = "—"
        fun renderModuleStatus() {
            val code = io.nekohasekai.sagernet.bg.RootModuleClient.moduleVersionFlow.value
            moduleStatus.summary = if (code > 0) {
                "$stateText · ${getString(R.string.module_version_code, code)}"
            } else stateText
        }
        lifecycleScope.launch {
            stateText = try {
                val module = io.nekohasekai.sagernet.bg.RootModuleClient.call("status")
                renderDiagnostics(module)
                getString(if (module.connected) R.string.service_state_connected else R.string.service_state_idle)
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
              catch (e: Exception) { io.nekohasekai.sagernet.bg.RootModuleErrors.message(requireContext(), e) }
            renderModuleStatus()
        }
        lifecycleScope.launch {
            io.nekohasekai.sagernet.bg.RootModuleClient.moduleVersionFlow.collect {
                renderModuleStatus()
                try {
                    renderDiagnostics(io.nekohasekai.sagernet.bg.RootModuleClient.callFreshStatus())
                } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                  catch (_: Exception) { /* Keep the last successful diagnostics on status failure. */ }
            }
        }
        addHealthCheckPreferences(healthCategory)
        addModuleActionPreferences(actionsCategory)
        // B5（N2）：脱敏诊断包一键导出。目标为系统 Download 目录，
        // 导出前用 design.md §10 原句确认残留风险。
        val exportDiagnostics = Preference(ctx).apply {
            key = "exportDiagnostics"
            title = getString(R.string.export_diagnostics)
            order = 30030
            isSelectable = true
            isPersistent = false
            applyIcon(this, R.drawable.ic_minimal_download)
        }
        exportDiagnostics.setOnPreferenceClickListener {
            MaterialAlertDialogBuilder(requireContext()).apply {
                setTitle(R.string.export_diagnostics)
                setMessage(R.string.export_diagnostics_confirm)
                setNegativeButton(android.R.string.cancel, null)
                setPositiveButton(R.string.export_diagnostics) { _, _ ->
                    exportDiagnosticsPackage()
                }
            }.show()
            true
        }
        actionsCategory.addPreference(exportDiagnostics)
    }
    // B5（N2）：导出脱敏诊断包到系统 Download 目录，成功/失败均以 Toast 反馈。
    private fun exportDiagnosticsPackage() {
        val context = requireContext()
        lifecycleScope.launch {
            val file = io.nekohasekai.sagernet.bg.DiagnosticsExport.destinationFile(
                io.nekohasekai.sagernet.bg.DiagnosticsExport.defaultDownloadDir(),
                java.time.OffsetDateTime.now(),
            )
            try {
                io.nekohasekai.sagernet.bg.RootModuleClient.exportDiagnostics(
                    file.absolutePath,
                    io.nekohasekai.sagernet.bg.DiagnosticsVersions(
                        appVersion = io.nekohasekai.sagernet.BuildConfig.VERSION_NAME,
                        appVersionCode = io.nekohasekai.sagernet.BuildConfig.VERSION_CODE_RAW,
                        previewVersion = io.nekohasekai.sagernet.BuildConfig.PRE_VERSION_NAME,
                        previewVersionCode = io.nekohasekai.sagernet.BuildConfig.PRE_VERSION_CODE_RAW,
                        singBoxVersion = io.nekohasekai.sagernet.BuildConfig.SINGBOX_VERSION,
                    ),
                )
                io.nekohasekai.sagernet.bg.DiagnosticsExport.scanFile(context, file)
                val size = android.text.format.Formatter.formatFileSize(context, file.length())
                Toast.makeText(
                    context,
                    context.getString(R.string.export_diagnostics_success, file.absolutePath, size),
                    Toast.LENGTH_LONG,
                ).show()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                // 复审 #6：稳定码 + 模块给出的底层原因一并进日志，供应用日志/诊断排查。
                io.nekohasekai.sagernet.ktx.Logs.w("diagnostics export failed: ${e.message}")
                val reason = io.nekohasekai.sagernet.bg.RootModuleErrors.message(context, e)
                Toast.makeText(
                    context,
                    context.getString(R.string.export_diagnostics_failed, reason),
                    Toast.LENGTH_LONG,
                ).show()
            }
        }
    }

    /** phase2: node health check policy (module side reads files/health_check.json) + one-tap failover. */
    private fun addHealthCheckPreferences(parent: PreferenceGroup) {
        val ctx = requireContext()
        val modes = arrayOf("notify", "auto", "off")
        val summaries = arrayOf(R.string.health_check_summary_notify, R.string.health_check_summary_auto, R.string.health_check_summary_off)
        fun summaryOf(mode: String) = getString(summaries[modes.indexOf(mode).coerceAtLeast(0)]) + "\n" + getString(R.string.health_check_apply_hint)
        val list = androidx.preference.ListPreference(ctx).apply {
            key = "healthCheckMode"
            setTitle(R.string.health_check_title)
            applyIcon(this, R.drawable.ic_line_heart, IconTone.EMPHASIS)
            entries = summaries.map { getString(it).substringBefore('：').substringBefore(':') }.toTypedArray()
            entryValues = modes
            setDefaultValue("notify")
            value = DataStore.healthCheckMode.takeIf { it in modes } ?: "notify"
            summary = summaryOf(value)
            order = 20010
            setOnPreferenceChangeListener { pref, newValue ->
                pref.summary = summaryOf(newValue as String)
                needReload()
                true
            }
        }
        parent.addPreference(list)
        parent.addPreference(Preference(ctx).apply {
            key = "healthCheckFailoverNow"
            setTitle(R.string.home_failover)
            applyIcon(this, R.drawable.ic_line_swap, IconTone.EMPHASIS)
            isPersistent = false
            order = 20020
            setOnPreferenceClickListener {
                val activity = requireActivity()
                SagerNet.application.applicationScope.launch(Dispatchers.Default) {
                    val error = try {
                        io.nekohasekai.sagernet.bg.RootModuleClient.call("node failover"); null
                    } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { e }
                    onMainDispatcher {
                        if (activity.isFinishing || activity.isDestroyed) return@onMainDispatcher
                        android.widget.Toast.makeText(activity, if (error == null) activity.getString(R.string.home_failover_done)
                            else io.nekohasekai.sagernet.bg.RootModuleErrors.message(activity, error), android.widget.Toast.LENGTH_LONG).show()
                    }
                }
                true
            }
        })
    }

    private fun observeAutoStart() {
        val preference = moduleAutoStart ?: return
        val owner = viewLifecycleOwner
        owner.lifecycleScope.launch {
            owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                AutoStartSettings.state.collectLatest { state ->
                    fun currentHost(): android.app.Activity? = activity?.takeIf {
                        AutoStartUiGate.accepts(
                            attached = isAdded,
                            hasView = view != null,
                            activityFinishing = it.isFinishing,
                            activityDestroyed = it.isDestroyed,
                            viewStarted = owner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED),
                            emitted = state,
                            current = AutoStartSettings.state.value,
                        )
                    }
                    val host = currentHost() ?: return@collectLatest
                    preference.isChecked = DataStore.persistAcrossReboot
                    if (state is AutoStartSync.State.Pending) {
                        preference.summary = host.getString(R.string.autostart_sync_pending)
                        return@collectLatest
                    }
                    val finished = state as? AutoStartSync.State.Finished
                    if (finished != null) {
                        val failure = finished.outcome as? AutoStartSync.Outcome.Failed
                        if (failure != null) {
                            // 失败必须当场看得见：用户点完开关常常立刻离开这一页，
                            // 只留摘要等于没有反馈。宿主已过 UI 门，页面不在前台就不会弹。
                            Toast.makeText(host, host.getString(R.string.autostart_sync_failed,
                                RootModuleErrors.message(host, failure.code)), Toast.LENGTH_LONG).show()
                        }
                        // 结果只呈现一次：清回 Idle，“当前真相”由下面这轮回读决定。
                        // 否则下次进入设置页会把上一次的失败摘要当成现状。
                        AutoStartSettings.consume(finished.id)
                        return@collectLatest
                    }
                    // 页面返回和下发完成后都刷新；新请求取消旧检查，不让迟到回读覆盖摘要。
                    val result = AutoStartSettings.check()
                    val current = currentHost() ?: return@collectLatest
                    preference.isChecked = DataStore.persistAcrossReboot
                    preference.summary = autoStartDefaultSummary
                    when (result) {
                        is AutoStartSync.Check.Mismatch -> {
                            val label = if (result.moduleValue) R.string.autostart_state_on else R.string.autostart_state_off
                            preference.summary = current.getString(R.string.autostart_sync_mismatch, current.getString(label))
                        }
                        is AutoStartSync.Check.Unavailable -> {
                            preference.summary = current.getString(R.string.autostart_boot_config_broken,
                                RootModuleErrors.message(current, result.code))
                        }
                        null -> Unit
                    }
                }
            }
        }
    }

    /** UI 对齐模块：给模块已有但 App 没入口的动作补按钮——重启核心、
     * 回滚到上一版配置；并给恢复的开机自启 XML 开关补即时下发。
     * 全部走 RootModuleClient 既有命令，不新增模块侧能力。 */
    private fun addModuleActionPreferences(parent: PreferenceGroup) {
        val ctx = requireContext()
        suspend fun report(activity: android.app.Activity, error: Exception?, doneText: String) {
            onMainDispatcher {
                if (activity.isFinishing || activity.isDestroyed) return@onMainDispatcher
                if (error == null && doneText.isEmpty()) return@onMainDispatcher
                android.widget.Toast.makeText(activity, if (error == null) doneText
                    else io.nekohasekai.sagernet.bg.RootModuleErrors.message(activity, error), android.widget.Toast.LENGTH_LONG).show()
            }
        }
        // 重启核心：模块 restart/reload 早已实现且在 App 白名单内，此前零调用方。
        parent.addPreference(Preference(ctx).apply {
            key = "moduleRestartCore"
            setTitle(R.string.restart_core_title)
            applyIcon(this, R.drawable.ic_minimal_refresh)
            isPersistent = false
            order = 30010
            setOnPreferenceClickListener {
                MaterialAlertDialogBuilder(ctx).apply {
                    setTitle(R.string.restart_core_title)
                    setMessage(R.string.restart_core_confirm)
                    setNegativeButton(android.R.string.cancel, null)
                    setPositiveButton(R.string.restart_core_title) { _, _ ->
                        val activity = requireActivity()
                        val doneText = getString(R.string.restart_core_done)
                        SagerNet.application.applicationScope.launch(Dispatchers.Default) {
                            val error = try {
                                io.nekohasekai.sagernet.bg.RootModuleClient.call("restart"); null
                            } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { e }
                            report(activity, error, doneText)
                        }
                    }
                }.show()
                true
            }
        })
        // 配置回滚：模块保留 previous generation 专门供回滚（核心起不来时的
        // 自救通道），此前 App 命令白名单不含 config rollback、UI 也无入口。
        parent.addPreference(Preference(ctx).apply {
            key = "moduleConfigRollback"
            setTitle(R.string.config_rollback_title)
            applyIcon(this, R.drawable.ic_line_undo, IconTone.DESTRUCTIVE)
            isPersistent = false
            order = 30020
            setOnPreferenceClickListener {
                MaterialAlertDialogBuilder(ctx).apply {
                    setTitle(R.string.config_rollback_title)
                    setMessage(R.string.config_rollback_confirm)
                    setNegativeButton(android.R.string.cancel, null)
                    setPositiveButton(R.string.config_rollback_title) { _, _ ->
                        val activity = requireActivity()
                        val doneText = getString(R.string.config_rollback_done)
                        SagerNet.application.applicationScope.launch(Dispatchers.Default) {
                            val error = try {
                                io.nekohasekai.sagernet.bg.RootModuleClient.call("config rollback"); null
                            } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { e }
                            report(activity, error, doneText)
                        }
                    }
                }.show()
                true
            }
        })
    }

    /** Phase 2 §4.3：开机自启（isAutoConnect）已迁到 connection 页，这里补即时下发与回读绑定。 */
    private fun bindAutoStartPreference() {
        findPreference<SwitchPreference>(Key.PERSIST_ACROSS_REBOOT)?.apply {
            moduleAutoStart = this
            autoStartDefaultSummary = summary
            // 只由协调器在回读成功后写入，Preference 不自行落库。
            isPersistent = false
            isChecked = DataStore.persistAcrossReboot
            setOnPreferenceChangeListener { _, _ ->
                AutoStartSettings.toggle()
                false
            }
        }
    }

    private fun collectLeaves(group: PreferenceGroup, out: MutableList<Preference>) {
        for (index in 0 until group.preferenceCount) {
            val preference = group.getPreference(index)
            if (preference is PreferenceGroup) collectLeaves(preference, out) else out.add(preference)
        }
    }

    /** Phase 2 §4.3：按 sectionKeys 重排整页；order 分段 = groupIndex * 1000（标题）+ 10 + keyIndex（叶子）。 */
    private fun applySection(section: String) {
        val leaves = mutableListOf<Preference>().also { collectLeaves(preferenceScreen, it) }
        val byKey = leaves.associateBy { it.key }
        leaves.forEach { it.parent?.removePreference(it) }
        preferenceScreen.removeAll()
        SettingsSections.sectionKeys.getValue(section).forEachIndexed { groupIndex, group ->
            if (group.requiresCore && !CoreRuntime.available) return@forEachIndexed
            val orderBase = groupIndex * 1000
            val parent: PreferenceGroup = when {
                group.collapsedByDefault -> ExpandablePreferenceCategory(requireContext()).apply {
                    // 先收拢默认态再赋 key：setKey() 会按静态 map 恢复上次的展开状态。
                    setExpanded(false)
                    key = group.categoryKey ?: "category_${section}_$groupIndex"
                    group.title?.let { setTitle(it) }
                    order = orderBase
                    isIconSpaceReserved = false
                }.also { preferenceScreen.addPreference(it) }
                group.title != null -> PreferenceCategory(requireContext()).apply {
                    group.title?.let { setTitle(it) }
                    order = orderBase
                    isIconSpaceReserved = false
                }.also { preferenceScreen.addPreference(it) }
                else -> preferenceScreen
            }
            group.keys.forEachIndexed { keyIndex, key ->
                val preference = byKey.getValue(key)
                preference.order = orderBase + 10 + keyIndex
                // 先置可见再挂载：折叠组的 addPreference 会按当前展开态隐藏子项。
                preference.isVisible = true
                parent.addPreference(preference)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        updateAutoStopPermission()

        if (::globalCustomConfig.isInitialized) {
            globalCustomConfig.notifyChanged()
        }
        val lanSharingPref = findPreference<Preference>("lanSharing")
        if (lanSharingPref != null) {
            val enabled = DataStore.allowAccess
            if (enabled) {
                val ips = runCatching {
                    java.net.NetworkInterface.getNetworkInterfaces()?.toList()
                        ?.filter { !it.isLoopback && it.isUp }
                        ?.flatMap { it.inetAddresses.toList() }
                        ?.filter { !it.isLoopbackAddress && it is java.net.Inet4Address }
                        ?.mapNotNull { it.hostAddress }
                        ?.distinct()
                }.getOrNull() ?: emptyList()
                val localIp = when {
                    ips.isEmpty() -> "192.168.43.1"
                    ips.any { it.startsWith("192.168.43.") } -> ips.first { it.startsWith("192.168.43.") }
                    else -> ips.joinToString(" / ")
                }
                lanSharingPref.summary = getString(R.string.lan_sharing_enabled_sum, localIp, DataStore.mixedPort)
            } else {
                lanSharingPref.summary = getString(R.string.lan_sharing_disabled_sum)
            }
        }
    }

    private fun clearAppCache() {
        try {
            val cacheDir = SagerNet.application.cacheDir
            clearDirFiles(cacheDir, skipFiles = setOf("neko.log"))
            
            val parentDir = cacheDir.parentFile
            val relativeCache = File(parentDir, "cache")
            if (relativeCache.exists() && relativeCache.isDirectory) {
                clearDirFiles(relativeCache)
            }
            
            Toast.makeText(requireContext(), R.string.clear_cache_success, Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(requireContext(), getString(R.string.clear_cache_failed, e.message), Toast.LENGTH_SHORT).show()
            e.printStackTrace()
        }
    }

    private fun clearDirFiles(dir: File, skipFiles: Set<String> = emptySet()): Boolean {
        if (dir.isDirectory) {
            val children = dir.list() ?: return true
            
            for (child in children) {
                val childFile = File(dir, child)
                
                if (child == "neko.log") {
                    try {
                        childFile.writeText("")
                        continue
                    } catch (e: Exception) {
                        e.printStackTrace()
                    }
                }
                
                if (child in skipFiles) {
                    continue
                }
                
                if (childFile.isDirectory) {
                    clearDirFiles(childFile, skipFiles)
                } else {
                    childFile.delete()
                }
            }
            
            return true
        }
        return false
    }

    class ListSummaryProvider(
        private val maxLines: Int,
    ) : Preference.SummaryProvider<EditTextPreference> {

        override fun provideSummary(preference: EditTextPreference): CharSequence {
            val lines = preference.text.orEmpty()
                .lineSequence()
                .filter { it.isNotBlank() }
                .toList()
            if (lines.isEmpty()) {
                return preference.context.getString(androidx.preference.R.string.not_set)
            }
            return if (lines.size > maxLines) {
                lines.take(maxLines).joinToString("\n", postfix = "\n...")
            } else {
                lines.joinToString("\n")
            }
        }

    }


    companion object {
        private const val HIGHLIGHT_DURATION_MS = 1800L
    }
}
