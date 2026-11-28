package com.personal.linevault.archive

import kotlinx.coroutines.runBlocking
import net.lingala.zip4j.ZipFile
import net.lingala.zip4j.model.ZipParameters
import net.lingala.zip4j.model.enums.EncryptionMethod
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.FileOutputStream
import java.nio.charset.Charset
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ArchiveReaderTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `list and extract nested UTF-8 zip works cleanly`() = runBlocking {
        val zipFile = tempFolder.newFile("line_sample.zip")
        ZipOutputStream(FileOutputStream(zipFile), Charsets.UTF_8).use { zos ->
            zos.putNextEntry(ZipEntry("報告/2026明細.txt"))
            zos.write("LINE 測試內容 123".toByteArray(Charsets.UTF_8))
            zos.closeEntry()
        }

        val loadRes = ArchiveReader.listEntries(zipFile)
        assertTrue(loadRes is ArchiveLoadResult.Success)
        val success = loadRes as ArchiveLoadResult.Success
        assertTrue(success.entries.any { it.isDirectory && it.fullPath == "報告" })
        assertTrue(success.entries.any { !it.isDirectory && it.fullPath == "報告/2026明細.txt" })

        val cacheDir = tempFolder.newFolder("cache")
        val extractRes = ArchiveReader.extractEntryToCache(zipFile, "報告/2026明細.txt", cacheDir)
        assertTrue(extractRes is ArchiveExtractResult.Success)
        val extractedFile = (extractRes as ArchiveExtractResult.Success).extractedFiles.single()
        assertEquals("LINE 測試內容 123", extractedFile.readText(Charsets.UTF_8))
    }

    @Test
    fun `auto charset detection decodes Taiwanese Windows MS950 zip filenames without mojibake`() = runBlocking {
        val ms950 = Charset.forName("MS950")
        val zipFile = tempFolder.newFile("windows_big5.zip")

        // Use Zip4j explicitly with MS950 charset (not UTF-8 flag)
        val zf = ZipFile(zipFile).apply { charset = ms950 }
        val srcDir = tempFolder.newFolder("src_big5")
        val sub = File(srcDir, "客戶合約").apply { mkdirs() }
        val doc = File(sub, "報價單.txt").apply { writeText("Big5 filename OK") }
        zf.addFolder(sub, ZipParameters().apply { isIncludeRootFolder = true })

        val loadRes = ArchiveReader.listEntries(zipFile, ArchiveEncodingOption.AUTO)
        assertTrue(loadRes is ArchiveLoadResult.Success)
        val entries = (loadRes as ArchiveLoadResult.Success).entries
        assertTrue(
            "Expected decoded Traditional Chinese filename, got: ${entries.map { it.fullPath }}",
            entries.any { it.fullPath == "客戶合約/報價單.txt" }
        )

        val outDir = tempFolder.newFolder("out_big5")
        val extractAll = ArchiveReader.extractAllToFolder(zipFile, outDir, ArchiveEncodingOption.AUTO)
        assertTrue(extractAll is ArchiveExtractResult.Success)
        assertEquals("Big5 filename OK", File(outDir, "客戶合約/報價單.txt").readText())
    }

    @Test
    fun `encrypted zip requests password and extracts with valid password`() = runBlocking {
        val zipFile = tempFolder.newFile("secret.zip")
        val src = tempFolder.newFile("secret.txt").apply { writeText("top-secret-data") }
        val zf = ZipFile(zipFile, "line1234".toCharArray())
        zf.addFile(
            src,
            ZipParameters().apply {
                isEncryptFiles = true
                encryptionMethod = EncryptionMethod.AES
            }
        )

        val outDir = tempFolder.newFolder("secret_out")
        val noPassRes = ArchiveReader.extractAllToFolder(zipFile, outDir, password = null)
        assertTrue(noPassRes is ArchiveExtractResult.PasswordRequired)

        val withPassRes = ArchiveReader.extractAllToFolder(zipFile, outDir, password = "line1234")
        assertTrue(withPassRes is ArchiveExtractResult.Success)
        assertEquals("top-secret-data", File(outDir, "secret.txt").readText())
    }

    @Test(expected = IllegalArgumentException::class)
    fun `zip slip traversal is blocked`() {
        val dest = tempFolder.newFolder("safe_dest")
        ArchiveReader.safeDestinationFile(dest, "../../evil.txt")
    }

    @Test
    fun `tar gz listing and extraction works`() = runBlocking {
        val tgz = tempFolder.newFile("bundle.tar.gz")
        val payload = "hello tar gz".toByteArray(Charsets.UTF_8)
        TarArchiveOutputStream(GzipCompressorOutputStream(FileOutputStream(tgz))).use { tos ->
            val entry = TarArchiveEntry("docs/readme.txt").apply { size = payload.size.toLong() }
            tos.putArchiveEntry(entry)
            tos.write(payload)
            tos.closeArchiveEntry()
        }

        val listRes = ArchiveReader.listEntries(tgz)
        assertTrue(listRes is ArchiveLoadResult.Success)
        val entries = (listRes as ArchiveLoadResult.Success).entries
        assertTrue(entries.any { it.fullPath == "docs/readme.txt" })

        val outDir = tempFolder.newFolder("tgz_out")
        val extRes = ArchiveReader.extractAllToFolder(tgz, outDir)
        assertTrue(extRes is ArchiveExtractResult.Success)
        assertEquals("hello tar gz", File(outDir, "docs/readme.txt").readText())
    }
}
