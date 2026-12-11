package com.personal.linevault.util

import com.personal.linevault.data.model.FileCategory
import com.personal.linevault.data.model.SourceFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class FileFormatUtilsTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `extension and category classification handles archives and office files`() {
        assertEquals("zip", FileFormatUtils.getExtension("報價單.ZIP"))
        assertEquals("tar.gz", FileFormatUtils.getExtension("backup.tar.gz"))
        assertEquals(FileCategory.ARCHIVE, FileFormatUtils.classifyExtension("zip"))
        assertEquals(FileCategory.ARCHIVE, FileFormatUtils.classifyExtension("7z"))
        assertEquals(FileCategory.ARCHIVE, FileFormatUtils.classifyExtension("rar"))
        assertEquals(FileCategory.DOCUMENT, FileFormatUtils.classifyExtension("pdf"))
        assertEquals(FileCategory.DOCUMENT, FileFormatUtils.classifyExtension("docx"))
        assertEquals(FileCategory.IMAGE, FileFormatUtils.classifyExtension("heic"))
        assertEquals(FileCategory.VIDEO, FileFormatUtils.classifyExtension("mp4"))
        assertEquals(FileCategory.AUDIO, FileFormatUtils.classifyExtension("m4a"))
        assertEquals(FileCategory.TEXT, FileFormatUtils.classifyExtension("json"))
        assertEquals(FileCategory.OTHER, FileFormatUtils.classifyExtension("apk"))
    }

    @Test
    fun `magic bytes detect zip pdf png 7z rar`() {
        assertEquals("zip", FileFormatUtils.detectExtensionFromMagicBytes(byteArrayOf(0x50, 0x4B, 0x03, 0x04)))
        assertEquals("pdf", FileFormatUtils.detectExtensionFromMagicBytes(byteArrayOf(0x25, 0x50, 0x44, 0x46)))
        assertEquals("7z", FileFormatUtils.detectExtensionFromMagicBytes(byteArrayOf(0x37, 0x7A, 0xBC.toByte(), 0xAF.toByte(), 0x27, 0x1C)))
        assertEquals("rar", FileFormatUtils.detectExtensionFromMagicBytes(byteArrayOf(0x52, 0x61, 0x72, 0x21)))
        assertEquals("png", FileFormatUtils.detectExtensionFromMagicBytes(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47)))
        assertNull(FileFormatUtils.detectExtensionFromMagicBytes(byteArrayOf(0x01, 0x02)))
    }

    @Test
    fun `sanitize and unique filename generation prevent overwrites`() {
        assertEquals("a_b_c.zip", FileFormatUtils.sanitizeFileName("a/b:c.zip"))

        val dir = tempFolder.newFolder("vault")
        File(dir, "資料.zip").writeText("one")
        val next = FileFormatUtils.resolveUniqueFile(dir, "資料.zip")
        assertEquals("資料_1.zip", next.name)

        next.writeText("two")
        val third = FileFormatUtils.resolveUniqueFile(dir, "資料.zip")
        assertEquals("資料_2.zip", third.name)
    }

    @Test
    fun `source filter only exposes LINE vault and favorites`() {
        assertEquals(
            listOf("LINE 收歸保險箱", "我的最愛"),
            SourceFilter.entries.map { it.label }
        )
    }

    @Test
    fun `common mime type resolves exact, top-level, or wildcard for multi-share`() {
        assertEquals("application/zip", ExternalAppLauncher.resolveCommonMimeType(listOf("application/zip", "application/zip")))
        assertEquals("image/*", ExternalAppLauncher.resolveCommonMimeType(listOf("image/jpeg", "image/png")))
        assertEquals("*/*", ExternalAppLauncher.resolveCommonMimeType(listOf("application/pdf", "application/zip")))
        assertEquals("*/*", ExternalAppLauncher.resolveCommonMimeType(emptyList()))
    }
}
