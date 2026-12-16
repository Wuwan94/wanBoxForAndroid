package io.nekohasekai.sagernet.ktx

import java.net.URI

/** Removes network paths and common credentials before logs leave Kotlin. */
internal object LogRedactor {
    private val url = Regex("https?://[^\\s\\\"'<>]+", RegexOption.IGNORE_CASE)
    private val authorization = Regex("""(?i)(\b(?:bearer|basic)\s+)[^\s,;"']+""")
    private val proxyUri = Regex("""(?i)\b(?:ss|ssr|vmess|vless|trojan|hysteria2?|hy2|tuic|socks5?|wireguard|wg|awg|anytls|shadowtls)://[^\s"'<>]+""")
    private val secret = Regex("""(?i)(\b(?:password|passwd|token|secret|api[_-]?key|key|private[_-]?key|pre[_-]?shared[_-]?key|auth|passphrase)\b["']?\s*[=:]\s*)(?:"[^"]*"|'[^']*'|[^\s,;]+)""")

    fun redact(text: String): String {
        val urls = url.replace(text) { match ->
            val uri = runCatching { URI(match.value) }.getOrNull()
            val host = uri?.host
            if (host == null) "[URL已隐藏]" else {
                val displayHost = if (host.contains(':') && !host.startsWith("[")) "[$host]" else host
                "${uri.scheme}://$displayHost${if (uri.port >= 0) ":${uri.port}" else ""}/[已隐藏]"
            }
        }
        return secret.replace(authorization.replace(proxyUri.replace(urls, "[代理链接已隐藏]"), "$1[已隐藏]"), "$1[已隐藏]")
    }
}
