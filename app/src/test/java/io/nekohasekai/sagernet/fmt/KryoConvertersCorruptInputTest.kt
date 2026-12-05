// @author 雾晚
package io.nekohasekai.sagernet.fmt

import com.esotericsoftware.kryo.KryoException
import com.esotericsoftware.kryo.io.ByteBufferInput
import com.esotericsoftware.kryo.io.ByteBufferOutput
import io.nekohasekai.sagernet.database.ProxyEntity
import io.nekohasekai.sagernet.fmt.socks.SOCKSBean
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayOutputStream

/**
 * P0-6：损坏/截断的 Kryo 记录走非严格路径时返回 null（调用方按“读不出”处理），
 * 不能把 NegativeArraySizeException / IndexOutOfBoundsException 抛出去；
 * 严格（备份）路径仍由 BackupInput 的长度校验以 KryoException 拒绝。
 */
class KryoConvertersCorruptInputTest {

    /** ProxyEntity v0 头部，最后的内层 bean 长度字段由调用方写入。 */
    private fun profileHeader(writeLength: (ByteBufferOutput) -> Unit): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteBufferOutput(out)
        buffer.writeInt(0) // version
        buffer.writeLong(1) // id
        buffer.writeLong(1) // groupId
        buffer.writeInt(ProxyEntity.TYPE_SOCKS)
        buffer.writeLong(0) // userOrder
        buffer.writeLong(0) // tx
        buffer.writeLong(0) // rx
        buffer.writeInt(0) // status
        buffer.writeInt(0) // ping
        buffer.writeString("uuid")
        buffer.writeString(null) // error
        writeLength(buffer)
        buffer.flush()
        return out.toByteArray()
    }

    private val negativeLength = profileHeader { it.writeVarInt(-1, true) }

    @Test
    fun negativeNestedLengthReturnsNullInsteadOfThrowing() {
        assertNull(KryoConverters.deserialize(ProxyEntity(), negativeLength))
    }

    @Test
    fun truncatedRecordReturnsNull() {
        val full = KryoConverters.serialize(ProxyEntity().putBean(SOCKSBean().apply { initializeDefaultValues() }))
        for (cut in listOf(1, 5, full.size / 2, full.size - 1)) {
            assertNull("cut=$cut", KryoConverters.deserialize(ProxyEntity(), full.copyOf(cut)))
        }
    }

    @Test
    fun beanIndexOutOfBoundsReturnsNull() {
        val bean = object : Serializable() {
            override fun initializeDefaultValues() = Unit
            override fun serializeToBuffer(output: ByteBufferOutput) = Unit
            override fun deserializeFromBuffer(input: ByteBufferInput) {
                listOf<Long>()[input.readInt()]
            }
        }
        assertNull(KryoConverters.deserialize(bean, byteArrayOf(0, 0, 0, 3)))
    }

    @Test
    fun strictBackupStillRejectsNegativeLengthWithKryoException() {
        try {
            KryoConverters.deserializeStrict(ProxyEntity(), negativeLength)
            fail("expected KryoException")
        } catch (e: KryoException) {
            assertTrue(e.message.orEmpty().contains("Invalid backup byte array length"))
        }
    }

    @Test
    fun strictBackupRejectsOversizedLength() {
        val oversized = profileHeader { it.writeVarInt(1 shl 20, true) }
        try {
            KryoConverters.deserializeStrict(ProxyEntity(), oversized)
            fail("expected KryoException")
        } catch (e: KryoException) {
            assertTrue(e.message.orEmpty().contains("Invalid backup byte array length"))
        }
    }
}
