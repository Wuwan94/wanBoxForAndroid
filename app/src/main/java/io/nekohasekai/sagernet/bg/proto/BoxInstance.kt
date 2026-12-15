package io.nekohasekai.sagernet.bg.proto

import android.os.SystemClock
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.SagerNet
import io.nekohasekai.sagernet.Key
import io.nekohasekai.sagernet.bg.AbstractInstance
import io.nekohasekai.sagernet.bg.StrategySnapshotHelper
import io.nekohasekai.sagernet.bg.GuardedProcessPool
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.database.ProxyEntity
import io.nekohasekai.sagernet.fmt.ConfigBuildResult
import io.nekohasekai.sagernet.fmt.RootInboundBackend
import io.nekohasekai.sagernet.fmt.buildConfig
import io.nekohasekai.sagernet.fmt.hysteria.HysteriaBean
import io.nekohasekai.sagernet.fmt.hysteria.buildHysteria1Config
import io.nekohasekai.sagernet.fmt.mieru.MieruBean
import io.nekohasekai.sagernet.fmt.mieru.buildMieruConfig
import io.nekohasekai.sagernet.fmt.naive.NaiveBean
import io.nekohasekai.sagernet.fmt.naive.buildNaiveConfig
import io.nekohasekai.sagernet.fmt.trojan_go.TrojanGoBean
import io.nekohasekai.sagernet.fmt.trojan_go.buildTrojanGoConfig
import io.nekohasekai.sagernet.fmt.wireguard.WireGuardBean
import io.nekohasekai.sagernet.fmt.wireguard.awgParameterNames
import io.nekohasekai.sagernet.ktx.*
import io.nekohasekai.sagernet.plugin.PluginManager
import kotlinx.coroutines.*
import libcore.BoxInstance
import libcore.AmneziaWGInstance
import libcore.Libcore
import moe.matsuri.nb4a.net.LocalResolverImpl
import java.io.File
import io.nekohasekai.sagernet.core.CoreRuntime

abstract class BoxInstance(
    val profile: ProxyEntity,
    private val rootInboundBackend: RootInboundBackend = RootInboundBackend.TUN,
    private val rootRouteSnapshot: io.nekohasekai.sagernet.route.RootRouteBuildSnapshot? = null,
    private val persistBuildMetadata: Boolean = true,
) : AbstractInstance {

    private val diagnosticId = Integer.toHexString(System.identityHashCode(this))
    lateinit var config: ConfigBuildResult
    lateinit var box: BoxInstance

    val pluginPath = hashMapOf<String, PluginManager.InitResult>()
    val pluginConfigs = hashMapOf<Int, Pair<Int, String>>()
    val externalInstances = hashMapOf<Int, AbstractInstance>()
    // AWG 本地回环 SOCKS 桥（App 进程测试/非 Root 路径；Root 主路径由
    // rootbox 进程内托管，见 libcore/root_amneziawg.go）。prepare 桥在
    // launch 后由 awaitAmneziaWGHandshake 等握手；非 prepare 桥惰性建隧道。
    protected val hasAmneziaWG get() = config.externalIndex.any { it.amneziaWG.isNotEmpty() }
    private val amneziaWGAdapters = linkedMapOf<Int, AbstractInstance>()
    private val amneziaWGHandshakes = mutableListOf<AmneziaWGInstance>()
    open lateinit var processes: GuardedProcessPool
    private var cacheFiles = ArrayList<File>()
    fun isInitialized(): Boolean {
        return ::config.isInitialized && ::box.isInitialized
    }

    protected fun initPlugin(name: String): PluginManager.InitResult {
        return pluginPath.getOrPut(name) { PluginManager.init(name)!! }
    }

    protected open fun buildConfig() {
        config = buildConfig(profile, rootInboundBackend = rootInboundBackend, rootRouteSnapshot = rootRouteSnapshot)
        if (persistBuildMetadata) DataStore.mixedInboundAuthed = DataStore.mixedInboundNeedsAuth
    }

    protected open suspend fun loadConfig() {
        // @author 雾晚: root TUN runs the core in a privileged process, not through VpnService.
        if (CoreRuntime.available && DataStore.serviceMode != Key.MODE_ROOT) {
            box = Libcore.newSingBoxInstance(config.config, LocalResolverImpl)
        }
    }

    open suspend fun init() {
        buildConfig()
        for ((chain, amneziaWG) in config.externalIndex) {
            chain.entries.forEachIndexed { index, (port, profile) ->
                when (val bean = profile.requireBean()) {
                    is WireGuardBean -> {
                        val adapter = amneziaWG[port]
                        if (adapter != null) {
                            amneziaWGAdapters[port] = object : AbstractInstance {
                                private var instance: AmneziaWGInstance? = null

                                override fun launch() {
                                    if (instance != null) return
                                    // 本地测速会话自带 box 且未初始化完成时只监听不急切建隧道，
                                    // 首个连接再触发；已初始化（正式 launch）才按 prepare 急切建。
                                    val prepare = adapter.prepare && this@BoxInstance.isInitialized()
                                    val started = try {
                                        CoreRuntime.startAmneziaWG(adapter.config, port, adapter.password, prepare)
                                    } catch (e: Exception) {
                                        val message = amneziaWGError(e.message) ?: throw e
                                        Logs.w("AmneziaWG setup failed: $message")
                                        throw IllegalArgumentException(message)
                                    }
                                    instance = started
                                    if (prepare) amneziaWGHandshakes.add(started)
                                }

                                override fun close() {
                                    instance?.close()
                                    instance = null
                                }
                            }
                        }
                    }

                    is TrojanGoBean -> {
                        initPlugin("trojan-go-plugin")
                        pluginConfigs[port] = profile.type to bean.buildTrojanGoConfig(port)
                    }

                    is MieruBean -> {
                        initPlugin("mieru-plugin")
                        pluginConfigs[port] = profile.type to bean.buildMieruConfig(port)
                    }

                    is NaiveBean -> {
                        initPlugin("naive-plugin")
                        pluginConfigs[port] = profile.type to bean.buildNaiveConfig(port)
                    }

                    is HysteriaBean -> {
                        initPlugin("hysteria-plugin")
                        pluginConfigs[port] = profile.type to bean.buildHysteria1Config(port) {
                            File(
                                app.cacheDir, "hysteria_" + SystemClock.elapsedRealtime() + ".ca"
                            ).apply {
                                parentFile?.mkdirs()
                                cacheFiles.add(this)
                            }
                        }
                    }
                }
            }
        }
        loadConfig()
    }

    protected fun launchExternal() {
        // TODO move, this is not box
        val cacheDir = File(SagerNet.application.cacheDir, "tmpcfg")
        cacheDir.mkdirs()

        for ((chain) in config.externalIndex) {
            chain.entries.forEachIndexed { index, (port, profile) ->
                val bean = profile.requireBean()
                val needChain = index != chain.size - 1
                val (profileType, config) = pluginConfigs[port] ?: (0 to "")

                when {
                    amneziaWGAdapters.containsKey(port) -> {
                        // box 已初始化时等正式 launch() 在 box.start() 后再启桥，
                        // 避免首包早于映射入站监听而丢失；未初始化（本地测速
                        // 会话自带 box）则在这里先把监听建起来。
                        if (!isInitialized()) amneziaWGAdapters.getValue(port).launch()
                    }

                    externalInstances.containsKey(port) -> {
                        externalInstances[port]!!.launch()
                    }

                    bean is TrojanGoBean -> {
                        val configFile = File(
                            cacheDir, "trojan_go_" + SystemClock.elapsedRealtime() + ".json"
                        )
                        configFile.parentFile?.mkdirs()
                        configFile.writeText(config)
                        cacheFiles.add(configFile)

                        val commands = mutableListOf(
                            initPlugin("trojan-go-plugin").path, "-config", configFile.absolutePath
                        )

                        processes.start(commands)
                    }

                    bean is MieruBean -> {
                        val configFile = File(
                            cacheDir, "mieru_" + SystemClock.elapsedRealtime() + ".json"
                        )

                        configFile.parentFile?.mkdirs()
                        configFile.writeText(config)
                        cacheFiles.add(configFile)

                        val envMap = mutableMapOf<String, String>()
                        envMap["MIERU_CONFIG_JSON_FILE"] = configFile.absolutePath
                        envMap["MIERU_PROTECT_PATH"] = "protect_path"

                        val commands = mutableListOf(
                            initPlugin("mieru-plugin").path, "run",
                        )

                        processes.start(commands, envMap)
                    }

                    bean is NaiveBean -> {
                        val configFile = File(
                            cacheDir, "naive_" + SystemClock.elapsedRealtime() + ".json"
                        )

                        configFile.parentFile?.mkdirs()
                        configFile.writeText(config)
                        cacheFiles.add(configFile)

                        val envMap = mutableMapOf<String, String>()

                        if (bean.certificates.isNotBlank()) {
                            val certFile = File(
                                cacheDir, "naive_" + SystemClock.elapsedRealtime() + ".crt"
                            )

                            certFile.parentFile?.mkdirs()
                            certFile.writeText(bean.certificates)
                            cacheFiles.add(certFile)

                            envMap["SSL_CERT_FILE"] = certFile.absolutePath
                        }

                        val commands = mutableListOf(
                            initPlugin("naive-plugin").path, configFile.absolutePath
                        )

                        processes.start(commands, envMap)
                    }

                    bean is HysteriaBean -> {
                        val configFile = File(
                            cacheDir, "hysteria_" + SystemClock.elapsedRealtime() + ".json"
                        )

                        configFile.parentFile?.mkdirs()
                        configFile.writeText(config)
                        cacheFiles.add(configFile)

                        val commands = mutableListOf(
                            initPlugin("hysteria-plugin").path,
                            // @author 雾晚: Hysteria v1 的 --no-check 是
                            // "disable update check"（关闭版本更新检查），不是 TLS
                            // 证书校验开关。保留它可避免运行时外联；证书校验由
                            // allowInsecure / globalAllowInsecure 控制，默认启用。
                            "--no-check",
                            "--config",
                            configFile.absolutePath,
                            "--log-level",
                            when (DataStore.logLevel) {
                                0 -> "panic"
                                1 -> "warn"
                                2 -> "info"
                                3 -> "debug"
                                4 -> "trace"
                                else -> "info"
                            },
                            "client"
                        )

                        if (bean.protocol == HysteriaBean.PROTOCOL_FAKETCP) {
                            commands.addAll(0, listOf("su", "-c"))
                        }

                        processes.start(commands)
                    }
                }
            }
        }
    }

    override fun launch() {
        launchExternal()
        Logs.i(
            "BoxLifecycleTrace androidId=$diagnosticId profileId=${profile.id} " +
                "stage=start begin"
        )
        try {
            box.start()
            // PersistentKeepalive sends the first handshake on device.Up(). Wait for the
            // loopback UDP mapping to be listening or the first packet is lost until retry.
            amneziaWGAdapters.values.forEach { it.launch() }
            runCatching { StrategySnapshotHelper.applyPersistedPin(this) }
            Logs.i(
                "BoxLifecycleTrace androidId=$diagnosticId profileId=${profile.id} " +
                    "stage=start success"
            )
        } catch (error: Throwable) {
            Logs.w(
                "BoxLifecycleTrace androidId=$diagnosticId profileId=${profile.id} " +
                    "stage=start failed type=${error.javaClass.name} message=${error.message}"
            )
            throw error
        }
    }

    @Suppress("EXPERIMENTAL_API_USAGE")
    override fun close() {
        var closeError: Throwable? = null
        fun recordCloseError(error: Throwable) {
            if (closeError == null) {
                closeError = error
            } else if (closeError !== error) {
                closeError?.addSuppressed(error)
            }
        }

        for ((port, instance) in amneziaWGAdapters) {
            runCatching { instance.close() }.onFailure { error ->
                Logs.w(
                    "BoxLifecycleTrace androidId=$diagnosticId profileId=${profile.id} " +
                        "stage=close-external failed port=$port " +
                        "type=${error.javaClass.name} message=${error.message}"
                )
                recordCloseError(error)
            }
        }
        amneziaWGHandshakes.clear()

        for ((port, instance) in externalInstances) {
            runCatching { instance.close() }.onFailure { error ->
                Logs.w(
                    "BoxLifecycleTrace androidId=$diagnosticId profileId=${profile.id} " +
                        "stage=close-external failed port=$port " +
                        "type=${error.javaClass.name} message=${error.message}"
                )
                recordCloseError(error)
            }
        }

        cacheFiles.removeAll { it.delete(); true }

        if (::processes.isInitialized) {
            runCatching { runBlocking { processes.closeAndJoin() } }.onFailure { error ->
                Logs.w(
                    "BoxLifecycleTrace androidId=$diagnosticId profileId=${profile.id} " +
                        "stage=close-processes failed " +
                        "type=${error.javaClass.name} message=${error.message}"
                )
                recordCloseError(error)
            }
        }

        if (::box.isInitialized) {
            Logs.i(
                "BoxLifecycleTrace androidId=$diagnosticId profileId=${profile.id} " +
                    "stage=close begin"
            )
            try {
                box.close()
                Logs.i(
                    "BoxLifecycleTrace androidId=$diagnosticId profileId=${profile.id} " +
                        "stage=close success"
                )
            } catch (error: Throwable) {
                Logs.w(
                    "BoxLifecycleTrace androidId=$diagnosticId profileId=${profile.id} " +
                        "stage=close failed type=${error.javaClass.name} message=${error.message}"
                )
                recordCloseError(error)
            }
        }

        closeError?.let { throw it }
    }

    private fun amneziaWGError(message: String?): String? {
        val reason = message?.substringAfter("AmneziaWG: ", "") ?: return null
        val field = reason.removePrefix("invalid ")
        // Never put key material or arbitrary parameter values in the error shown by the UI.
        return when (reason) {
            "invalid private_key" -> app.getString(R.string.amneziawg_invalid_field, "PrivateKey")
            "invalid public_key" -> app.getString(R.string.amneziawg_invalid_field, "PublicKey")
            "invalid preshared_key" -> app.getString(R.string.amneziawg_invalid_field, "PresharedKey")
            "invalid MTU" -> app.getString(R.string.amneziawg_invalid_field, "MTU")
            "invalid local address", "missing local address" -> app.getString(R.string.amneziawg_invalid_field, "Address")
            "invalid port or persistent keepalive" -> app.getString(R.string.amneziawg_invalid_port)
            "nonzero WireGuard reserved bytes are unsupported" -> app.getString(R.string.amneziawg_reserved)
            "invalid tunnel parameters", "unrecognized tunnel parameter" -> app.getString(R.string.amneziawg_invalid_parameters)
            else -> if (field in awgParameterNames) app.getString(R.string.amneziawg_invalid_field, field) else null
        }
    }

    suspend fun awaitAmneziaWGHandshake(timeoutMillis: Int) = coroutineScope {
        amneziaWGHandshakes.toList().map { instance ->
            async(Dispatchers.IO) {
                // One tunnel per peer. Retransmits are scheduled by the AWG engine.
                val start = SystemClock.elapsedRealtime()
                var loggedRetry = false
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val status = instance.pollHandshake()
                    val elapsed = SystemClock.elapsedRealtime() - start
                    if (status == "confirmed") {
                        Logs.i("AmneziaWG handshake confirmed after ${elapsed}ms")
                        break
                    }
                    val pending = status == "pending" || status == "pending_tx" || status == "pending_rx"
                    if (!pending || elapsed >= timeoutMillis) {
                        Logs.w("AmneziaWG handshake stopped stage=$status elapsedMs=$elapsed")
                        val reason = when (status) {
                            "pending" -> R.string.amneziawg_no_send
                            "pending_tx" -> R.string.amneziawg_no_reply
                            "pending_rx" -> R.string.amneziawg_handshake_failed
                            else -> R.string.amneziawg_state_failed
                        }
                        error(app.getString(reason))
                    }
                    if (!loggedRetry && elapsed >= 5000L) {
                        Logs.i("AmneziaWG waiting for handshake stage=$status elapsedMs=$elapsed")
                        loggedRetry = true
                    }
                    delay(minOf(125L, timeoutMillis - elapsed))
                }
            }
        }.awaitAll()
    }

}
