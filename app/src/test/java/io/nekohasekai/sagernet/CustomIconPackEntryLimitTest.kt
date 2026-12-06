// @author 雾晚
package io.nekohasekai.sagernet

import io.nekohasekai.sagernet.utils.CustomIconManager
import io.nekohasekai.sagernet.utils.CustomIconManager.ImportResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * P1-11 遗留：条目数超限必须映射成 SecurityError（与大小/路径超限同一类），
 * 不能落到最后的 Exception 分支变成 ImportResult.Error。超限时临时目录里
 * 不能留下任何已解出的文件。
 */
class CustomIconPackEntryLimitTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun png512(): ByteArray = ByteBuffer.allocate(24).apply {
        put(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))
        putInt(13)
        put(byteArrayOf('I'.code.toByte(), 'H'.code.toByte(), 'D'.code.toByte(), 'R'.code.toByte()))
        putInt(512)
        putInt(512)
    }.array()

    private fun zip(entries: List<Pair<String, ByteArray>>): ByteArray =
        ByteArrayOutputStream().apply {
            ZipOutputStream(this).use { out ->
                for ((name, data) in entries) {
                    out.putNextEntry(ZipEntry(name))
                    out.write(data)
                    out.closeEntry()
                }
            }
        }.toByteArray()

    private fun entries(count: Int): List<Pair<String, ByteArray>> =
        (0 until count).map { "entry-$it.bin" to ByteArray(0) }

    @Test
    fun entryLimitIsTheSameSecurityClassAsOtherZipLimits() {
        val error = try {
            io.nekohasekai.sagernet.utils.BoundedInput.zip(
                ByteArrayInputStream(zip(entries(CustomIconManager.MAX_ICON_ENTRIES + 1)))
            ) { _, _ -> }
            null
        } catch (e: Exception) {
            e
        }
        assertTrue("expected EntryLimitExceeded, got $error",
            error is io.nekohasekai.sagernet.utils.BoundedInput.EntryLimitExceeded)
        // Existing zip() callers (backup import) only catch IOException; the new
        // type must stay compatible so they keep failing safely.
        assertTrue("must remain an IOException, got $error", error is java.io.IOException)
        assertTrue(error!!.message.orEmpty().contains("${CustomIconManager.MAX_ICON_ENTRIES}"))
    }

    @Test
    fun oneHundredTwentyNineEntriesReturnsSecurityErrorAndWritesNothing() {
        val dir = tempFolder.newFolder("pack-129")
        val result = CustomIconManager.extractIconPack(
            ByteArrayInputStream(zip(entries(129))), dir,
        )
        assertTrue("expected SecurityError, got $result", result is ImportResult.SecurityError)
        assertEquals(emptyList<File>(), dir.listFiles().orEmpty().toList())
    }

    @Test
    fun limitCountsEntriesEvenWhenIconAndTileComeFirst() {
        val dir = tempFolder.newFolder("pack-129-with-assets")
        val pack = listOf("icon.png" to png512(), "tile.png" to png512()) + entries(127)
        val result = CustomIconManager.extractIconPack(ByteArrayInputStream(zip(pack)), dir)
        assertTrue("expected SecurityError, got $result", result is ImportResult.SecurityError)
        assertEquals(emptyList<File>(), dir.listFiles().orEmpty().toList())
    }

    @Test
    fun oneHundredTwentyEightEntriesStillExtractsNormally() {
        val dir = tempFolder.newFolder("pack-128")
        val pack = listOf("icon.png" to png512(), "tile.png" to png512()) + entries(126)
        val result = CustomIconManager.extractIconPack(ByteArrayInputStream(zip(pack)), dir)
        assertNull("expected success, got $result", result)
        assertEquals(png512().toList(), File(dir, "icon.png").readBytes().toList())
        assertEquals(png512().toList(), File(dir, "tile.png").readBytes().toList())
    }
}
