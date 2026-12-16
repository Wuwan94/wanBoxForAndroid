// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import io.nekohasekai.sagernet.core.CoreRuntime
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * preview.9 复审 P1-5：关于页贡献者头像加载。
 *
 * - 只允许 `https://`，重定向也不得降级到明文（[io.nekohasekai.sagernet.core.WanHttpRequest.httpsOnly]）；
 * - 整次请求 5 秒超时，响应体流式读取、超过 256 KiB 立即中止；
 * - 同时最多 4 个下载，协程取消即取消底层请求；
 * - 解码前先用 `inJustDecodeBounds` 校验尺寸，再按目标尺寸降采样；
 * - 磁盘缓存 7 天过期。
 */
internal object ContributorAvatars {
    const val MAX_BYTES = 256 * 1024
    const val MAX_PARALLEL_DOWNLOADS = 4
    private const val MAX_DIMENSION = 2048
    private val CACHE_TTL_MS = TimeUnit.DAYS.toMillis(7)
    private const val CALL_TIMEOUT_SECONDS = 5L

    private val permits = Semaphore(MAX_PARALLEL_DOWNLOADS)

    fun isAllowedUrl(url: String): Boolean {
        val uri = runCatching { java.net.URI(url) }.getOrNull() ?: return false
        return uri.scheme.equals("https", ignoreCase = true) && !uri.host.isNullOrBlank()
    }

    fun isCacheFresh(file: File, nowMs: Long): Boolean =
        file.isFile && file.length() in 1..MAX_BYTES.toLong() && nowMs - file.lastModified() in 0 until CACHE_TTL_MS

    fun boundsAcceptable(width: Int, height: Int): Boolean =
        width in 1..MAX_DIMENSION && height in 1..MAX_DIMENSION

    /** 与 Android 文档同算法：保持两边都不小于目标尺寸的最大 2 的幂。 */
    fun sampleSize(width: Int, height: Int, targetPx: Int): Int {
        var sample = 1
        if (targetPx <= 0) return sample
        val halfW = width / 2
        val halfH = height / 2
        while (halfW / sample >= targetPx && halfH / sample >= targetPx) sample *= 2
        return sample
    }

    suspend fun <T> withDownloadPermit(block: suspend () -> T): T = permits.withPermit { block() }

    /** 下载头像字节；任何失败（非 https、超时、超限、HTTP 错误）返回 null。可被协程取消。 */
    suspend fun download(url: String): ByteArray? {
        if (!isAllowedUrl(url)) return null
        return withDownloadPermit {
            runCatching {
                CoreRuntime.httpClient().newRequest()
                    .setURL(url)
                    .httpsOnly()
                    .setCallTimeout(CALL_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                    .setMaxBodyBytes(MAX_BYTES.toLong())
                    .executeCancellable()
                    .contentString
            }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }.getOrNull()
        }
    }

    /** 先校验尺寸再降采样解码；尺寸非法或解码失败返回 null。 */
    fun decode(bytes: ByteArray, targetPx: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (!boundsAcceptable(bounds.outWidth, bounds.outHeight)) return null
        val options = BitmapFactory.Options().apply { inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, targetPx) }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    }
}
