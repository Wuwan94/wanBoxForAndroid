// @author 雾晚
package io.nekohasekai.sagernet.utils

import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/**
 * 只读本仓库 GitHub Release 的资产选择与 SHA256SUMS 校验。
 * 只做解析与校验，不负责下载/安装，保持纯函数便于 JVM 单测。 @author 雾晚
 */
object UpdateArtifacts {
    const val SUMS_NAME = "SHA256SUMS"
    const val MODULE_NAME = "wanbox-root-module-arm64-v8a.zip"

    /** 发布流水线生成的版本信息资产（tools/version_code.py --version-json），已列入 SHA256SUMS。 */
    const val VERSION_INFO_NAME = "version.json"

    /** version.json 中更新检查需要的两项：所属 tag 与 APK versionCode。 */
    data class VersionInfo(val tag: String, val apkVersionCode: Long)

    /** 解析 version.json；字段缺失、类型不对或码不在 Android 正整数范围内一律返回 null。 */
    fun parseVersionInfo(text: String): VersionInfo? = try {
        val json = JSONObject(text.trim())
        val tag = json.opt("tag") as? String
        val code = when (val raw = json.opt("apk_version_code")) {
            is Int -> raw.toLong()
            is Long -> raw
            else -> null
        }
        if (tag.isNullOrBlank() || code == null || code <= 0 || code > Int.MAX_VALUE) null
        else VersionInfo(tag.trim(), code)
    } catch (_: Exception) {
        null
    }

    data class ReleaseAsset(val name: String, val downloadUrl: String, val size: Long)

    data class Bundle(val apk: ReleaseAsset, val module: ReleaseAsset, val sums: ReleaseAsset)

    fun parseAssets(releaseJson: String): List<ReleaseAsset> {
        val assets = JSONObject(releaseJson).optJSONArray("assets") ?: return emptyList()
        return (0 until assets.length()).mapNotNull { index ->
            val item = assets.optJSONObject(index) ?: return@mapNotNull null
            val name = item.optString("name").trim()
            val url = item.optString("browser_download_url").trim()
            if (name.isEmpty() || url.isEmpty()) null
            else ReleaseAsset(name, url, item.optLong("size", 0L))
        }
    }

    /**
     * 管理器 APK、Root 模块与校验清单必须来自同一 Release，缺一不可。
     * 命名规则与发布流水线一致：APK 含 arm64-v8a，模块按普通版完整文件名精确匹配，不能误选 with-manager。
     */
    fun selectBundle(assets: List<ReleaseAsset>): Bundle? {
        // Assets become local cache filenames. Reject ambiguity and path components before download.
        if (assets.any { !isSafeName(it.name) } || assets.map { it.name }.toSet().size != assets.size) return null
        val sums = assets.firstOrNull { it.name == SUMS_NAME } ?: return null
        val apk = assets.firstOrNull {
            it.name.endsWith(".apk", ignoreCase = true) && it.name.contains("arm64-v8a")
        } ?: return null
        val module = assets.firstOrNull {
            it.name == MODULE_NAME
        } ?: return null
        return Bundle(apk, module, sums)
    }

    internal fun isSafeName(name: String): Boolean =
        name.isNotBlank() && name != "." && name != ".." &&
            name.none { it == '/' || it == '\\' || it.isISOControl() }

    /** 解析 `SHA256SUMS`：`<64 位十六进制>  <文件名>`，允许 `*` 前缀。 */
    fun parseSums(text: String): Map<String, String> = text.lineSequence()
        .mapNotNull { line ->
            val parts = line.trim().split(Regex("\\s+"), limit = 2)
            if (parts.size != 2) return@mapNotNull null
            val hash = parts[0].lowercase()
            val name = parts[1].removePrefix("*").trim()
            if (name.isEmpty() || !hash.matches(Regex("[0-9a-f]{64}"))) null else name to hash
        }
        .toMap()

    fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    /** 文件名必须在清单里且摘要一致；缺项按失败处理，不做「无清单放行」。 */
    fun verify(file: File, sums: Map<String, String>): Boolean {
        val expected = sums[file.name] ?: return false
        return sha256(file) == expected
    }
}
