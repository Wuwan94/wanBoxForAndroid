package io.nekohasekai.sagernet.fmt

import io.nekohasekai.sagernet.fmt.socks.SOCKSBean
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Profiles in the Room database and in binary backups are stored as Kryo
 * ByteBufferOutput bytes. A Kryo dependency bump must not change that wire format,
 * otherwise existing installs and backups stop loading. The golden hex below was
 * produced with kryo 5.2.1 (the version shipped before the dependency upgrade).
 */
class KryoWireFormatGoldenTest {

    private fun sample() = SOCKSBean().apply {
        initializeDefaultValues()
        serverAddress = "192.0.2.1"
        serverPort = 1080
        name = "虚构节点 ✓"
        username = "user"
        password = "fictional"
    }

    private fun ByteArray.hex() = joinToString("") { "%02x".format(it) }
    private fun String.unhex() = chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    @Test
    fun socksBeanSerializesToTheSameBytesAsKryo521() {
        assertEquals(GOLDEN, KryoConverters.serialize(sample()).hex())
    }

    @Test
    fun kryo521BytesStillDeserialize() {
        val bean = KryoConverters.deserializeStrict(SOCKSBean(), GOLDEN.unhex())
        assertEquals("192.0.2.1", bean.serverAddress)
        assertEquals(1080, bean.serverPort)
        assertEquals("虚构节点 ✓", bean.name)
        assertEquals("user", bean.username)
        assertEquals("fictional", bean.password)
    }

    private companion object {
        const val GOLDEN =
            "020000003139322e302e322eb13804000002000000757365f266696374696f6e61ec00" +
                "0100000087e8999ae69e84e88a82e782b920e29c938181"
    }
}
