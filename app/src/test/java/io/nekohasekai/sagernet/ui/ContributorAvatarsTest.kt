package io.nekohasekai.sagernet.ui

import io.nekohasekai.sagernet.core.WanHttpClient
import io.nekohasekai.sagernet.core.WanHttpException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import kotlin.concurrent.thread
import java.nio.file.Files
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** preview.9 复审 P1-5：关于页贡献者头像的并发、超时、大小与缓存约束。 */
class ContributorAvatarsTest {

    @Test fun onlyHttpsAvatarUrlsAreAllowed() {
        assertTrue(ContributorAvatars.isAllowedUrl("https://github.com/Wuwan94.png?size=96"))
        for (url in listOf("http://github.com/a.png", "file:///sdcard/a.png", "javascript:alert(1)", "", "https://", "ftp://x/a.png")) {
            assertFalse(url, ContributorAvatars.isAllowedUrl(url))
        }
    }

    @Test fun decodedBoundsAreValidatedBeforeDecoding() {
        assertTrue(ContributorAvatars.boundsAcceptable(96, 96))
        assertTrue(ContributorAvatars.boundsAcceptable(460, 460))
        assertFalse(ContributorAvatars.boundsAcceptable(0, 96))
        assertFalse(ContributorAvatars.boundsAcceptable(-1, -1))
        assertFalse(ContributorAvatars.boundsAcceptable(5000, 96))
        assertEquals(2, ContributorAvatars.sampleSize(460, 460, 126))
        assertEquals(4, ContributorAvatars.sampleSize(1000, 1000, 126))
        assertEquals(1, ContributorAvatars.sampleSize(96, 96, 126))
    }

    @Test fun cacheEntriesExpireAfterSevenDays() {
        val file = Files.createTempFile("avatar", ".img").toFile()
        try {
            file.writeBytes(byteArrayOf(1, 2, 3))
            val written = file.lastModified()
            assertTrue(ContributorAvatars.isCacheFresh(file, written + TimeUnit.DAYS.toMillis(6)))
            assertFalse(ContributorAvatars.isCacheFresh(file, written + TimeUnit.DAYS.toMillis(8)))
            file.writeBytes(ByteArray(0))
            assertFalse(ContributorAvatars.isCacheFresh(file, written))
            assertFalse(ContributorAvatars.isCacheFresh(File(file.path + ".missing"), written))
        } finally {
            file.delete()
        }
    }

    @Test fun atMostFourAvatarDownloadsRunAtOnce() = runBlocking {
        val running = AtomicInteger()
        val peak = AtomicInteger()
        (1..12).map {
            async {
                ContributorAvatars.withDownloadPermit {
                    val now = running.incrementAndGet()
                    peak.accumulateAndGet(now) { a, b -> maxOf(a, b) }
                    delay(30)
                    running.decrementAndGet()
                }
            }
        }.awaitAll()
        assertTrue("peak=${peak.get()}", peak.get() <= ContributorAvatars.MAX_PARALLEL_DOWNLOADS)
        assertEquals(4, ContributorAvatars.MAX_PARALLEL_DOWNLOADS)
    }

    @Test fun httpsOnlyRequestsRefuseCleartextUrls() {
        val request = WanHttpClient().newRequest().setURL("http://127.0.0.1:9/a.png").httpsOnly()
        assertThrows(IllegalArgumentException::class.java) { request.execute() }
    }

    /** 极简 HTTP/1.1 服务端：/big 无 Content-Length 流式 512 KiB 后关闭，/small 返回 1 KiB。 */
    private fun serve(server: ServerSocket) = thread(isDaemon = true) {
        while (!server.isClosed) {
            val socket = runCatching { server.accept() }.getOrNull() ?: break
            thread(isDaemon = true) {
                socket.use { s ->
                    val reader = s.getInputStream().bufferedReader()
                    val path = reader.readLine().orEmpty().split(" ").getOrNull(1).orEmpty()
                    while (reader.readLine().orEmpty().isNotEmpty()) Unit
                    val out = s.getOutputStream()
                    runCatching {
                        if (path == "/big") {
                            out.write("HTTP/1.1 200 OK\r\nConnection: close\r\n\r\n".toByteArray())
                            repeat(64) { out.write(ByteArray(8 * 1024)) }
                        } else {
                            out.write("HTTP/1.1 200 OK\r\nContent-Length: 1024\r\nConnection: close\r\n\r\n".toByteArray())
                            out.write(ByteArray(1024) { 7 })
                        }
                        out.flush()
                    }
                }
            }
        }
    }

    @Test fun responseBodyIsCappedWhileStreaming() {
        val server = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
        serve(server)
        try {
            val base = "http://127.0.0.1:${server.localPort}"
            assertThrows(WanHttpException.ResponseTooLarge::class.java) {
                WanHttpClient().newRequest().setURL("$base/big").setMaxBodyBytes(ContributorAvatars.MAX_BYTES.toLong()).execute()
            }
            val small = WanHttpClient().newRequest().setURL("$base/small").setMaxBodyBytes(ContributorAvatars.MAX_BYTES.toLong()).execute()
            assertArrayEquals(ByteArray(1024) { 7 }, small.contentString)
        } finally {
            server.close()
        }
        assertEquals(256 * 1024, ContributorAvatars.MAX_BYTES)
    }

    @Test fun aboutPageNoLongerOpensRawUrlConnections() {
        val source = File("src/main/java/io/nekohasekai/sagernet/ui/AboutFragment.kt").readText()
        assertFalse(source.contains("openConnection()"))
        assertTrue(source.contains("ContributorAvatars.download("))
    }
}
