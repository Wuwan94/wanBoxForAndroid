// @author 雾晚
package io.nekohasekai.sagernet.ui

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.content.Context
import android.content.BroadcastReceiver
import android.content.Intent
import android.content.IntentFilter
import android.content.res.ColorStateList
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.RemoteException
import android.view.KeyEvent
import android.view.Menu
import android.view.MenuItem
import android.view.View
import androidx.activity.addCallback
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.withStarted
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import androidx.annotation.IdRes
import androidx.core.graphics.ColorUtils
import androidx.preference.PreferenceDataStore
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import io.nekohasekai.sagernet.BuildConfig
import io.nekohasekai.sagernet.Action
import io.nekohasekai.sagernet.GroupType
import io.nekohasekai.sagernet.Key
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.SagerNet
import io.nekohasekai.sagernet.aidl.ISagerNetService
import io.nekohasekai.sagernet.aidl.SpeedDisplayData
import io.nekohasekai.sagernet.aidl.TrafficDataBatch
import io.nekohasekai.sagernet.bg.BaseService
import io.nekohasekai.sagernet.bg.SagerConnection
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.database.GroupManager
import io.nekohasekai.sagernet.database.ProfileManager
import libcore.Libcore
import io.nekohasekai.sagernet.database.ProxyGroup
import io.nekohasekai.sagernet.database.SubscriptionBean
import io.nekohasekai.sagernet.database.preference.OnPreferenceDataStoreChangeListener
import io.nekohasekai.sagernet.databinding.LayoutMainBinding
import io.nekohasekai.sagernet.utils.Theme
import io.nekohasekai.sagernet.utils.LandingIpManager
import io.nekohasekai.sagernet.widget.WindowInsetsPolicy
import io.nekohasekai.sagernet.fmt.AbstractBean
import io.nekohasekai.sagernet.fmt.KryoConverters
import io.nekohasekai.sagernet.fmt.PluginEntry
import io.nekohasekai.sagernet.group.GroupInterfaceAdapter
import io.nekohasekai.sagernet.group.GroupUpdater
import io.nekohasekai.sagernet.ktx.deduplicateProxies
import io.nekohasekai.sagernet.ktx.getColorAttr
import io.nekohasekai.sagernet.ktx.alert
import io.nekohasekai.sagernet.ktx.deduplicateProxies
import io.nekohasekai.sagernet.ktx.isPlay
import io.nekohasekai.sagernet.ktx.deduplicateProxies
import io.nekohasekai.sagernet.ktx.isPreview
import io.nekohasekai.sagernet.ktx.deduplicateProxies
import io.nekohasekai.sagernet.ktx.launchCustomTab
import io.nekohasekai.sagernet.ktx.deduplicateProxies
import io.nekohasekai.sagernet.ktx.onMainDispatcher
import io.nekohasekai.sagernet.ktx.deduplicateProxies
import io.nekohasekai.sagernet.ktx.parseProxies
import io.nekohasekai.sagernet.ktx.deduplicateProxies
import io.nekohasekai.sagernet.ktx.readableMessage
import io.nekohasekai.sagernet.ktx.deduplicateProxies
import io.nekohasekai.sagernet.ui.MessageStore
import io.nekohasekai.sagernet.ktx.deduplicateProxies
import io.nekohasekai.sagernet.ktx.Logs
import moe.matsuri.nb4a.utils.Util

class MainActivity : ThemedActivity(),
    SagerConnection.Callback,
    OnPreferenceDataStoreChangeListener {

    lateinit var binding: LayoutMainBinding
    override val includeBottomInsetInContentRoot = false
    private var currentMainFragment: ToolbarFragment? = null
    private var installerDataJob: Job? = null
    private var installerSelectionReady = false
    private var installerSelectionGeneration = 0L
    private var installerDataDialog: android.app.Dialog? = null

    // preview.18 UI 改造：仪表盘支持与遥测会话
    val telemetrySession = io.nekohasekai.sagernet.bg.TelemetrySession()
    val serviceState: BaseService.State
        get() = telemetrySession.serviceState
    val connectedSince: Long
        get() = telemetrySession.connectedSince
    val lastSpeedStats: SpeedDisplayData?
        get() = telemetrySession.lastSpeedStats
    val lastModuleHealth: SpeedDisplayData?
        get() = telemetrySession.lastHealth

    fun navigateToNodes() {
        // 跳转到节点页（底部导航的节点 tab）
        binding.bottomNav.selectedItemId = R.id.nav_nodes
    }

    private val serviceModeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Action.SERVICE_MODE_CHANGED) connection.rebindIfServiceChanged(this@MainActivity)
            if (intent.action == io.nekohasekai.sagernet.bg.OutboundReferenceWarning.ACTION_REQUIRED) {
                intent.getStringExtra(io.nekohasekai.sagernet.bg.OutboundReferenceWarning.EXTRA_REQUEST_ID)?.let {
                    livePendingReview = io.nekohasekai.sagernet.bg.OutboundReferenceWarning.PendingReview(it,
                        intent.getBooleanExtra(io.nekohasekai.sagernet.bg.OutboundReferenceWarning.EXTRA_START_IF_STOPPED, true))
                }
                discoverOutboundWarning()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lastPromptedClipboardHash =
            savedInstanceState?.getInt(STATE_LAST_PROMPTED_CLIPBOARD_HASH) ?: 0
        if (SagerNet.databaseFailure != null) {
            startActivity(Intent(this, DatabaseRecoveryActivity::class.java))
            finish()
            return
        }
        MessageStore.setCurrentActivity(this)
        // C3：进程若在切换中途被杀，模块已切到新节点但 selectedProxy 还停在旧节点，
        // 下次重建会悄悄回退。启动时以模块确认值为准对齐一次。
        lifecycleScope.launch {
            runCatching { io.nekohasekai.sagernet.bg.RootModuleClient.reconcileSelectionWithModule() }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
                SagerNet.commandController.state.collect {
                    showOutboundWarning()
                    if (it == io.nekohasekai.sagernet.bg.ServiceCommandController.CommandState.Idle) discoverOutboundWarning()
                }
            }
        }
        val animateInitialControls = savedInstanceState == null

        binding = LayoutMainBinding.inflate(layoutInflater)
        WindowInsetsPolicy.applySafeAreaPadding(
            binding.bottomNav,
            includeTop = false,
            includeHorizontal = false,
            includeBottom = true,
        )
        // preview.19: 移除悬浮小飞机按钮，连接操作统一在仪表盘
        val isNight = Theme.usingNightMode()
        val fabBgColor = when {
            Theme.isBlackTheme() -> Color.BLACK
            Theme.isWhiteTheme() || Theme.isLightGrayTheme() -> getColorAttr(android.R.attr.textColorPrimary)
            else -> {
                val bg = getColorAttr(R.attr.fabColorBackground)
                if (isNight && ColorUtils.calculateLuminance(bg) > 0.75) {
                    val primary = getColorAttr(R.attr.colorPrimary)
                    if (ColorUtils.calculateLuminance(primary) > 0.75) {
                        getColor(R.color.milktea_inverse_surface)
                    } else {
                        primary
                    }
                } else {
                    bg
                }
            }
        }

        // preview.18 UI 改造：底部导航
        binding.bottomNav.setOnItemSelectedListener { item ->
            displayFragmentWithId(item.itemId)
        }

        if (savedInstanceState == null) {
            if (TileNavigation.destinationFor(intent?.action) == null) {
                displayFragmentWithId(R.id.nav_dashboard)
                binding.bottomNav.selectedItemId = R.id.nav_dashboard
            }
        } else {
            currentMainFragment =
                supportFragmentManager.findFragmentById(R.id.fragment_holder) as? ToolbarFragment
        }
        onBackPressedDispatcher.addCallback {
            val fragment = supportFragmentManager.findFragmentById(R.id.fragment_holder) as? ToolbarFragment
            if (fragment?.onBackPressed() == true) return@addCallback
            if (fragment is DashboardFragment) moveTaskToBack(true)
            else if (fragment is ConfigurationFragment || fragment is GroupFragment || fragment is SettingsFragment) displayFragmentWithId(R.id.nav_dashboard)
            else displayFragmentWithId(R.id.nav_settings)
        }

        setContentView(binding.root)
        handleTileIntent(intent)
        currentMainFragment =
            supportFragmentManager.findFragmentById(R.id.fragment_holder) as? ToolbarFragment
                ?: currentMainFragment
        changeState(
            BaseService.State.Idle,
            animate = false,
            animateControls = animateInitialControls,
        )
        connection.connect(this, this)
        // @author 雾晚: fallback is written in :bg and does not fire this process's DataStore listener.
        val modeFilter = IntentFilter(Action.SERVICE_MODE_CHANGED)
        modeFilter.addAction(io.nekohasekai.sagernet.bg.OutboundReferenceWarning.ACTION_REQUIRED)
        androidx.core.content.ContextCompat.registerReceiver(this, serviceModeReceiver, modeFilter,
            androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED)
        DataStore.configurationStore.registerChangeListener(this)
        GroupManager.userInterface = GroupInterfaceAdapter(this)

        if (intent?.action == Intent.ACTION_VIEW) {
            onNewIntent(intent)
        }

        val isPreRelease = isPreview && (BuildConfig.PRE_VERSION_NAME.contains("preview", true) || BuildConfig.PRE_VERSION_NAME.contains("beta", true) || BuildConfig.PRE_VERSION_NAME.contains("alpha", true))
        if (isPreRelease && DataStore.previewHintDismissedVersion != BuildConfig.PRE_VERSION_NAME) {
            MaterialAlertDialogBuilder(this)
                .setTitle(BuildConfig.PRE_VERSION_NAME)
                .setMessage(R.string.preview_version_hint)
                .setPositiveButton(android.R.string.ok, null)
                .setNeutralButton(R.string.preview_hint_dont_show_again) { _, _ ->
                    DataStore.previewHintDismissedVersion = BuildConfig.PRE_VERSION_NAME
                }
                .show()
        }
    }

    override fun onResume() {
        super.onResume()
        if (SagerNet.databaseFailure != null) return
        connection.rebindIfServiceChanged(this)
        MessageStore.setCurrentActivity(this)

        discoverOutboundWarning()

        if (DataStore.hideFromRecentApps) {
            applyHideFromRecentApps(DataStore.hideFromRecentApps)
        }

        checkClipboardOnResume()
    }

    private var lastPromptedClipboard: String = ""

    /**
     * Hash of the last prompted clipboard text, saved across recreation. Only the
     * hash goes into the Bundle: the full text can be large enough to risk a
     * TransactionTooLargeException.
     */
    private var lastPromptedClipboardHash: Int = 0

    private companion object {
        const val STATE_LAST_PROMPTED_CLIPBOARD_HASH = "last_prompted_clipboard_hash"
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(STATE_LAST_PROMPTED_CLIPBOARD_HASH, lastPromptedClipboardHash)
    }

    private fun checkClipboardOnResume() {
        try {
            val text = SagerNet.getClipboardText().trim()
            if (text.isBlank() || text == lastPromptedClipboard) return
            if (lastPromptedClipboardHash != 0 && text.hashCode() == lastPromptedClipboardHash) return
            if (!io.nekohasekai.sagernet.group.ImportFailure.hasShareLinkCandidate(text)) return
            lastPromptedClipboard = text
            lastPromptedClipboardHash = text.hashCode()

            com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                .setTitle(R.string.action_import)
                .setMessage(R.string.import_clipboard_prompt)
                .setPositiveButton(R.string.action_import) { _, _ ->
                    // Lifecycle-bound: rotation or leaving the Activity cancels the
                    // import instead of letting it touch a destroyed Activity.
                    lifecycleScope.launch {
                        try {
                            val parsed = withContext(Dispatchers.IO) {
                                val report = io.nekohasekai.sagernet.group.RawUpdater.parseRawReport(text)
                                val rawProxies = report.proxies
                                val currentGroup = DataStore.currentGroup()
                                val targetId = DataStore.selectedGroupForImport()
                                val targetGroup = io.nekohasekai.sagernet.database.SagerDatabase.groupDao.getById(targetId)
                                val shouldDeduplicate = (targetGroup?.subscription?.deduplication == true) || (currentGroup.subscription?.deduplication == true)
                                val proxies = if (shouldDeduplicate) rawProxies.deduplicateProxies() else rawProxies
                                if (proxies.isNotEmpty()) {
                                    proxies.forEach { profile ->
                                        ProfileManager.createProfile(targetId, profile)
                                    }
                                }
                                report to proxies
                            }
                            val (report, proxies) = parsed
                            if (isFinishing || isDestroyed) return@launch
                            if (proxies.isNotEmpty()) {
                                displayFragmentWithId(R.id.nav_configuration)
                                if (!ImportReportDialog.showIfFailed(this@MainActivity, proxies.size, report.failures)) {
                                    snackbar(resources.getQuantityString(R.plurals.added, proxies.size, proxies.size)).show()
                                }
                            } else if (report.failures.isNotEmpty()) {
                                ImportReportDialog.showIfFailed(this@MainActivity, 0, report.failures)
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: io.nekohasekai.sagernet.ktx.SubscriptionFoundException) {
                            if (isFinishing || isDestroyed) return@launch
                            if (e.link.startsWith("sn://")) {
                                importSubscription(android.net.Uri.parse(e.link))
                            } else {
                                val subscriptionLink = android.net.Uri.parse(e.link).getQueryParameter("url") ?: e.link
                                startActivity(Intent(this@MainActivity, GroupSettingsActivity::class.java).apply {
                                    putExtra(GroupSettingsActivity.EXTRA_FROM_CLIPBOARD, true)
                                    putExtra(GroupSettingsActivity.EXTRA_GROUP_SUBSCRIPTION_LINK, subscriptionLink)
                                })
                            }
                        } catch (e: Exception) {
                            io.nekohasekai.sagernet.ktx.Logs.w(e)
                            if (isFinishing || isDestroyed) return@launch
                            snackbar(e.readableMessage).show()
                        }
                    }
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        } catch (e: Exception) {
            io.nekohasekai.sagernet.ktx.Logs.w(e)
        }
    }

    override fun onPostResume() {
        super.onPostResume()
        if (SagerNet.databaseFailure != null) return
        showOutboundWarning()
        val restoredFragment =
            supportFragmentManager.findFragmentById(R.id.fragment_holder) as? ToolbarFragment
        if (restoredFragment != null && restoredFragment !== currentMainFragment) {
            currentMainFragment = restoredFragment
        }
    }

    private fun showOutboundWarning() {
        // Run after lifecycle/FragmentManager dispatch, including restored-fragment transactions.
        android.os.Handler(android.os.Looper.getMainLooper()).post { syncOutboundWarning() }
    }

    private var livePendingReview: io.nekohasekai.sagernet.bg.OutboundReferenceWarning.PendingReview? = null
    private var discoveringOutboundWarning = false
    private var retryOutboundDiscovery = false
    // Ordering: restoration gate -> controller reservation -> marker lock (IO).
    // Restoration holds the gate through application and readiness/result handling.
    private val outboundReviewRestoreGate = kotlinx.coroutines.sync.Mutex()

    private fun discoverOutboundWarning() {
        // onStart owns restoration; completion retries discovery using the latest request.
        if (!installerSelectionReady) return
        if (discoveringOutboundWarning) {
            retryOutboundDiscovery = true
            return
        }
        discoveringOutboundWarning = true
        val generation = installerSelectionGeneration
        lifecycleScope.launch {
            val controller = SagerNet.commandController
            fun canDiscover() = installerSelectionReady &&
                generation == installerSelectionGeneration && !controller.isBusy()
            try {
                if (!canDiscover()) return@launch
                val persisted = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    try { io.nekohasekai.sagernet.bg.OutboundReferenceWarning.peekPendingReview(SagerNet.application) }
                    catch (_: Exception) { null }
                }
                if (!canDiscover()) return@launch
                val pending = persisted ?: livePendingReview ?: return@launch
                // A durable latest-wins value supersedes an older broadcast fallback.
                if (persisted != null) livePendingReview = null
                val warning = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    io.nekohasekai.sagernet.bg.RootModuleClient.prepareOutboundWarning(pending.startIfStopped)
                }
                if (!canDiscover()) {
                    val active = controller.state.value as?
                        io.nekohasekai.sagernet.bg.ServiceCommandController.CommandState.ConfirmationRequired
                    warning?.takeIf { it.requestToken != active?.warning?.requestToken }?.let {
                        io.nekohasekai.sagernet.bg.RootModuleClient.cancelOutboundWarning(it.requestToken)
                    }
                    return@launch
                }
                if (warning == null) {
                    var cleared = false
                    val reserved: Boolean
                    outboundReviewRestoreGate.lock()
                    try {
                        if (!canDiscover()) return@launch
                        reserved = controller.tryRunWhileIdle {
                            cleared = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                io.nekohasekai.sagernet.bg.OutboundReferenceWarning.clearPendingReview(
                                    SagerNet.application, pending.requestId,
                                )
                            }
                        }
                    } finally {
                        outboundReviewRestoreGate.unlock()
                    }
                    if (cleared && livePendingReview?.requestId == pending.requestId) livePendingReview = null
                    if (!reserved && controller.state.value == io.nekohasekai.sagernet.bg.ServiceCommandController.CommandState.Idle) {
                        kotlinx.coroutines.delay(50)
                        if (canDiscover()) retryOutboundDiscovery = true
                    }
                } else {
                    if (!controller.requestOutboundConfirmation(warning, pending.requestId)) {
                        // Idle can be published just before the previous command releases its mutex.
                        // Do not strand this request waiting for an Idle emission that already happened.
                        if (controller.state.value == io.nekohasekai.sagernet.bg.ServiceCommandController.CommandState.Idle) {
                            kotlinx.coroutines.delay(50)
                            if (canDiscover()) retryOutboundDiscovery = true
                        }
                    }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                // Actual start/reload reports failures; discovery never applies configuration.
            } finally {
                discoveringOutboundWarning = false
                if (retryOutboundDiscovery) {
                    retryOutboundDiscovery = false
                    discoverOutboundWarning()
                }
            }
        }
    }

    internal fun acknowledgeOutboundReview(requestId: String) {
        if (livePendingReview?.requestId == requestId) livePendingReview = null
        SagerNet.application.applicationScope.launch {
            try { io.nekohasekai.sagernet.bg.OutboundReferenceWarning.clearPendingReview(SagerNet.application, requestId) }
            catch (_: Exception) { /* Retry on the next resume or Idle transition. */ }
        }
    }

    private fun syncOutboundWarning() {
        val manager = supportFragmentManager
        if (!lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED) ||
            manager.isStateSaved || manager.isDestroyed) return
        val state = SagerNet.commandController.state.value
        val result = (state as? io.nekohasekai.sagernet.bg.ServiceCommandController.CommandState.Confirmed)?.warningResult
        val warning = result ?: (state as?
            io.nekohasekai.sagernet.bg.ServiceCommandController.CommandState.ConfirmationRequired)?.warning
        val existing = manager.findFragmentByTag("outbound_reference_warning") as? OutboundReferenceWarningDialog
        if (existing?.requestToken == warning?.requestToken && existing != null && existing.isResult == (result != null)) return
        existing?.dismissNow()
        if (warning != null) (if (result != null) OutboundReferenceWarningDialog.newResult(warning)
            else OutboundReferenceWarningDialog.newWarning(warning, pendingReviewId = (state as?
                io.nekohasekai.sagernet.bg.ServiceCommandController.CommandState.ConfirmationRequired)?.pendingReviewId))
            .showNow(manager, "outbound_reference_warning")
    }

    fun applyHideFromRecentApps(hide: Boolean) {
        try {
            val activityManager = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val tasks = activityManager.appTasks
            if (tasks.isNotEmpty()) {
                val task = tasks[0]
                task.setExcludeFromRecents(hide)
            }
        } catch (e: Exception) {
            Logs.w("Failed to set excludeFromRecents: ${e.message}")
        }
    }

    private fun handleTileIntent(incoming: Intent?): Boolean {
        when (TileNavigation.destinationFor(incoming?.action)) {
            TileNavigation.Destination.CONFIGURATION -> displayFragmentWithId(R.id.nav_configuration)
            TileNavigation.Destination.CUSTOM_ICON -> {
                displayFragment(ToolsFragment.forCustomIcon())
                setCheckedItem(R.id.nav_tools)
            }
            null -> return false
        }
        // A configuration change must not replay a tile navigation request.
        setIntent(Intent(this, MainActivity::class.java).apply { action = Intent.ACTION_MAIN })
        return true
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (handleTileIntent(intent)) return

        val uri = intent.data ?: return

        // P2-13: import parsing + confirmation dialog belong to this screen.
        lifecycleScope.launch(Dispatchers.Default) {
            if (uri.scheme == "sn" && uri.host == "subscription" || uri.scheme == "clash") {
                importSubscription(uri)
            } else {
                importProfile(uri)
            }
        }
    }

    fun urlTest(service: ISagerNetService? = connection.service): Int {
        if (!DataStore.serviceState.connected || service == null || connection.service !== service) {
            error("not started")
        }
        return service.urlTest()
    }

    suspend fun importSubscription(uri: Uri) {
        val group: ProxyGroup

        val url = uri.getQueryParameter("url")
        if (!url.isNullOrBlank()) {
            group = ProxyGroup(type = GroupType.SUBSCRIPTION)
            val subscription = SubscriptionBean()
            group.subscription = subscription

            // cleartext format
            subscription.link = url
            group.name = uri.getQueryParameter("name")
        } else {
            val data = uri.encodedQuery.takeIf { !it.isNullOrBlank() } ?: return
            try {
                val imported = KryoConverters.deserialize(
                    ProxyGroup().apply { export = true }, Util.zlibDecompress(Util.b64Decode(data))
                ) ?: throw IllegalArgumentException("无法解析导入的订阅数据")
                group = imported.apply {
                    export = false
                }
            } catch (e: Exception) {
                onMainDispatcher {
                    alert(e.readableMessage).show()
                }
                return
            }
        }

        val name = group.name.takeIf { !it.isNullOrBlank() } ?: group.subscription?.link
        ?: group.subscription?.token
        if (name.isNullOrBlank()) return

        if (group.name.isNullOrBlank()) {
            val candidate = group.subscription?.link?.takeIf { it.isNotBlank() }?.let {
                io.nekohasekai.sagernet.group.RawUpdater.extractAirportName(it)
            }
            group.name = candidate ?: ("Subscription #" + System.currentTimeMillis())
        }

        onMainDispatcher {

            displayFragmentWithId(R.id.nav_group)

            MaterialAlertDialogBuilder(this@MainActivity).setTitle(R.string.subscription_import)
                .setMessage(getString(R.string.subscription_import_message, name))
                .setPositiveButton(R.string.yes) { _, _ ->
                    // P2-13: the DB write + update must outlive the screen (rotation, back).
                    SagerNet.application.applicationScope.launch(Dispatchers.Default) {
                        finishImportSubscription(group)
                    }
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()

        }

    }

    private suspend fun finishImportSubscription(subscription: ProxyGroup) {
        GroupManager.createGroup(subscription)
        GroupUpdater.startUpdate(subscription, true)
    }

    suspend fun importProfile(uri: Uri) {
        val profile = try {
            parseProxies(uri.toString()).getOrNull(0) ?: error(getString(R.string.no_proxies_found))
        } catch (e: Exception) {
            onMainDispatcher {
                alert(e.readableMessage).show()
            }
            return
        }

        onMainDispatcher {
            MaterialAlertDialogBuilder(this@MainActivity).setTitle(R.string.profile_import)
                .setMessage(getString(R.string.profile_import_message, profile.displayName()))
                .setPositiveButton(R.string.yes) { _, _ ->
                    // P2-13: the DB write must outlive the screen (rotation, back).
                    SagerNet.application.applicationScope.launch(Dispatchers.Default) {
                        finishImportProfile(profile)
                    }
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        }

    }

    private suspend fun finishImportProfile(profile: AbstractBean) {
        val targetId = DataStore.selectedGroupForImport()

        ProfileManager.createProfile(targetId, profile)

        onMainDispatcher {
            displayFragmentWithId(R.id.nav_configuration)

            snackbar(resources.getQuantityString(R.plurals.added, 1, 1)).show()
        }
    }

    override fun missingPlugin(profileName: String, pluginName: String) {
        val pluginEntity = PluginEntry.find(pluginName)

        // unknown exe or neko plugin
        if (pluginEntity == null) {
            snackbar(getString(R.string.plugin_unknown, pluginName)).show()
            return
        }

        // official exe

        MaterialAlertDialogBuilder(this).setTitle(R.string.missing_plugin)
            .setMessage(
                getString(
                    R.string.profile_requiring_plugin, profileName, pluginEntity.displayName
                )
            )
            .setPositiveButton(R.string.action_download) { _, _ ->
                showDownloadDialog(pluginEntity)
            }
            .setNeutralButton(android.R.string.cancel, null)
            .setNeutralButton(R.string.action_learn_more) { _, _ ->
                launchCustomTab("https://t.me/OwnBoxs")
            }
            .show()
    }

    private fun showDownloadDialog(pluginEntry: PluginEntry) {
        var index = 0
        var playIndex = -1
        var fdroidIndex = -1

        val items = mutableListOf<String>()
        if (pluginEntry.downloadSource.playStore) {
            items.add(getString(R.string.install_from_play_store))
            playIndex = index++
        }
        if (pluginEntry.downloadSource.fdroid) {
            items.add(getString(R.string.install_from_fdroid))
            fdroidIndex = index++
        }

        items.add(getString(R.string.download))
        val downloadIndex = index

        MaterialAlertDialogBuilder(this).setTitle(pluginEntry.name)
            .setItems(items.toTypedArray()) { _, which ->
                when (which) {
                    playIndex -> launchCustomTab("https://play.google.com/store/apps/details?id=${pluginEntry.packageName}")
                    fdroidIndex -> launchCustomTab("https://f-droid.org/packages/${pluginEntry.packageName}/")
                    downloadIndex -> launchCustomTab(pluginEntry.downloadSource.downloadLink)
                }
            }
            .show()
    }

    fun isCurrentFragment(@IdRes id: Int): Boolean {
        val current = currentMainFragment
            ?: supportFragmentManager.findFragmentById(R.id.fragment_holder)
        return when (id) {
            R.id.nav_configuration -> current is ConfigurationFragment
            R.id.nav_group -> current is GroupFragment
            R.id.nav_route -> current is RouteFragment
            R.id.nav_settings -> current is SettingsFragment
            R.id.nav_dashboard -> current is DashboardFragment
            R.id.nav_nodes -> current is ConfigurationFragment
            R.id.nav_subscriptions -> current is GroupFragment
            R.id.nav_tools -> current is ToolsFragment
            R.id.nav_logcat -> current is LogcatFragment
            R.id.nav_docs -> current is DocsFragment
            R.id.nav_about -> current is AboutFragment
            else -> false
        }
    }

    fun setCheckedItem(@IdRes id: Int) {
        val tabId = when (id) {
            R.id.nav_configuration -> R.id.nav_nodes
            R.id.nav_group -> R.id.nav_subscriptions
            R.id.nav_dashboard, R.id.nav_nodes, R.id.nav_subscriptions, R.id.nav_settings -> id
            else -> R.id.nav_settings
        }
        binding.bottomNav.menu.findItem(tabId)?.isChecked = true
    }


    @SuppressLint("CommitTransaction")
    fun displayFragment(fragment: ToolbarFragment) {
        currentMainFragment = fragment
        supportFragmentManager.beginTransaction()
            // @author 雾晚：统一的淡入切换，底栏 / 设置子页切换不再生硬闪烁
            .setCustomAnimations(R.anim.wanbox_fragment_enter, R.anim.wanbox_fragment_exit)
            .setReorderingAllowed(true)
            .replace(R.id.fragment_holder, fragment)
            .commitAllowingStateLoss()
    }

    private fun refreshConfigurationProfileState() {
        val fragment = currentMainFragment
            ?: supportFragmentManager.findFragmentById(R.id.fragment_holder)
        (fragment as? ConfigurationFragment)?.refreshProfileState()
    }

    fun displayFragmentWithId(@IdRes id: Int): Boolean {
        when (id) {
            // preview.18 UI 改造：底部导航四栏
            R.id.nav_dashboard -> {
                displayFragment(DashboardFragment())
            }
            R.id.nav_nodes -> {
                displayFragment(ConfigurationFragment())
            }
            R.id.nav_subscriptions -> {
                displayFragment(GroupFragment())
            }
            R.id.nav_settings -> displayFragment(SettingsFragment())

            R.id.nav_configuration -> {
                displayFragment(ConfigurationFragment())
            }

            R.id.nav_group -> displayFragment(GroupFragment())
            R.id.nav_route -> displayFragment(RouteFragment())
            R.id.nav_tools -> displayFragment(ToolsFragment())
            R.id.nav_logcat -> displayFragment(LogcatFragment())
            R.id.nav_docs -> displayFragment(DocsFragment())

            R.id.nav_about -> displayFragment(AboutFragment())

            else -> return false
        }
        setCheckedItem(id)
        return true
    }

    private fun changeState(
        state: BaseService.State,
        msg: String? = null,
        animate: Boolean = false,
        animateControls: Boolean = animate,
    ) {
        telemetrySession.onStateChanged(state, android.os.SystemClock.elapsedRealtime())
        DataStore.serviceState = state
        refreshConfigurationProfileState()
        io.nekohasekai.sagernet.widget.OwnBoxWidgetProvider.updateWidgets(this)

        // remove(D3): 服务状态 / 连接测试 / 落地 IP 均由首页（DashboardFragment）处理
        if (state != BaseService.State.Connected) LandingIpManager.clearCache()
        if (msg != null) snackbar(getString(R.string.vpn_error, msg)).show()
    }

    override fun snackbarInternal(text: CharSequence): Snackbar {
        return Snackbar.make(binding.coordinator, text, Snackbar.LENGTH_LONG).apply {
            // preview.19: 锚定到底部导航
            anchorView = binding.bottomNav
            // TODO
        }
    }

    override fun stateChanged(state: BaseService.State, profileName: String?, msg: String?) {
        changeState(state, msg, true)
    }


    val connection = SagerConnection(SagerConnection.CONNECTION_ID_MAIN_ACTIVITY_FOREGROUND, true)
    override fun onServiceConnected(service: ISagerNetService) = changeState(
        try {
            BaseService.State.values()[service.state]
        } catch (_: RemoteException) {
            BaseService.State.Idle
        }
    )

    override fun onServiceDisconnected() = changeState(BaseService.State.Idle)
    override fun onBinderDied() {
        telemetrySession.onDisconnect()
        connection.disconnect(this)
        connection.connect(this, this)
    }

    // @author 雾晚: connection is controlled by the independent module, without VPN authorization.

    // may NOT called when app is in background
    // ONLY do UI update here, write DB in bg process
    override fun cbSpeedUpdate(stats: SpeedDisplayData) {
        telemetrySession.onSpeedUpdate(stats, android.os.SystemClock.elapsedRealtime())
    }

    override suspend fun cbTrafficUpdate(data: TrafficDataBatch) {
        ProfileManager.postUpdate(data.items)
    }

    override fun cbSelectorUpdate(id: Long) {
        val old = DataStore.selectedProxy
        // @author 雾晚: module acknowledgement updates the running node, never
        // overwrites a newer user selection with an older sampled profile.
        if (DataStore.serviceMode != Key.MODE_ROOT) DataStore.selectedProxy = id
        DataStore.currentProfile = id
        refreshConfigurationProfileState()
        SagerNet.application.applicationScope.launch(Dispatchers.Default) {
            ProfileManager.postUpdate(old, true)
            ProfileManager.postUpdate(id, true)
        }
        // B1/O9a: 选择器上报的任何变化都意味着出口可能已变，必须清缓存。
        // 旧条件（id == selectedProxy）漏掉了组内成员切换：那时 id 是新成员、
        // selectedProxy 仍是组 id，缓存不清会在 60 秒内返回旧成员的出口 IP。
        LandingIpManager.clearCache()
    }

    override fun onPreferenceDataStoreChanged(store: PreferenceDataStore, key: String) {
        lifecycleScope.launch(Dispatchers.Main.immediate) {
            if (isDestroyed || isFinishing) return@launch
            when (key) {
                Key.SERVICE_MODE -> {
                    connection.rebindIfServiceChanged(this@MainActivity)
                }
                Key.PROFILE_ID -> {
                    refreshConfigurationProfileState()
                    LandingIpManager.clearCache()
                }
                Key.SHOW_BOTTOM_BAR -> {
                    when (val fragment = currentMainFragment
                        ?: supportFragmentManager.findFragmentById(R.id.fragment_holder)
                    ) {
                        is GroupFragment -> fragment.updateBottomPadding()
                        is RouteFragment -> fragment.updateBottomPadding()
                    }
                }
            }
        }
    }

    override fun onStart() {
        if (SagerNet.databaseFailure != null) { super.onStart(); return }
        connection.updateConnectionId(SagerConnection.CONNECTION_ID_MAIN_ACTIVITY_FOREGROUND)
        connection.connect(this, this)
        val startInstallerJob = installerDataJob?.isActive != true
        if (startInstallerJob) {
            installerSelectionReady = false
            installerSelectionGeneration++
        }
        super.onStart()
        if (startInstallerJob) installerDataJob = lifecycleScope.launch {
            try {
                outboundReviewRestoreGate.lock()
                try {
                    if (io.nekohasekai.sagernet.bg.RootModuleDataUpdate.applyInstallerSelection()) {
                        if (!isFinishing) recreate()
                    } else {
                        installerSelectionReady = true
                    }
                } finally {
                    outboundReviewRestoreGate.unlock()
                }
                if (installerSelectionReady) discoverOutboundWarning()
            } catch (error: CancellationException) { throw error }
              catch (error: Exception) {
                // Stage/type/code are safe diagnostics; exception text may contain credentials.
                val stage = (error as? io.nekohasekai.sagernet.bg.InstallerDataCommit.Failure)?.stage?.name ?: "SELECTION"
                val types = generateSequence(error as Throwable) { it.cause }.take(4).joinToString("/") { it.javaClass.simpleName }
                Logs.e("InstallerData stage=$stage type=$types code=${io.nekohasekai.sagernet.bg.RootModuleClient.safeError(error)}")
                // A fast journal failure can arrive before onStart finishes dispatching STARTED.
                lifecycle.withStarted {
                    if (!isFinishing && !isDestroyed) {
                        installerDataDialog?.dismiss()
                        installerDataDialog = alert(io.nekohasekai.sagernet.bg.RootModuleErrors.message(this@MainActivity, error)).also { it.show() }
                    }
                }
            }
        }
    }

    override fun onStop() {
        installerDataDialog?.dismiss()
        installerDataDialog = null
        if (SagerNet.databaseFailure == null) {
            LandingIpManager.clearCache()
            connection.updateConnectionId(SagerConnection.CONNECTION_ID_MAIN_ACTIVITY_BACKGROUND)
            connection.disconnect(this) // Module owns the core; no App polling while UI is hidden.
        }
        super.onStop()
    }

    override fun onDestroy() {
        super.onDestroy()
        if (SagerNet.databaseFailure != null) return
        unregisterReceiver(serviceModeReceiver)
        GroupManager.userInterface = null
        DataStore.configurationStore.unregisterChangeListener(this)
        connection.disconnect(this)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (SagerNet.databaseFailure != null) return super.onKeyDown(keyCode, event)
        if (super.onKeyDown(keyCode, event)) return true

        val fragment =
            supportFragmentManager.findFragmentById(R.id.fragment_holder) as? ToolbarFragment
        return fragment != null && fragment.onKeyDown(keyCode, event)
    }

}
