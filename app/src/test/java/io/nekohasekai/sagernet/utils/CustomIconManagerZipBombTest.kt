// @author 雾晚
package io.nekohasekai.sagernet.utils

import android.content.ContextWrapper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

/** P1-11：图标包解压走 BoundedInput.zip() 限额，压缩包炸弹不得落盘或被接受。 */
class CustomIconManagerZipBombTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private inner class DirContext(private val root: File) : ContextWrapper(null) {
        override fun getCacheDir(): File = File(root, "cache").apply { mkdirs() }
        override fun getFilesDir(): File = File(root, "files").apply { mkdirs() }
    }

    private fun png(width: Int, height: Int): ByteArray = ByteBuffer.allocate(24).apply {
        put(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))
        putInt(13)
        put("IHDR".toByteArray())
        putInt(width)
        putInt(height)
    }.array()

    /** icon.png = 合法 512x512 头 + paddingBytes 个 0（高压缩比）。 */
    private fun pack(paddingBytes: Int): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry("icon.png"))
            zip.write(png(512, 512))
            val chunk = ByteArray(1 shl 20)
            var left = paddingBytes
            while (left > 0) {
                val n = minOf(left, chunk.size)
                zip.write(chunk, 0, n)
                left -= n
            }
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("tile.png"))
            zip.write(png(512, 512))
            zip.closeEntry()
        }
        return out.toByteArray()
    }

    @Test
    fun normalPackImports() {
        val context = DirContext(tempFolder.newFolder())
        val result = CustomIconManager.importIconPack(ByteArrayInputStream(pack(0)), context)

        assertEquals(CustomIconManager.ImportResult.Success, result)
        assertEquals(24L, CustomIconManager.getIconFile(context).length())
        assertTrue(CustomIconManager.getTileFile(context).exists())
    }

    @Test
    fun oversizedEntryIsRejectedAndNothingPersisted() {
        val root = tempFolder.newFolder()
        val context = DirContext(root)
        val bomb = pack(BoundedInput.ZIP_ENTRY_BYTES + 1)
        assertTrue("压缩后应远小于解压后大小", bomb.size < 1 shl 20)

        val result = CustomIconManager.importIconPack(ByteArrayInputStream(bomb), context)

        assertTrue("got $result", result is CustomIconManager.ImportResult.SecurityError)
        assertFalse(CustomIconManager.getIconFile(context).exists())
        assertFalse(CustomIconManager.getTileFile(context).exists())
        val leftovers = File(root, "cache").walk().filter { it.isFile }.toList()
        assertTrue("临时目录残留: $leftovers", leftovers.isEmpty())
    }

    @Test
    fun pathTraversalStillRejected() {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry("../icon.png"))
            zip.write(png(512, 512))
            zip.closeEntry()
        }
        val context = DirContext(tempFolder.newFolder())
        val result = CustomIconManager.importIconPack(ByteArrayInputStream(out.toByteArray()), context)

        assertTrue("got $result", result is CustomIconManager.ImportResult.SecurityError)
        assertFalse(CustomIconManager.getIconFile(context).exists())
    }
}
