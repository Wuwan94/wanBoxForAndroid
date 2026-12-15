package io.nekohasekai.sagernet.group

import io.nekohasekai.sagernet.fmt.socks.SOCKSBean
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Probe JavaBean: a YAML loader that honours arbitrary global tags would instantiate it.
 * Only the test classpath has it, so it never ships in the app.
 */
class ClashYamlTagProbe {
    init {
        constructed = true
    }

    companion object {
        @JvmStatic
        @Volatile
        var constructed = false
    }
}

/**
 * Clash YAML from subscriptions / imports is untrusted: the loader must only build plain
 * maps, lists and scalars, never instantiate classes named by `!!fully.qualified.Class` tags.
 */
class ClashYamlSafetyTest {

    @Before
    fun resetProbe() {
        ClashYamlTagProbe.constructed = false
    }

    @Test
    fun clashYamlWithJavaClassTagIsRejectedWithoutInstantiatingIt() = runBlocking {
        val yaml = """
            proxies:
              - name: ok-socks
                type: socks5
                server: 192.0.2.1
                port: 1080
                probe: !!io.nekohasekai.sagernet.group.ClashYamlTagProbe {}
        """.trimIndent()

        val report = RawUpdater.parseRawReport(yaml)

        assertFalse("global tag instantiated a Java class", ClashYamlTagProbe.constructed)
        assertTrue("document with a Java class tag was imported", report.proxies.isEmpty())
    }

    @Test
    fun clashYamlWithScriptEngineManagerGadgetIsRejected() = runBlocking {
        val yaml = """
            proxies:
              - name: ok-socks
                type: socks5
                server: 192.0.2.1
                port: 1080
                gadget: !!javax.script.ScriptEngineManager [!!java.net.URLClassLoader [[!!java.net.URL ["file:/nonexistent-wanbox-yaml-gadget/"]]]]
        """.trimIndent()

        val report = RawUpdater.parseRawReport(yaml)

        assertTrue("ScriptEngineManager gadget document was imported", report.proxies.isEmpty())
    }

    @Test
    fun deeplyNestedYamlIsRejected() = runBlocking {
        val nested = (1..80).joinToString("") { "  ".repeat(it) + "k$it:\n" } + "  ".repeat(81) + "value: x\n"
        val yaml = "extra:\n" + nested + "proxies:\n  - {name: x, type: socks5, server: 192.0.2.1, port: 1080}\n"
        assertTrue(RawUpdater.parseRawReport(yaml).proxies.isEmpty())
    }

    @Test
    fun ordinaryClashConfigStillParses() = runBlocking {
        val yaml = """
            mixed-port: 7890
            allow-lan: false
            mode: rule
            base: &base
              type: socks5
              server: 192.0.2.10
            proxies:
              - <<: *base
                name: "节点 A"
                port: 1080
                username: !<str> 42
                password: !!str 123456
              - name: ss-obfs
                type: ss
                server: 192.0.2.11
                port: 8388
                cipher: aes-128-gcm
                password: fictional
                udp: true
                plugin: obfs
                plugin-opts:
                  mode: http
                  host: example.com
            proxy-groups:
              - name: Proxy
                type: select
                proxies: ["节点 A", ss-obfs]
            rules:
              - MATCH,Proxy
        """.trimIndent()

        val report = RawUpdater.parseRawReport(yaml)

        assertEquals(emptyList<Any>(), report.failures)
        assertEquals(listOf("节点 A", "ss-obfs"), report.proxies.map { it.displayName() })
        val socks = report.proxies[0] as SOCKSBean
        assertEquals("192.0.2.10", socks.serverAddress)
        assertEquals(1080, socks.serverPort)
        assertEquals("42", socks.username)
        assertEquals("123456", socks.password)
        assertEquals("192.0.2.11", report.proxies[1].serverAddress)
        assertEquals(8388, report.proxies[1].serverPort)
    }
}
