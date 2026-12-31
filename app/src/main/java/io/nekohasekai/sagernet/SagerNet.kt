// @author 雾晚
package io.nekohasekai.sagernet

import android.annotation.SuppressLint
import android.app.*
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.ConnectivityManager
import android.net.Network
import android.os.Build
import android.os.PowerManager
import android.os.StrictMode
import android.os.UserManager
import androidx.core.content.getSystemService
import go.Seq
import io.nekohasekai.sagernet.bg.ServiceNotification
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.ktx.Logs
import io.nekohasekai.sagernet.ktx.isOss
import io.nekohasekai.sagernet.ktx.isPreview
import io.nekohasekai.sagernet.ui.MainActivity
import io.nekohasekai.sagernet.utils.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.DEBUG_PROPERTY_NAME
import kotlinx.coroutines.DEBUG_PROPERTY_VALUE_ON
import libcore.Libcore
import moe.matsuri.nb4a.NativeInterface
import moe.matsuri.nb4a.net.LocalResolverImpl
import moe.matsuri.nb4a.utils.JavaUtil
import moe.matsuri.nb4a.utils.cleanWebview
import java.io.File
import androidx.work.Configuration as WorkConfiguration
import io.nekohasekai.sagernet.core.CoreAssets
import io.nekohasekai.sagernet.core.CoreRuntime

class SagerNet : Application(),
    WorkConfiguration.Provider {

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)

        application = this
    }

    val applicationScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Default)

    private val appRoutingListener = object : io.nekohasekai.sagernet.database.preference.OnPreferenceDataStoreChangeListener {
        override fun onPreferenceDataStoreChanged(store: androidx.preference.PreferenceDataStore, key: String) {
            io.nekohasekai.sagernet.route.AppRoutingChanges.onSaved(key, ::reloadService)
        }
    }

    private val nativeInterface = NativeInterface()

    val externalAssets: File by lazy { getExternalFilesDir(null) ?: filesDir }
    val process: String = JavaUtil.getProcessName()
    private val isMainProcess = process == BuildConfig.APPLICATION_ID
    val isBgProcess = process.endsWith(":bg")

    override fun onCreate() {
        super.onCreate()

        Thread.setDefaultUncaughtExceptionHandler(CrashHandler)
        if (isMainProcess || isBgProcess) {
            try {
                io.nekohasekai.sagernet.database.preference.PublicDatabase.instance.openHelper.writableDatabase
                io.nekohasekai.sagernet.database.SagerDatabase.instance.openHelper.writableDatabase
            } catch (error: Exception) {
                databaseFailure = error
                Logs.e(error)
                return
            }
            // P2-12: Room no longer allows main-thread queries; fill the cached
            // clashApiSecret off the main thread before anyone needs it.
            applicationScope.launch(Dispatchers.IO) { DataStore.warmDatabaseCaches() }
        }

        if (isMainProcess) {
            // phase2：旧版每次启动都把主题强制改回「浅灰」，导致外观主题色选了也不生效。
            // 现改为一次性迁移：仅把旧版强制写入的 LIGHT_GRAY 迁到新的默认「奶茶粉」，
            // 之后尊重用户在 外观 › 主题色 的选择（包括再次选择浅灰）。
            try {
                val store = io.nekohasekai.sagernet.database.DataStore
                if (!store.themeMilkTeaMigrated) {
                    if (store.appTheme == io.nekohasekai.sagernet.utils.Theme.LIGHT_GRAY) {
                        store.appTheme = io.nekohasekai.sagernet.utils.Theme.MILK_TEA
                    }
                    store.themeMilkTeaMigrated = true
                }
            } catch (_: Exception) { }
        }

        if (isMainProcess || isBgProcess) {
            externalAssets.mkdirs()
            // 官方内核在 PlatformLogWriter != nil 时会为每个 box 强制创建 CacheFile，
            // 无显式 path 时共用工作目录（no_backup）下的 cache.db。主进程批量测速的
            // 并发 TestInstance 曾共享该文件导致 bbolt freelist 损坏（"page already freed"
            // panic 在异步 batch goroutine 中无法 recover → SIGABRT 闪退），且损坏文件
            // 能正常打开、提交时才崩，官方 Open 阶段的校验发现不了。
            // 现测试实例已从 Go 侧彻底不创建 cache（libcore NewTestSingBoxInstance），
            // 这里在进程启动、尚无 box 打开时清扫存量损坏文件及历史残留，实现老用户自愈。
            runCatching {
                File(noBackupFilesDir, "cache.db").delete()
                noBackupFilesDir.listFiles { file -> file.name.startsWith("urltest_") }
                    ?.forEach { it.delete() }
            }
            // @author 雾晚 (B 路线): 瘦管理器没有 gojni，静态初始化会 UnsatisfiedLinkError。
            if (CoreRuntime.available) {
                // Upgraded diagnostic builds may still have the retired high-memory marker.
                runCatching { File(noBackupFilesDir, "perf_mode").delete() }
                Seq.setContext(this)
            }
            // @author 雾晚 (B 路线): 瘦管理器没有 gojni，libcore.InitCore 里的
            // extractAssets() 不会执行。geoip/geosite 规则库必须由纯 Kotlin 补上——
            // 模块侧对 assets/geoip.db / assets/geosite.db 是硬校验，缺失会以
            // config_resource_missing 拒绝启动。（yacd 已整体移除，不再需要落地。）
            // phase2: XZ-extracting geoip/geosite (several MB on first launch / after an update)
            // no longer blocks Application.onCreate (cold start). ensure() is @Synchronized and
            // idempotent; RootModuleClient snapshot build calls it again and waits if still running.
            applicationScope.launch(Dispatchers.Default) { CoreAssets.ensure(this@SagerNet) }
            if (CoreRuntime.available) Libcore.initCore(
                process,
                cacheDir.absolutePath + "/",
                filesDir.absolutePath + "/",
                externalAssets.absolutePath + "/",
                DataStore.logBufSize,
                DataStore.logLevel > 0,
                nativeInterface, nativeInterface, LocalResolverImpl
            )

            if (isBgProcess) applicationScope.launch(Dispatchers.Default) { clearLegacyNotifications() }

            // fix multi process issue in Android 9+
            JavaUtil.handleWebviewDir(this)

            applicationScope.launch(Dispatchers.Default) {
                PackageCache.register()
                cleanWebview()
            }
        }

        if (isMainProcess) {
            if (!Theme.isSupportedTheme(DataStore.appTheme)) {
                DataStore.appTheme = Theme.MILK_TEA
            }
            Theme.apply(this)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && DataStore.useSystemTheme) {
                com.google.android.material.color.DynamicColors.applyToActivitiesIfAvailable(this)
            }
            Theme.applyNightTheme()
            AppLocale.apply()
            AppIconManager.init(this)
            // P2-12: reads/updates groups in Room, so it runs off the main thread.
            applicationScope.launch(Dispatchers.IO) { DataStore.migrateSubscriptionUserAgents() }
            // @author 雾晚: only persisted app-policy changes request a passive apply.
            // Register after startup/migrations; opening a screen cannot restart the core.
            DataStore.configurationStore.registerChangeListener(appRoutingListener)
            applicationScope.launch(Dispatchers.Default) { clearLegacyNotifications() }
        }

        if (BuildConfig.DEBUG) {
            System.setProperty(DEBUG_PROPERTY_NAME, DEBUG_PROPERTY_VALUE_ON)
            // P2-12: surface main-thread disk access and DatabaseThreads bridges in debug only.
            StrictMode.setThreadPolicy(
                StrictMode.ThreadPolicy.Builder()
                    .detectDiskReads()
                    .detectDiskWrites()
                    .detectCustomSlowCalls()
                    .penaltyLog()
                    .build()
            )
            StrictMode.setVmPolicy(
                StrictMode.VmPolicy.Builder()
                    .detectLeakedSqlLiteObjects()
                    .detectLeakedClosableObjects()
                    .detectLeakedRegistrationObjects()
                    .penaltyLog()
                    .build()
            )
        }
    }

    // WorkManager 2.9+ 的 Configuration.Provider 改为 Kotlin 属性（原 getWorkManagerConfiguration()）。
    override val workManagerConfiguration: WorkConfiguration
        get() = WorkConfiguration.Builder()
            .setDefaultProcessName("${BuildConfig.APPLICATION_ID}:bg")
            .build()

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)

        if (databaseFailure != null) return
        if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN && isMainProcess) {
            cleanWebview()
        }
    }

    @SuppressLint("InlinedApi")
    companion object {

        var databaseFailure: Throwable? = null
        lateinit var application: SagerNet

        val isTv by lazy {
            uiMode.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION
        }

        val configureIntent: (Context) -> PendingIntent by lazy {
            {
                PendingIntent.getActivity(
                    it,
                    0,
                    Intent(
                        application, MainActivity::class.java
                    ).setFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT),
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0
                )
            }
        }
        val activity by lazy { application.getSystemService<ActivityManager>()!! }
        val clipboard by lazy { application.getSystemService<ClipboardManager>()!! }
        val connectivity by lazy { application.getSystemService<ConnectivityManager>()!! }
        val notification by lazy { application.getSystemService<NotificationManager>()!! }
        val user by lazy { application.getSystemService<UserManager>()!! }
        val uiMode by lazy { application.getSystemService<UiModeManager>()!! }
        val power by lazy { application.getSystemService<PowerManager>()!! }

        fun getClipboardText(): String {
            return clipboard.primaryClip?.takeIf { it.itemCount > 0 }
                ?.getItemAt(0)?.text?.toString() ?: ""
        }

        fun trySetPrimaryClip(clip: String) = try {
            clipboard.setPrimaryClip(ClipData.newPlainText(null, clip))
            true
        } catch (e: RuntimeException) {
            Logs.w(e)
            false
        }

        /** The module owns the core; the manager no longer posts tray notifications. @author 雾晚 */
        fun clearLegacyNotifications() {
            notification.cancel(ServiceNotification.notificationId)
            for (channel in listOf("service-vpn", "service-proxy", "service-subscription", "connection-test")) {
                notification.deleteNotificationChannel(channel)
            }
        }

        // @author 雾晚: short management operations; no Android service owns the core.
        private fun reportModuleError(error: Exception) {
            if (error is io.nekohasekai.sagernet.bg.RootModuleClient.OutboundReferenceWarningRequired) {
                // Never acquire a process-local confirmation lock in :bg. The UI
                // owns confirmation and re-reads the current sanitized issue snapshot.
                val pending = io.nekohasekai.sagernet.bg.OutboundReferenceWarning.PendingReview(
                    java.util.UUID.randomUUID().toString(), error.warning.startIfStopped)
                try {
                    io.nekohasekai.sagernet.bg.OutboundReferenceWarning.persistPendingReview(application, pending)
                } catch (_: Exception) {
                    // Keep the live UI notification usable even if private storage is unavailable.
                }
                try { application.sendBroadcast(Intent(io.nekohasekai.sagernet.bg.OutboundReferenceWarning.ACTION_REQUIRED)
                    .setPackage(application.packageName)
                    .putExtra(io.nekohasekai.sagernet.bg.OutboundReferenceWarning.EXTRA_REQUEST_ID, pending.requestId)
                    .putExtra(io.nekohasekai.sagernet.bg.OutboundReferenceWarning.EXTRA_START_IF_STOPPED,
                        pending.startIfStopped))
                } catch (_: Exception) { /* The toast can still direct the user to the app. */ }
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    android.widget.Toast.makeText(application, R.string.outbound_reference_open_app,
                        android.widget.Toast.LENGTH_LONG).show()
                }
                return
            }
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                android.widget.Toast.makeText(application, io.nekohasekai.sagernet.bg.RootModuleErrors.message(application, error),
                    android.widget.Toast.LENGTH_LONG).show()
            }
        }
        private val configurationReload by lazy {
            io.nekohasekai.sagernet.bg.CoalescedReload(application.applicationScope,
                apply = { io.nekohasekai.sagernet.bg.RootModuleClient.startOrReload(startIfStopped = false) },
                onError = ::reportModuleError)
        }
        private val profileSelection: io.nekohasekai.sagernet.bg.ProfileSelection by lazy {
            io.nekohasekai.sagernet.bg.ProfileSelection(application.applicationScope, save = { id ->
                // 持久化之前必须由模块确认目标；热切换不生效时重建目标配置。
                val previous = DataStore.selectedProxy
                val status = io.nekohasekai.sagernet.bg.RootModuleClient.call("status")
                if (!status.connected) {
                    if (status.state.canStop) throw java.io.IOException("module_busy")
                    // 停止时仅保存选择，不启动
                    if (previous != id) {
                        DataStore.selectedProxy = id
                        io.nekohasekai.sagernet.database.ProfileManager.postUpdate(previous, noTraffic = true)
                    }
                    io.nekohasekai.sagernet.widget.OwnBoxWidgetProvider.updateWidgets(application)
                    return@ProfileSelection
                }
                // 运行时：通过控制器串行确认
                val ok = try {
                    val s = io.nekohasekai.sagernet.bg.RootModuleClient.selectNodeOrRebuild(id)
                    s.connected && s.profileId == id
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    val code = io.nekohasekai.sagernet.bg.RootModuleClient.safeError(e)
                    Logs.e("Node switch failed ($code)")
                    throw e
                }
                if (ok) {
                    DataStore.currentProfile = id
                    // 确认后才持久化与通知
                    if (previous != id) {
                        DataStore.selectedProxy = id
                        io.nekohasekai.sagernet.database.ProfileManager.postUpdate(previous, noTraffic = true)
                    }
                    io.nekohasekai.sagernet.widget.OwnBoxWidgetProvider.updateWidgets(application)
                } else {
                    Logs.e("Module did not confirm target profile $id")
                    throw java.io.IOException("node_switch_not_confirmed")
                }
            }, onError = ::reportModuleError, onRequest = {
                io.nekohasekai.sagernet.utils.LandingIpManager.clearCache()
                profileSwitchFlow.value = io.nekohasekai.sagernet.ui.ProfileSwitchState.Switching(profileSelection.pendingId)
            }, onSettled = { id, ok ->
                // UI 重设计批次 3：只有模块确认并持久化后才算切换成功，否则保留原节点并标「切换失败」。
                profileSwitchFlow.value = io.nekohasekai.sagernet.ui.NodeRowState.settle(id, ok, DataStore.selectedProxy)
            })
        }
        private val profileSwitchFlow = kotlinx.coroutines.flow.MutableStateFlow<io.nekohasekai.sagernet.ui.ProfileSwitchState>(
            io.nekohasekai.sagernet.ui.ProfileSwitchState.Idle)
        /** 节点切换的用户可见状态（切换中／失败保留原节点），供节点页渲染。 */
        val profileSwitchState: kotlinx.coroutines.flow.StateFlow<io.nekohasekai.sagernet.ui.ProfileSwitchState> get() = profileSwitchFlow
        val isProfileSwitching: Boolean get() = profileSelection.isSwitching
        fun selectProfile(id: Long) { profileSelection.request(id) }

        /** B1/O2d: 纯节点切换通道（上游 switchProfileService 的 wanBox 等价物）。
         * 运行时走串行切换通道（优先热切换，必要时重建，确认后才持久化）；
         * 停止时保存选择并连接（SwitchActivity 快捷选择保留“停止时也能连上”的能力），
         * 连接走规范的 startService() 入口，不直接调 RootModuleClient.startOrReload()。
         * 路由规则、代理模式及分组设置等配置类变更 MUST NOT 走这里，仍走
         * reloadService()/startOrReload() 完整配置重建。 */
        fun switchProfileService(profileId: Long) = moduleCommand {
            if (profileId <= 0L) return@moduleCommand
            val running = try {
                io.nekohasekai.sagernet.bg.RootModuleClient.call("status").connected
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                false
            }
            if (running) {
                selectProfile(profileId)
            } else {
                val previous = DataStore.selectedProxy
                if (previous != profileId) {
                    DataStore.selectedProxy = profileId
                    io.nekohasekai.sagernet.database.ProfileManager.postUpdate(previous, noTraffic = true)
                }
                io.nekohasekai.sagernet.widget.OwnBoxWidgetProvider.updateWidgets(application)
                // 修红 CI #179/#180：停止分支走规范的 startService() 入口（其本体即
                // moduleCommand { RootModuleClient.startOrReload() }，行为与原来相同，
                // 错误仍由 moduleCommand 的 try/catch 上报），不再绕过应用层入口直调模块。
                startService()
            }
        }

        /** @author 雾晚：应用级串行命令控制器 */
        val commandController by lazy {
            io.nekohasekai.sagernet.bg.ServiceCommandController(application.applicationScope)
        }

        private fun moduleCommand(work: suspend () -> Unit) {
            application.applicationScope.launch {
                try { work() }
                catch (e: kotlinx.coroutines.CancellationException) { throw e }
                catch (error: Exception) { reportModuleError(error) }
            }
        }
        private val toggleInFlight = java.util.concurrent.atomic.AtomicBoolean()
        private var lastToggleFinished: Long? = null

        fun toggleService(profileId: Long = -1L) {
            if (!toggleInFlight.compareAndSet(false, true)) return
            val now = android.os.SystemClock.elapsedRealtime()
            if (lastToggleFinished?.let { now - it < 750L } == true) {
                toggleInFlight.set(false)
                return
            }
            moduleCommand {
                val client = io.nekohasekai.sagernet.bg.RootModuleClient
                try {
                    client.toggleService(profileId)
                } finally {
                    try {
                        if (kotlinx.coroutines.currentCoroutineContext()[kotlinx.coroutines.Job]?.isActive == true) {
                            // A failed command can still change module state; refresh, not optimistic UI.
                            val fresh = try {
                                client.callFreshStatus()
                            } catch (e: kotlinx.coroutines.CancellationException) {
                                throw e
                            } catch (_: Exception) { null }
                            if (fresh != null) {
                                DataStore.serviceState = fresh.state
                                io.nekohasekai.sagernet.widget.OwnBoxWidgetHelper.updateAllWidgets(application)
                            }
                        }
                    } finally {
                        lastToggleFinished = android.os.SystemClock.elapsedRealtime()
                        toggleInFlight.set(false)
                    }
                }
            }
        }
        fun enableService() = moduleCommand { io.nekohasekai.sagernet.bg.RootModuleClient.enableService() }
        fun startService() = moduleCommand { io.nekohasekai.sagernet.bg.RootModuleClient.startOrReload() }
        fun reloadService() { configurationReload.request() }
        fun reloadService(onError: (Exception) -> Unit) {
            configurationReload.request(onError = { error ->
                if (error is io.nekohasekai.sagernet.bg.RootModuleClient.OutboundReferenceWarningRequired) {
                    reportModuleError(error)
                } else {
                    onError(error)
                }
            })
        }
        // @author 雾晚: restart from newly generated App rules/settings, not the old module snapshot.
        fun restartService() { configurationReload.request() }
        fun stopService() = moduleCommand { io.nekohasekai.sagernet.bg.RootModuleClient.stop() }

        var underlyingNetwork: Network? = null

        var appVersionNameForDisplay = {
            var n = BuildConfig.VERSION_NAME
            if (isPreview) {
                if (BuildConfig.PRE_VERSION_NAME.isNotBlank() && BuildConfig.PRE_VERSION_NAME != BuildConfig.VERSION_NAME) {
                    n += " " + BuildConfig.PRE_VERSION_NAME
                }
            } else if (!isOss) {
                n += " ${BuildConfig.FLAVOR}"
            }
            if (BuildConfig.DEBUG) {
                n += " DEBUG"
            }
            n
        }()
    }

}
