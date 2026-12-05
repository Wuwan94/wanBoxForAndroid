// @author 雾晚
package io.nekohasekai.sagernet.fmt

import com.esotericsoftware.kryo.io.ByteBufferInput
import com.esotericsoftware.kryo.io.ByteBufferOutput
import io.nekohasekai.sagernet.fmt.socks.SOCKSBean
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

/**
 * P0-6 遗留：非严格（Room/Parcel 旧记录）反序列化遇到坏数据里的超大长度字段时，
 * 必须在分配数组/字符串之前拒绝，而不是让 Kryo 尝试分配 2GB 然后 OOM。
 * 严格备份路径的 BackupInput 校验不变，由 KryoConvertersCorruptInputTest 覆盖。
 */
class KryoNonStrictLengthBoundTest {

    /**
     * KryoWireFormatGoldenTest 的 SOCKS5 样本（kryo 5.2.1 线格式）。
     * 偏移 39 是 name 的 UTF-8 varint-flag 长度字节 0x87（6 个字符 + 1）。
     */
    private val golden = (
        "020000003139322e302e322eb13804000002000000757365f266696374696f6e61ec00" +
            "0100000087e8999ae69e84e88a82e782b920e29c938181"
        ).unhex()

    private fun String.unhex() = chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    private fun varIntFlag(value: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteBufferOutput(out)
        buffer.writeVarIntFlag(true, value, true)
        buffer.flush()
        buffer.close()
        return out.toByteArray()
    }

    /** 只替换 name 的长度字段，其余样本字节保持不变。 */
    private fun tamperedNameLength(value: Int): ByteArray {
        require(golden.size > 40 && golden[39] == 0x87.toByte())
        return golden.copyOfRange(0, 39) + varIntFlag(value) + golden.copyOfRange(40, golden.size)
    }

    private fun writeInt(value: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteBufferOutput(out)
        buffer.writeInt(value)
        buffer.flush()
        buffer.close()
        return out.toByteArray()
    }

    /** 只测量调用线程的分配量，避免 GC 噪声；旧实现会在断言前直接 OOM。 */
    private fun allocatedBy(block: () -> Unit): Long {
        // One valid read warms Kryo and the logger singleton; their one-time
        // buffers must not be charged to the malformed input under test.
        KryoConverters.deserialize(SOCKSBean(), golden)
        // The rejection path logs; warm that buffer too.
        KryoConverters.deserialize(SOCKSBean(), byteArrayOf(0))
        // Unit tests compile against android.jar, which has no java.lang.management;
        // the JVM running the tests does, so reach it reflectively.
        val factory = Class.forName("java.lang.management.ManagementFactory")
        val bean = factory.getMethod("getThreadMXBean").invoke(null)
        // The implementation class is package-private; resolve the method on the
        // public com.sun.management.ThreadMXBean interface instead.
        val iface = Class.forName("com.sun.management.ThreadMXBean")
        val allocated = iface.getMethod("getThreadAllocatedBytes", Long::class.javaPrimitiveType)
        val threadId = Thread.currentThread().id
        val before = allocated.invoke(bean, threadId) as Long
        block()
        return (allocated.invoke(bean, threadId) as Long) - before
    }

    private fun assertBounded(input: ByteArray, block: () -> Unit) {
        val allocated = allocatedBy(block)
        // 输入不到 64 字节；上限 1 MiB 远高于日志/异常对象，远低于一次 2 GiB 分配。
        assertTrue("allocated $allocated bytes for ${input.size}-byte input", allocated < 1L shl 20)
    }

    @Test
    fun oversizedStringLengthReturnsNullWithoutHugeAllocation() {
        val input = tamperedNameLength(0x7FFFFFF0)
        var result: SOCKSBean? = SOCKSBean()
        assertBounded(input) {
            result = KryoConverters.deserialize(SOCKSBean(), input)
        }
        assertNull(result)
    }

    @Test
    fun negativeStringLengthReturnsNullWithoutHugeAllocation() {
        val input = tamperedNameLength(-1)
        var result: SOCKSBean? = SOCKSBean()
        assertBounded(input) {
            result = KryoConverters.deserialize(SOCKSBean(), input)
        }
        assertNull(result)
    }

    @Test
    fun oversizedByteArrayLengthReturnsNullWithoutHugeAllocation() {
        val input = writeInt(0x7FFFFFF0)
        var result: ProbeBean? = ProbeBean()
        assertBounded(input) {
            result = KryoConverters.deserialize(ProbeBean(), input)
        }
        assertNull(result)
    }

    /** 模拟旧记录里的 byte[] 字段：先读长度，再按长度分配。 */
    private class ProbeBean : Serializable() {
        override fun initializeDefaultValues() = Unit
        override fun serializeToBuffer(output: ByteBufferOutput) = Unit
        override fun deserializeFromBuffer(input: ByteBufferInput) {
            input.readBytes(input.readInt())
        }
    }
}
