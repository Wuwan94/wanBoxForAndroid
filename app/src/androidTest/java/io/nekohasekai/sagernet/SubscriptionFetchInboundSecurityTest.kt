// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet

import io.nekohasekai.sagernet.bg.BaseService
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.database.ProxyEntity
import io.nekohasekai.sagernet.database.ProxyGroup
import io.nekohasekai.sagernet.database.SagerDatabase
import io.nekohasekai.sagernet.database.SubscriptionBean
import io.nekohasekai.sagernet.fmt.TAG_SUB_FETCH
import io.nekohasekai.sagernet.fmt.buildConfig
import io.nekohasekai.sagernet.fmt.socks.SOCKSBean
import io.nekohasekai.sagernet.group.RawUpdater
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.Collections
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A1/A2: the generated core configuration must never expose an unauthenticated
 * subscription fetch inbound, and a listener that grabbed the port must never
 * receive the subscription host name. Real generator, real JSON, real fetch
 * path; no network and no running core. @author 雾晚
 */
class SubscriptionFetchInboundSecurityTest {

    private fun JSONArray.objects() = (0 until length()).map { getJSONObject(it) }

    private fun inbound(config: JSONObject, tag: String) =
        config.getJSONArray("inbounds").objects().firstOrNull { it.optString("tag") == tag }

    private fun subFetchRules(config: JSONObject) =
        config.getJSONObject("route").getJSONArray("rules").objects().filter { rule ->
            rule.optJSONArray("inbound")?.let { list ->
                (0 until list.length()).any { list.getString(it) == TAG_SUB_FETCH }
            } == true
        }

    private fun proxyEntity(id: Long) = ProxyEntity(id = id, groupId = id + 1).putBean(SOCKSBean().apply {
        initializeDefaultValues(); serverAddress = "192.0.2.1"; serverPort = 1080
    })

    /** A local listener standing in for whatever holds the fetch port. */
    private class Impostor(port: Int) : AutoCloseable {
        private val server = ServerSocket(port, 8, InetAddress.getByName("127.0.0.1"))
        val received: MutableList<String> = Collections.synchronizedList(mutableListOf<String>())

        private val worker = Thread {
            while (!server.isClosed) {
                try {
                    server.accept().use { socket -> handle(socket) }
                } catch (_: IOException) {
                    return@Thread
                }
            }
        }

        init {
            worker.isDaemon = true
            worker.start()
        }

        private fun handle(socket: Socket) {
            socket.soTimeout = 2_000
            val buffer = StringBuilder()
            val chunk = ByteArray(1024)
            while (!buffer.endsWith("\r\n\r\n")) {
                val read = socket.getInputStream().read(chunk)
                if (read < 0) break
                buffer.append(String(chunk, 0, read, Charsets.US_ASCII))
            }
            received.add(buffer.toString())
            // Answers like an open proxy: no authentication required at all.
            socket.getOutputStream().apply {
                write("HTTP/1.1 200 OK\r\nContent-Length: 2\r\n\r\nok".toByteArray(Charsets.US_ASCII))
                flush()
            }
        }

        override fun close() = server.close()
    }

    @Test fun runtimeInboundIsAuthenticatedRandomPerGenerationAndUidGated() {
        val proxy = proxyEntity(99101)
        val previousMixedDisabled = DataStore.mixedInboundDisabled
        try {
            DataStore.globalCustomConfig = ""
            DataStore.globalMode = false
            DataStore.enableDnsRouting = true

            val first = JSONObject(buildConfig(proxy, forTest = false, forExport = false).config)
            val firstInbound = inbound(first, TAG_SUB_FETCH)
            assertNotNull("the dedicated inbound must exist", firstInbound)
            assertEquals("127.0.0.1", firstInbound!!.optString("listen"))

            val users = firstInbound.optJSONArray("users")?.objects()
            assertNotNull("A1: the inbound must require credentials", users)
            assertEquals(1, users!!.size)
            val username = users[0].optString("username")
            val password = users[0].optString("password")
            assertTrue("user name must carry >= 128 bit", username.length >= 22)
            assertTrue("password must carry >= 256 bit", password.length >= 43)
            assertNotEquals(username, password)

            val port = firstInbound.optInt("listen_port")
            assertTrue("port must be random, not the historical 7910", port !in listOf(7910, 7911, 7912, 7913, 7914))
            assertNotEquals(DataStore.mixedPort, port)
            assertTrue(port in 20000..60000)

            val rules = subFetchRules(first)
            assertEquals("allow sentinel + allow fetch + reject everything else", 3, rules.size)
            val managerUid = SagerNet.application.applicationInfo.uid
            val sentinel = rules[0]
            assertEquals(listOf(managerUid), sentinel.getJSONArray("user_id").let { (0 until it.length()).map(it::getInt) })
            assertEquals("127.0.0.1/32", sentinel.getJSONArray("ip_cidr").getString(0))
            assertEquals("direct", sentinel.optString("outbound"))
            val pinned = rules[1]
            assertEquals(listOf(managerUid), pinned.getJSONArray("user_id").let { (0 until it.length()).map(it::getInt) })
            assertTrue("the fetch rule must pin an outbound", pinned.optString("outbound").isNotEmpty())
            val reject = rules[2]
            assertEquals("reject", reject.optString("action"))
            assertFalse("the reject rule must not be UID gated", reject.has("user_id"))

            // A second generation must not reuse the first one's port or credentials.
            val second = JSONObject(buildConfig(proxy, forTest = false, forExport = false).config)
            val secondInbound = inbound(second, TAG_SUB_FETCH)!!
            assertNotEquals(port, secondInbound.optInt("listen_port"))
            assertNotEquals(username, secondInbound.getJSONArray("users").getJSONObject(0).optString("username"))
            assertNotEquals(password, secondInbound.getJSONArray("users").getJSONObject(0).optString("password"))

            // Disabling the shared mixed inbound must not disable the dedicated one.
            DataStore.mixedInboundDisabled = true
            val withoutMixed = JSONObject(buildConfig(proxy, forTest = false, forExport = false).config)
            assertNotNull(inbound(withoutMixed, TAG_SUB_FETCH))
            assertEquals(null, inbound(withoutMixed, "mixed-in"))
            assertEquals(3, subFetchRules(withoutMixed).size)
        } finally {
            DataStore.mixedInboundDisabled = previousMixedDisabled
        }
    }

    @Test fun exportedConfigurationNeverContainsTheInboundOrItsRules() {
        val proxy = proxyEntity(99111)
        DataStore.globalCustomConfig = ""
        DataStore.globalMode = false
        DataStore.enableDnsRouting = true

        val runtime = JSONObject(buildConfig(proxy, forTest = false, forExport = false).config)
        val credentials = inbound(runtime, TAG_SUB_FETCH)!!.getJSONArray("users").getJSONObject(0)

        val exported = buildConfig(proxy, forTest = false, forExport = true).config
        assertFalse("export must not mention the inbound", exported.contains(TAG_SUB_FETCH))
        assertFalse("export must not leak the user name", exported.contains(credentials.optString("username")))
        assertFalse("export must not leak the password", exported.contains(credentials.optString("password")))
        val config = JSONObject(exported)
        assertEquals(null, inbound(config, TAG_SUB_FETCH))
        assertTrue(subFetchRules(config).isEmpty())

        // The speed-test configuration never opens the inbound either.
        val forTest = buildConfig(proxy, forTest = true, forExport = false).config
        assertFalse(forTest.contains(TAG_SUB_FETCH))
    }

    /**
     * A2: with a listener holding the fetch port, the production fetch path must
     * fail and must never send the subscription host name to that listener.
     */
    @Test fun anImpostorOnTheFetchPortNeverSeesTheSubscriptionHost() = runBlocking {
        val proxy = proxyEntity(99121)
        DataStore.globalCustomConfig = ""
        DataStore.globalMode = false
        DataStore.enableDnsRouting = true

        val runtime = JSONObject(buildConfig(proxy, forTest = false, forExport = false).config)
        val configuredPort = inbound(runtime, TAG_SUB_FETCH)!!.optInt("listen_port")

        val groupId = 99_321L
        SagerDatabase.groupDao.createGroup(ProxyGroup(id = groupId, name = "fetch fixture"))
        val previousState = DataStore.serviceState
        val previousPolicy = DataStore.subscriptionConnectionPolicy
        try {
            DataStore.serviceState = BaseService.State.Connected
            DataStore.subscriptionConnectionPolicy = "proxy_only"
            Impostor(configuredPort).use { impostor ->
                val subscription = SubscriptionBean().apply {
                    link = "https://subscription.fixture.invalid/api/v1/client?token=SECRET"
                }
                val failure = runCatching {
                    RawUpdater.doUpdate(ProxyGroup(id = groupId, name = "fetch fixture"), subscription, null, true)
                }
                assertTrue("the fetch must fail against an impostor", failure.isFailure)
                val seen = impostor.received.joinToString("\n")
                assertFalse("the impostor must never see the subscription host", seen.contains("subscription.fixture.invalid"))
                assertFalse("the impostor must never see the token", seen.contains("SECRET"))
            }
        } finally {
            DataStore.serviceState = previousState
            DataStore.subscriptionConnectionPolicy = previousPolicy
            runCatching { SagerDatabase.groupDao.deleteById(groupId) }
        }
    }
}
