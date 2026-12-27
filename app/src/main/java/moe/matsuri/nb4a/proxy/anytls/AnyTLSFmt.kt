package moe.matsuri.nb4a.proxy.anytls

import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.ktx.blankAsNull
import io.nekohasekai.sagernet.ktx.linkBuilder
import io.nekohasekai.sagernet.ktx.toLink
import io.nekohasekai.sagernet.ktx.urlSafe
import moe.matsuri.nb4a.SingBoxOptions
import moe.matsuri.nb4a.utils.listByLineOrComma
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * [globalAllowInsecure] 只在 bean 自身未允许不安全证书时才读取（保持原来的短路顺序），
 * 默认读全局设置；JVM 单测可传入固定值，避免初始化 DataStore。
 */
fun buildSingBoxOutboundAnyTLSBean(
    bean: AnyTLSBean,
    globalAllowInsecure: () -> Boolean = { DataStore.globalAllowInsecure },
): SingBoxOptions.Outbound_AnyTLSOptions {
    return SingBoxOptions.Outbound_AnyTLSOptions().apply {
        type = "anytls"
        server = bean.serverAddress
        server_port = bean.serverPort
        password = bean.password
        bean.clientMetadata.blankAsNull()?.let {
            client_metadata = it
        }

        tls = SingBoxOptions.OutboundTLSOptions().apply {
            enabled = true
            server_name = bean.sni.blankAsNull()
            insecure = bean.allowInsecure || globalAllowInsecure()
            alpn = bean.alpn.blankAsNull()?.listByLineOrComma()
            bean.certificates.blankAsNull()?.let {
                certificate = it
            }
            bean.clientCertificate.blankAsNull()?.let { pem ->
                client_certificate = pem.lines().filter { line -> line.isNotBlank() }
            }
            bean.clientKey.blankAsNull()?.let { pem ->
                client_key = pem.lines().filter { line -> line.isNotBlank() }
            }
            var fingerprint = bean.utlsFingerprint.blankAsNull()?.trim()?.lowercase()
            if (!bean.realityPubKey.isNullOrBlank()) {
                reality = SingBoxOptions.OutboundRealityOptions().apply {
                    enabled = true
                    public_key = bean.realityPubKey.trim()
                    short_id = bean.realityShortId?.trim()?.lowercase() ?: ""
                }
                if (fingerprint.isNullOrBlank() || fingerprint == "none" || fingerprint == "random" || fingerprint == "randomized") {
                    fingerprint = "chrome"
                }
            }
            fingerprint?.let { chosen ->
                // 不能在 apply 里写 `fingerprint = it`：外层同名局部变量会遮蔽 OutboundUTLSOptions.fingerprint，
                // 导致生成的 utls.fingerprint 为 null。
                utls = SingBoxOptions.OutboundUTLSOptions().also { options ->
                    options.enabled = true
                    options.fingerprint = chosen
                }
            }
            bean.echConfig.blankAsNull()?.let {
                // In new version, some complex options will be deprecated, so we just do this.
                ech = SingBoxOptions.OutboundECHOptions().apply {
                    enabled = true
                    config = if (it.contains("BEGIN ECH CONFIGS")) {
                        listOf(it)
                    } else {
                        listOf("-----BEGIN ECH CONFIGS-----", it.trim(), "-----END ECH CONFIGS-----")
                    }
                }
            }
        }
    }
}

fun AnyTLSBean.toUri(): String {
    val builder = linkBuilder()
        .host(serverAddress)
        .port(serverPort)
        .username(password)
    if (!name.isNullOrBlank()) {
        builder.encodedFragment(name.urlSafe())
    }
    if (allowInsecure) {
        builder.addQueryParameter("insecure", "1")
    }
    if (!sni.isNullOrBlank()) {
        builder.addQueryParameter("sni", sni)
    }
    if (!utlsFingerprint.isNullOrBlank()) {
        builder.addQueryParameter("fp", utlsFingerprint)
    }
    if (!realityPubKey.isNullOrBlank()) {
        builder.addQueryParameter("pbk", realityPubKey)
    }
    if (!realityShortId.isNullOrBlank()) {
        builder.addQueryParameter("sid", realityShortId)
    }
    return builder.toLink("anytls")
}

fun parseAnytls(url: String): AnyTLSBean {
    // https://github.com/anytls/anytls-go/blob/main/docs/uri_scheme.md
    val link = url.replace("anytls://", "https://").toHttpUrlOrNull() ?: error(
        "invalid anytls link $url"
    )
    return AnyTLSBean().apply {
        serverAddress = link.host
        serverPort = link.port
        name = link.fragment
        password = link.username
        sni = link.queryParameter("sni") ?: ""
        link.queryParameter("insecure")?.also {
            allowInsecure = it == "1" || it == "true"
        }
        link.queryParameter("fp")?.let {
            utlsFingerprint = it
        }
        link.queryParameter("pbk")?.let {
            realityPubKey = it
        }
        link.queryParameter("sid")?.let {
            realityShortId = it
        }
    }
}
