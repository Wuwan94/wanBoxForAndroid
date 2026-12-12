package io.nekohasekai.sagernet.fmt.hysteria

import moe.matsuri.nb4a.SingBoxOptions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HysteriaFmtTest {

    @Test
    fun hopPortsToSingboxListFormatsPortRangesWithColons() {
        // Range with dash (e.g. from subscription)
        assertEquals(listOf("50000:55000"), hopPortsToSingboxList("50000-55000"))

        // Range with colon
        assertEquals(listOf("50000:55000"), hopPortsToSingboxList("50000:55000"))

        // Single port in hopping string
        assertEquals(listOf("443:443"), hopPortsToSingboxList("443"))

        // Multiple comma-separated ranges and ports
        assertEquals(
            listOf("50000:55000", "8000:9000", "443:443"),
            hopPortsToSingboxList("50000-55000, 8000:9000, 443")
        )
    }

    @Test
    fun getFirstPortParsesVariousFormats() {
        assertEquals(50000, getFirstPort("50000-55000"))
        assertEquals(50000, getFirstPort("50000:55000"))
        assertEquals(443, getFirstPort("443"))
        assertEquals(8080, getFirstPort("8080,9000-9100"))
        assertEquals(443, getFirstPort("invalid"))
    }

    @Test
    fun buildSingBoxOutboundHysteria2UsesColonSeparatedServerPorts() {
        val bean = HysteriaBean().apply {
            protocolVersion = 2
            serverAddress = "203.10.99.59"
            serverPorts = "50000-55000"
            authPayload = "secret-token"
            hopInterval = 10
            sni = "www.bing.com"
            allowInsecure = true
        }

        val option = buildSingBoxOutboundHysteriaBean(bean)
        val hy2 = option as SingBoxOptions.Outbound_Hysteria2Options

        assertEquals("hysteria2", hy2.type)
        assertEquals("203.10.99.59", hy2.server)
        assertEquals(listOf("50000:55000"), hy2.server_ports)
        assertNull(hy2.server_port)
        assertEquals("10s", hy2.hop_interval)
        assertEquals("secret-token", hy2.password)
        assertEquals("www.bing.com", hy2.tls.server_name)
        assertEquals(true, hy2.tls.insecure)
        assertEquals(listOf("h3"), hy2.tls.alpn)
    }

    // B1 / B3：默认配置不得跳过证书校验；只有显式设置 allowInsecure 才允许跳过。
    @Test
    fun hysteria2KeepsCertificateVerificationEnabledByDefault() {
        val bean = HysteriaBean().apply {
            protocolVersion = 2
            serverAddress = "203.10.99.59"
            serverPorts = "8443"
            authPayload = "secret-token"
            sni = "www.bing.com"
            // allowInsecure 保持默认（HysteriaBean 初始化为 false）
        }

        val hy2 = buildSingBoxOutboundHysteriaBean(bean) as SingBoxOptions.Outbound_Hysteria2Options

        // 未经 initializeDefaultValues() 时字段为 null；两条路径都不得等于 true
        assertTrue(bean.allowInsecure != true)
        // 未显式授权时绝不能生成 insecure=true；null 与 false 都表示「不跳过」
        assertTrue(hy2.tls.insecure != true)
    }

    @Test
    fun hysteria2SkipsVerificationOnlyWhenExplicitlyAllowed() {
        val bean = HysteriaBean().apply {
            protocolVersion = 2
            serverAddress = "203.10.99.59"
            serverPorts = "8443"
            authPayload = "secret-token"
            allowInsecure = true
        }
        val hy2 = buildSingBoxOutboundHysteriaBean(bean) as SingBoxOptions.Outbound_Hysteria2Options
        assertEquals(true, hy2.tls.insecure)
    }

    @Test
    fun buildSingBoxOutboundHysteria2UsesSinglePortWhenNumeric() {
        val bean = HysteriaBean().apply {
            protocolVersion = 2
            serverAddress = "203.10.99.59"
            serverPorts = "8443"
            authPayload = "secret-token"
        }

        val option = buildSingBoxOutboundHysteriaBean(bean)
        val hy2 = option as SingBoxOptions.Outbound_Hysteria2Options

        assertEquals("hysteria2", hy2.type)
        assertEquals(8443, hy2.server_port)
        assertNull(hy2.server_ports)
    }

    @Test
    fun hy2PinAcceptsColonHexAndIgnoresBrowserFingerprint() {
        val hex = List(32) { "00" }.joinToString(":")
        val pin = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="
        val bean = parseHysteria2("hy2://auth@example.org:443/?pinSHA256=sha256:$hex")
        val outbound = buildSingBoxOutboundHysteriaBean(bean) as SingBoxOptions.Outbound_Hysteria2Options
        assertEquals(listOf(pin), outbound.tls.certificate_sha256)
        assertEquals(false, outbound.tls.insecure)
        assertEquals(listOf(pin), normalizeHysteriaPinSha256("sha256/$pin"))
        assertTrue(normalizeHysteriaPinSha256(parseHysteria2("hy2://example.org/?fingerprint=chrome").pinSha256).isEmpty())
        bean.allowInsecure = true
        val insecure = buildSingBoxOutboundHysteriaBean(bean) as SingBoxOptions.Outbound_Hysteria2Options
        assertNull(insecure.tls.certificate_sha256)
        bean.allowInsecure = false
        bean.caText = "custom certificate"
        val custom = buildSingBoxOutboundHysteriaBean(bean) as SingBoxOptions.Outbound_Hysteria2Options
        assertNull(custom.tls.certificate_sha256)
        assertEquals("custom certificate", custom.tls.certificate)
    }
}
