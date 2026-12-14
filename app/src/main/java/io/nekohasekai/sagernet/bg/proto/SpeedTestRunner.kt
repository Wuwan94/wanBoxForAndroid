// @author 雾晚
package io.nekohasekai.sagernet.bg.proto

import io.nekohasekai.sagernet.BuildConfig
import io.nekohasekai.sagernet.bg.GuardedProcessPool
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.database.ProxyEntity
import io.nekohasekai.sagernet.fmt.buildConfig
import io.nekohasekai.sagernet.ktx.Logs
import io.nekohasekai.sagernet.ktx.readableMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import libcore.Libcore
import libcore.SpeedTestResult
import libcore.SpeedTestSession
import moe.matsuri.nb4a.net.LocalResolverImpl
import kotlin.coroutines.coroutineContext
import io.nekohasekai.sagernet.core.CoreRuntime

data class SpeedTestSnapshot(
    val profileId: Long,
    val profileName: String,
    val mode: String,
    val stage: String,
    val downloadBitsPerSecond: Long = 0,
    val uploadBitsPerSecond: Long = 0,
    val downloadBytes: Long = 0,
    val uploadBytes: Long = 0,
    val latencyMs: Long = 0,
    val serverName: String = "",
    val serverCountry: String = "",
    val error: String = "",
    val cancelled: Boolean = false,
    val done: Boolean = false,
)

internal fun completedSpeedTestCount(index: Int, total: Int, done: Boolean): Int {
    if (total <= 0) return 0
    return (index + if (done) 1 else 0).coerceIn(0, total)
}

interface SpeedTestNodeSession : AutoCloseable {
    suspend fun run(onSample: (SpeedTestSnapshot) -> Unit): SpeedTestSnapshot
    fun cancel()
}

class SpeedTestQueueRunner<T>(
    private val sessionFactory: (T) -> SpeedTestNodeSession,
    private val failureSnapshot: (T, Exception) -> SpeedTestSnapshot,
) {
    @Volatile
    private var currentSession: SpeedTestNodeSession? = null

    suspend fun run(
        profiles: List<T>,
        onSample: (index: Int, total: Int, sample: SpeedTestSnapshot) -> Unit,
    ): List<SpeedTestSnapshot> {
        val results = ArrayList<SpeedTestSnapshot>(profiles.size)
        profiles.forEachIndexed { index, profile ->
            coroutineContext.ensureActive()
            val session = sessionFactory(profile)
            currentSession = session
            try {
                results += session.run { onSample(index, profiles.size, it) }
            } catch (e: CancellationException) {
                session.cancel()
                throw e
            } catch (e: Exception) {
                val failed = failureSnapshot(profile, e)
                onSample(index, profiles.size, failed)
                results += failed
            } finally {
                runCatching { session.close() }.onFailure { Logs.w(it) }
                currentSession = null
            }
        }
        return results
    }

    fun cancel() {
        currentSession?.cancel()
    }

    companion object {
        const val STAGE_PENDING = "pending"
        const val STAGE_DISCOVERY = "discovery"
        const val STAGE_LATENCY = "latency"
        const val STAGE_DOWNLOAD = "download"
        const val STAGE_UPLOAD = "upload"
        const val STAGE_COMPLETE = "complete"
        const val STAGE_CANCELLED = "cancelled"
        const val STAGE_ERROR = "error"
    }
}

class AndroidSpeedTestSession(profile: ProxyEntity) : BoxInstance(profile), SpeedTestNodeSession {
    @Volatile
    private var nativeSession: SpeedTestSession? = null

    override fun buildConfig() {
        config = buildConfig(profile, true)
    }

    override suspend fun loadConfig() = Unit

    override suspend fun run(onSample: (SpeedTestSnapshot) -> Unit): SpeedTestSnapshot {
        // B5（N1）：瘦管理器没有内嵌核心，测速改走 Root 侧短生命周期测试会话，
        // 不启动插件进程、不经过 CoreRuntime.requireAvailable。
        if (!CoreRuntime.available) return runRootTestSession(onSample)
        processes = GuardedProcessPool { error ->
            Logs.w("SpeedTest plugin failed for ${profile.displayName()}: ${error.readableMessage}")
            nativeSession?.cancel()
        }
        init()
        launchExternal()
        if (processes.processCount > 0) delay(500)
        if (BuildConfig.DEBUG) Logs.d("Core configuration prepared (credentials omitted)")

        // @author 雾晚 (B 路线): 测速在进程内起核心，瘦版不支持。
        CoreRuntime.requireAvailable("测速")
        val session = Libcore.newSpeedTestSession(
            profile.id.toString(),
            config.config,
            LocalResolverImpl,
            DataStore.speedTestMode,
            DataStore.speedTestTimeoutMs,
            DataStore.speedTestServerListURL,
            DataStore.speedTestFallbackServerListURL,
            DataStore.simpleDownloadURL,
        )
        nativeSession = session
        try {
            session.start()
            while (true) {
                coroutineContext.ensureActive()
                val snapshot = session.result.toSnapshot()
                onSample(snapshot)
                if (snapshot.done) return snapshot
                delay(SAMPLE_INTERVAL_MS)
            }
        } catch (e: CancellationException) {
            session.cancel()
            throw e
        }
    }

    // B5（N1）：Root 侧测速。只生成最小测试配置（forTest=true），插件二进制
    // 出站不支持，直接以 speed_test_plugin_unsupported 拒绝，由
    // SpeedTestQueueRunner 转成失败快照。AWG 外部跳例外：桥配置经边车下发，
    // rootbox 惰性建隧道。Root 会话是阻塞式调用：
    // 先发一个 pending 采样，再发最终快照。
    private suspend fun runRootTestSession(onSample: (SpeedTestSnapshot) -> Unit): SpeedTestSnapshot {
        buildConfig()
        val pluginUnsupported = config.externalIndex.any { entity ->
            entity.chain.values.any { candidate -> candidate.wgBean?.isAwg != true }
        }
        if (pluginUnsupported) throw java.io.IOException("speed_test_plugin_unsupported")
        onSample(
            SpeedTestSnapshot(
                profileId = profile.id,
                profileName = profile.displayName(),
                mode = DataStore.speedTestMode,
                stage = SpeedTestQueueRunner.STAGE_PENDING,
            ),
        )
        val result = io.nekohasekai.sagernet.bg.RootModuleClient.speedTest(
            profile.id,
            config.config,
            DataStore.speedTestMode,
            DataStore.speedTestTimeoutMs,
            DataStore.speedTestServerListURL,
            DataStore.speedTestFallbackServerListURL,
            DataStore.simpleDownloadURL,
            io.nekohasekai.sagernet.bg.RootModuleClient.amneziaWGSidecarJson(config.externalIndex),
        )
        val snapshot = result.toSnapshot(profile)
        onSample(snapshot)
        return snapshot
    }

    override fun cancel() {
        nativeSession?.cancel()
    }

    override fun close() {
        runCatching { nativeSession?.close() }.onFailure { Logs.w(it) }
        nativeSession = null
        super.close()
    }

    private fun SpeedTestResult.toSnapshot() = SpeedTestSnapshot(
        profileId = profile.id,
        profileName = profile.displayName(),
        mode = mode,
        stage = stage,
        downloadBitsPerSecond = downloadBitsPerSecond,
        uploadBitsPerSecond = uploadBitsPerSecond,
        downloadBytes = downloadBytes,
        uploadBytes = uploadBytes,
        latencyMs = latencyMs,
        serverName = serverName.orEmpty(),
        serverCountry = serverCountry.orEmpty(),
        error = error.orEmpty(),
        cancelled = cancelled,
        done = done,
    )

    private companion object {
        const val SAMPLE_INTERVAL_MS = 100L
    }
}

// B5（N1）：Root 侧速度测试结果映射为 UI 快照。字段名与
// libcore.SpeedTestResult 的 Go 字段名一致（无 JSON tag），见 RootModuleClient.speedTest。
internal fun io.nekohasekai.sagernet.bg.RootSpeedTestResult.toSnapshot(profile: ProxyEntity) =
    SpeedTestSnapshot(
        profileId = profile.id,
        profileName = profile.displayName(),
        mode = mode,
        stage = stage,
        downloadBitsPerSecond = downloadBitsPerSecond,
        uploadBitsPerSecond = uploadBitsPerSecond,
        downloadBytes = downloadBytes,
        uploadBytes = uploadBytes,
        latencyMs = latencyMs,
        serverName = serverName,
        serverCountry = serverCountry,
        error = error,
        cancelled = cancelled,
        done = done,
    )
