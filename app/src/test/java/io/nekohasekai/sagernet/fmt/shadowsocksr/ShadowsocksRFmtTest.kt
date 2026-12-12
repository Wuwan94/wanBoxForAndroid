package io.nekohasekai.sagernet.fmt.shadowsocksr

import okio.ByteString.Companion.encodeUtf8
import org.junit.Assert.assertEquals
import org.junit.Test

class ShadowsocksRFmtTest {
    @Test
    fun parsesIpv6WithoutQueryParameters() {
        for (host in listOf("2001:db8::1", "[2001:db8::1]")) {
            val encodedPassword = "test-password".encodeUtf8().base64Url()
            val link = "ssr://" + "$host:443:origin:aes-128-cfb:plain:$encodedPassword".encodeUtf8().base64Url()
            val outbound = buildSingBoxOutboundShadowsocksRBean(parseShadowsocksR(link))
            assertEquals("shadowsocksr", outbound.type)
            assertEquals("2001:db8::1", outbound.server)
            assertEquals(443, outbound.server_port?.toInt())
            assertEquals("test-password", outbound.password)
        }
    }

    @Test
    fun normalizesBlankProtocolFieldsForCore() {
        val bean = ShadowsocksRBean().apply {
            method = " "
            protocol = " "
            obfs = " "
        }
        val outbound = buildSingBoxOutboundShadowsocksRBean(bean)
        assertEquals("none", outbound.method)
        assertEquals("origin", outbound.protocol)
        assertEquals("plain", outbound.obfs)
    }
}
