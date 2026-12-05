// @author 雾晚
package moe.matsuri.nb4a

import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.system.OsConstants
import android.os.Build
import android.os.Build.VERSION_CODES
import android.os.SystemClock
import androidx.annotation.RequiresApi
import io.nekohasekai.sagernet.SagerNet
import io.nekohasekai.sagernet.bg.ServiceNotification
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.database.SagerDatabase
import io.nekohasekai.sagernet.ktx.Logs
import io.nekohasekai.sagernet.ktx.app
import io.nekohasekai.sagernet.utils.DefaultNetworkListener
import io.nekohasekai.sagernet.utils.PackageCache
import kotlinx.coroutines.runBlocking
import libcore.BoxPlatformInterface
import libcore.InterfaceUpdateListener
import libcore.Libcore
import libcore.NB4AInterface
import libcore.NetworkInterfaceIterator
import libcore.StringIterator
import java.net.Inet6Address
import java.util.Collections
import java.util.WeakHashMap
import java.net.InetSocketAddress
import java.net.InterfaceAddress
import java.net.NetworkInterface
import libcore.NetworkInterface as LibcoreNetworkInterface
import io.nekohasekai.sagernet.core.CoreRuntime

class NativeInterface : BoxPlatformInterface, NB4AInterface {

    companion object {
        @Volatile
        private var instance: NativeInterface? = null

        fun clearInterfaceCache() {
            val inst = instance ?: return
            inst.cachedInterfaces = null
            inst.lastInterfaceFetchTime = 0L
        }
    }

    init {
        instance = this
    }

    //  libbox interface

    // @author 雾晚: App cores are probe-only; TUN is owned by the Root module.
    override fun autoDetectInterfaceControl(fd: Int) {
        val network = SagerNet.underlyingNetwork ?: return
        // fromFd duplicates the descriptor; closing it never closes the core-owned socket.
        android.os.ParcelFileDescriptor.fromFd(fd).use { network.bindSocket(it.fileDescriptor) }
    }
    override fun openTun(singTunOptionsJson: String, tunPlatformOptionsJson: String): Long =
        error("TUN can only be opened by the Root module")

    override fun useProcFS(): Boolean {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.Q
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    override fun findConnectionOwner(
        ipProto: Int, srcIp: String, srcPort: Int, destIp: String, destPort: Int
    ): Int {
        return SagerNet.connectivity.getConnectionOwnerUid(
            ipProto, InetSocketAddress(srcIp, srcPort), InetSocketAddress(destIp, destPort)
        )
    }

    override fun packageNameByUid(uid: Int): String {
        PackageCache.awaitLoadSync()

        if (uid in 0..1000) {
            return "android"
        }

        val packageNames = PackageCache[uid]
        // The bridge keeps its String ABI; newline carries every shared-UID package.
        if (packageNames.isNotEmpty()) return packageNames.sorted().joinToString("\n")

        error("unknown uid $uid")
    }

    override fun uidByPackageName(packageName: String): Int {
        PackageCache.awaitLoadSync()
        return PackageCache[packageName] ?: 0
    }

    // TODO: 'getter for connectionInfo: WifiInfo!' is deprecated
    override fun wifiState(): String {
        val wifiManager =
            app.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        val connectionInfo = wifiManager.connectionInfo
        return "${connectionInfo.ssid},${connectionInfo.bssid}"
    }

    // 默认接口监视器（sing-box 官方内核强制平台提供）。
    // 复用 DefaultNetworkListener：registerBestMatchingNetworkCallback 避开 VPN 接口，
    // 报告的是物理默认网络（WiFi/蜂窝）。

    override fun startDefaultInterfaceMonitor(listener: InterfaceUpdateListener?) {
        if (listener == null) return
        // 必须同步注册：官方内核拨号时 DefaultInterface()==nil 会秒报
        // "no available network interface"（见 libcore/interface_monitor.go 批注）。
        // 原先 runOnDefaultDispatcher 异步注册，测试盒 box.Start() 后立刻拨号，
        // 首拨几乎必然抢在首次回调之前 → 批量测速大面积"超时"。
        // DefaultNetworkListener.start 会等待 actor 处理 Start；缓存命中时还会等待
        // 首次回调及 Go updateDefaultInterface 完成后才返回（Go 线程短暂阻塞，可接受）。
        runBlocking {
            DefaultNetworkListener.start(listener) { network ->
                SagerNet.underlyingNetwork = network
                checkDefaultInterfaceUpdate(listener, network)
            }
        }
    }

    override fun closeDefaultInterfaceMonitor(listener: InterfaceUpdateListener?) {
        if (listener == null) return
        // 与 start 对称同步化，避免 box.Close 后监听者残留/时序错乱。
        runBlocking {
            DefaultNetworkListener.stop(listener)
        }
    }

    // 每个监听器（box）的上报状态：用于 Info 去重 + 风暴计数诊断。
    // WeakHashMap 键为 gomobile 代理对象，box close 后不泄漏。
    private class IfaceReportState {
        var name: String? = null
        var index: Int = Int.MIN_VALUE
        var network: Network? = null
        var suppressed: Int = 0
        var lastCheckTime: Long = 0L
        var ssid: String? = null; /* preview.17: 跟踪 IP 地址变化，同一接口 DHCP 续租换 IP 时需上报 */ var addresses: String? = null
    }

    private val ifaceReportStates = Collections.synchronizedMap(
        WeakHashMap<InterfaceUpdateListener, IfaceReportState>()
    )

    private fun reportState(listener: InterfaceUpdateListener): IfaceReportState =
        synchronized(ifaceReportStates) {
            ifaceReportStates.getOrPut(listener) { IfaceReportState() }
        }

    // 从 NetworkCapabilities 提取 Wi-Fi SSID（API 29+）。需要位置权限，
    // 无权限或非 Wi-Fi 网络时返回 null，调用方跳过 SSID 跟踪。
    private fun extractSSID(network: Network): String? {
        return try {
            val caps = SagerNet.connectivity.getNetworkCapabilities(network) ?: return null
            if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) return null
            val transportInfo = caps.transportInfo ?: return null
            // Android Q+ transportInfo 为 WifiInfo
            val ssid = try {
                val method = transportInfo.javaClass.getMethod("getSSID")
                method.invoke(transportInfo) as? String
            } catch (_: Exception) { null }
            ssid?.trim('"')?.takeIf { it.isNotEmpty() && it != "<unknown ssid>" }
        } catch (_: SecurityException) {
            null // 无位置权限
        } catch (_: Exception) {
            null
        }
    }

    private fun updateSSIDIfChanged(
        listener: InterfaceUpdateListener,
        state: IfaceReportState,
        network: Network,
    ) {
        val ssid = extractSSID(network) ?: return
        if (state.ssid == ssid) return
        val old = state.ssid
        state.ssid = ssid
        Logs.i("checkDefaultInterfaceUpdate SSID changed ${old} -> ${ssid}, notifying Go")
        try {
            listener.updateSSID(ssid)
        } catch (e: Exception) {
            Logs.w("updateSSID failed: $e")
        }
    }

    private fun checkDefaultInterfaceUpdate(listener: InterfaceUpdateListener, network: Network?) {
        // 诊断：入口线程 + 全程耗时（验证事件链是否跑在主线程、单次事件成本）
        val start = SystemClock.elapsedRealtime()
        Logs.d("checkDefaultInterfaceUpdate enter network=$network thread=${Thread.currentThread().name}")
        // 同步「网络变化时重置出站」开关到 Go：控制 name/index 变化时是否
        // callback → 官方 ResetNetwork（见 libcore/interface_monitor.go）。
        if (CoreRuntime.available) Libcore.setNetworkChangeResetConnections(DataStore.networkChangeResetConnections)
        val state = reportState(listener)
        if (network == null) {
            Logs.i("checkDefaultInterfaceUpdate network=null -> clear default interface suppressedSinceLast=${state.suppressed} elapsed=${SystemClock.elapsedRealtime() - start}ms")
            state.name = null
            state.index = Int.MIN_VALUE
            state.network = null; state.addresses = null; state.ssid = null
            state.suppressed = 0
            state.lastCheckTime = 0L
            cachedInterfaces = null
            listener.updateDefaultInterface("", -1)
            return
        }
        val now = SystemClock.elapsedRealtime()
        /* preview.17: 移除 500ms 节流 */
        state.lastCheckTime = now
        // LinkProperties / NetworkInterface 可能短暂未就绪，参考 husi/SFA 重试
        repeat(10) { attempt ->
            val linkProperties = SagerNet.connectivity.getLinkProperties(network)
            if (linkProperties == null) {
                Logs.d("checkDefaultInterfaceUpdate attempt=${attempt + 1} linkProperties=null network=$network")
                Thread.sleep(100)
                return@repeat
            }
            val interfaceIndex = try {
                NetworkInterface.getByName(linkProperties.interfaceName).index
            } catch (e: Exception) {
                Logs.d("checkDefaultInterfaceUpdate attempt=${attempt + 1} getByName failed name=${linkProperties.interfaceName}: $e")
                Thread.sleep(100)
                return@repeat
            }
            /* preview.17: 接口名未变时也需检查 IP/SSID 变化 */ val currentAddresses = linkProperties.linkAddresses.mapNotNull { it.address.hostAddress }.sorted().joinToString(","); val addressesChanged = currentAddresses != state.addresses; val currentSsid = extractSSID(network); val ssidChanged = currentSsid != null && currentSsid != state.ssid; // 结果与上次完全相同（接口名、索引、网络、IP、SSID 均未变）：短路，不调 Go。
            // Go 侧 unchanged 路径本就只是 UpdateInterfaces 刷缓存后 skip ResetNetwork，
            // 不上报零语义损失（下次真实变化时全链照跑、缓存照刷）。
            // 批量测速时每个 test box 挂一个监听器，onCapabilitiesChanged 风暴 ×
            // N 个 box × (JNI + Go UpdateInterfaces 全量枚举) 曾把主线程按秒阻塞。
            if (state.name == linkProperties.interfaceName && state.index == interfaceIndex && state.network == network && !addressesChanged && !ssidChanged) {
                state.suppressed++
                if (state.suppressed == 1 || state.suppressed % 20 == 0) {
                    Logs.d("checkDefaultInterfaceUpdate duplicate #${state.suppressed} name=${linkProperties.interfaceName} index=$interfaceIndex network=$network elapsed=${SystemClock.elapsedRealtime() - start}ms (unchanged, skip Go)")
                }
                return
            }
            Logs.i("checkDefaultInterfaceUpdate ok name=${linkProperties.interfaceName} index=$interfaceIndex network=$network attempt=${attempt + 1} suppressedSinceLast=${state.suppressed} elapsed=${SystemClock.elapsedRealtime() - start}ms thread=${Thread.currentThread().name}")
            state.name = linkProperties.interfaceName
            state.index = interfaceIndex
            state.network = network
            state.suppressed = 0
            clearInterfaceCache()
            listener.updateDefaultInterface(linkProperties.interfaceName, interfaceIndex)
            // SSID 跟踪：同接口切 Wi-Fi（如双频合一 2.4G/5G）时 name/index 不变，
            // 需通知 Go 侧触发 ResetNetwork。无位置权限时返回 null，跳过。
            updateSSIDIfChanged(listener, state, network)
            return
        }
        Logs.w("checkDefaultInterfaceUpdate exhausted retries network=$network -> clear default interface suppressedSinceLast=${state.suppressed} elapsed=${SystemClock.elapsedRealtime() - start}ms")
        state.name = null
        state.index = Int.MIN_VALUE
        state.network = null; state.addresses = null; state.ssid = null
        state.suppressed = 0
        clearInterfaceCache()
        listener.updateDefaultInterface("", -1)
    }

    // 平台网络接口枚举（sing-box 官方内核拨号路径强制要求，否则报 no available network interface）。
    // 参考 husi AndroidPlatformInterface.getInterfaces。

    private var cachedInterfaces: List<LibcoreNetworkInterface>? = null
    private var lastInterfaceFetchTime = 0L

    override fun getInterfaces(): NetworkInterfaceIterator {
        val now = SystemClock.elapsedRealtime()
        val cached = cachedInterfaces
        if (cached != null && now - lastInterfaceFetchTime < 1000L) {
            return InterfaceArray(cached.iterator(), cached.size)
        }
        @Suppress("DEPRECATION") val networks = SagerNet.connectivity.allNetworks
        val networkInterfaces = NetworkInterface.getNetworkInterfaces().toList()
        val interfaces = mutableListOf<LibcoreNetworkInterface>()
        for (network in networks) {
            val linkProperties = SagerNet.connectivity.getLinkProperties(network) ?: continue
            val networkCapabilities = SagerNet.connectivity.getNetworkCapabilities(network) ?: continue
            val boxInterface = LibcoreNetworkInterface()
            boxInterface.name = linkProperties.interfaceName
            val networkInterface = networkInterfaces.find { it.name == boxInterface.name } ?: continue
            boxInterface.dnsServer = linkProperties.dnsServers.mapNotNull { it.hostAddress }
                .let { it.toStringIterator(it.size) }
            boxInterface.type = when {
                // @author 雾晚 (B 路线): 瘦版没有核心，接口类型常量所在类不可加载，回落 0(unknown)。
                networkCapabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> if (CoreRuntime.available) Libcore.InterfaceTypeWIFI else 0
                networkCapabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> if (CoreRuntime.available) Libcore.InterfaceTypeCellular else 0
                networkCapabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> if (CoreRuntime.available) Libcore.InterfaceTypeEthernet else 0
                else -> if (CoreRuntime.available) Libcore.InterfaceTypeOther else 0
            }
            boxInterface.index = networkInterface.index
            runCatching { boxInterface.mtu = networkInterface.mtu }
                .onFailure { Logs.w("failed to get mtu for interface ${boxInterface.name}: $it") }
            boxInterface.addresses = networkInterface.interfaceAddresses.map { it.toPrefix() }
                .let { it.toStringIterator(it.size) }
            var dumpFlags = 0
            if (networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
                dumpFlags = OsConstants.IFF_UP or OsConstants.IFF_RUNNING
            }
            if (networkInterface.isLoopback) dumpFlags = dumpFlags or OsConstants.IFF_LOOPBACK
            if (networkInterface.isPointToPoint) dumpFlags = dumpFlags or OsConstants.IFF_POINTOPOINT
            if (networkInterface.supportsMulticast()) dumpFlags = dumpFlags or OsConstants.IFF_MULTICAST
            boxInterface.flags = dumpFlags
            boxInterface.metered =
                !networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
            interfaces.add(boxInterface)
        }
        cachedInterfaces = interfaces
        lastInterfaceFetchTime = now
        return InterfaceArray(interfaces.iterator(), interfaces.size)
    }

    private class InterfaceArray(
        private val iterator: Iterator<LibcoreNetworkInterface>,
        private val size: Int,
    ) : NetworkInterfaceIterator {
        override fun hasNext(): Boolean = iterator.hasNext()
        override fun next(): LibcoreNetworkInterface = iterator.next()
        override fun length(): Int = size
    }

    // nb4a interface

    override fun useOfficialAssets(): Boolean {
        return DataStore.rulesProvider == 0
    }

    override fun selector_OnProxySelected(selectorTag: String, tag: String) {
        val currentGroup = DataStore.currentGroup()
        val validTags = setOf("proxy", currentGroup.name?.trim() ?: "")
        if (selectorTag !in validTags && selectorTag != "proxy") {
            Logs.d("other selector: $selectorTag")
            return
        }
        CoreRuntime.resetAllConnections()
        DataStore.baseService?.apply {
            SagerNet.application.applicationScope.launch(Dispatchers.Default) {
                val id = data.proxy!!.config.profileTagMap
                    .filterValues { it == tag }.keys.firstOrNull() ?: -1
                val ent = SagerDatabase.proxyDao.getById(id) ?: return@launch
                // traffic & title
                data.proxy?.apply {
                    looper?.selectMain(id)
                    displayProfileName = ServiceNotification.genTitle(ent)
                    data.notification?.postNotificationProfile(ent)
                }
                // post binder
                data.binder.broadcast { b ->
                    b.cbSelectorUpdate(id)
                }
            }
        }
    }

}

private fun Iterable<String>.toStringIterator(size: Int): StringIterator {
    return object : StringIterator {
        private val it = iterator()
        override fun hasNext(): Boolean = it.hasNext()
        override fun next(): String = it.next()
        override fun length(): Int = size
    }
}

private fun InterfaceAddress.toPrefix(): String {
    return if (address is Inet6Address) {
        "${Inet6Address.getByAddress(address.address).hostAddress}/${networkPrefixLength}"
    } else {
        "${address.hostAddress}/${networkPrefixLength}"
    }
}
