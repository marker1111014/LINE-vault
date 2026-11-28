package com.personal.linevault.archive

import com.github.junrar.Archive
import com.github.junrar.exception.UnsupportedRarVersionException
import com.personal.linevault.util.FileFormatUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.lingala.zip4j.ZipFile
import net.lingala.zip4j.exception.ZipException
import org.apache.commons.compress.PasswordRequiredException
import org.apache.commons.compress.archivers.sevenz.SevenZFile
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

object ArchiveReader {

    suspend fun listEntries(
        archiveFile: File,
        encodingOption: ArchiveEncodingOption = ArchiveEncodingOption.AUTO,
        password: String? = null
    ): ArchiveLoadResult = withContext(Dispatchers.IO) {
        if (!archiveFile.exists()) {
            return@withContext ArchiveLoadResult.Error("找不到壓縮檔案")
        }

        val ext = FileFormatUtils.getExtension(archiveFile.name)
        return@withContext when (ext) {
            "zip", "cbz" -> listZipEntries(archiveFile, encodingOption, password)
            "7z" -> listSevenZEntries(archiveFile, password)
            "rar" -> listRarEntries(archiveFile)
            "tar", "gz", "tgz", "tar.gz", "bz2", "tbz2", "tar.bz2" -> listTarOrCompressedEntries(archiveFile, ext)
            else -> ArchiveLoadResult.UnsupportedFormat("不支援瀏覽 .$ext 格式，請改用外部應用程式開啟")
        }
    }

    suspend fun extractEntryToCache(
        archiveFile: File,
        entryFullPath: String,
        cacheBaseDir: File,
        encodingOption: ArchiveEncodingOption = ArchiveEncodingOption.AUTO,
        password: String? = null
    ): ArchiveExtractResult = withContext(Dispatchers.IO) {
        val previewDir = File(cacheBaseDir, "archive_preview/${archiveFile.name.hashCode()}_${archiveFile.length()}")
        if (!previewDir.exists()) previewDir.mkdirs()
        extractSelected(archiveFile, listOf(entryFullPath), previewDir, encodingOption, password, flatten = false)
    }

    suspend fun extractAllToFolder(
        archiveFile: File,
        destinationDir: File,
        encodingOption: ArchiveEncodingOption = ArchiveEncodingOption.AUTO,
        password: String? = null
    ): ArchiveExtractResult = withContext(Dispatchers.IO) {
        extractSelected(archiveFile, null, destinationDir, encodingOption, password, flatten = false)
    }

    suspend fun extractSingleToFolder(
        archiveFile: File,
        entryFullPath: String,
        destinationDir: File,
        encodingOption: ArchiveEncodingOption = ArchiveEncodingOption.AUTO,
        password: String? = null
    ): ArchiveExtractResult = withContext(Dispatchers.IO) {
        extractSelected(archiveFile, listOf(entryFullPath), destinationDir, encodingOption, password, flatten = true)
    }

    private fun listZipEntries(
        file: File,
        encodingOption: ArchiveEncodingOption,
        password: String?
    ): ArchiveLoadResult {
        return try {
            val chosenCharset = resolveZipCharset(file, encodingOption)
            val zipFile = ZipFile(file).apply {
                charset = chosenCharset
                if (!password.isNullOrEmpty()) {
                    setPassword(password.toCharArray())
                }
            }
            val headers = zipFile.fileHeaders
            val items = headers.mapNotNull { header ->
                val normalized = normalizeArchivePath(header.fileName)
                if (normalized.isEmpty()) return@mapNotNull null
                val name = normalized.substringAfterLast('/')
                val parent = if ('/' in normalized) normalized.substringBeforeLast('/') else ""
                ArchiveEntryItem(
                    fullPath = normalized,
                    name = name,
                    parentPath = parent,
                    isDirectory = header.isDirectory,
                    size = header.uncompressedSize,
                    compressedSize = header.compressedSize,
                    lastModified = header.lastModifiedTimeEpoch,
                    isEncrypted = header.isEncrypted,
                    extension = if (header.isDirectory) "" else FileFormatUtils.getExtension(name)
                )
            }
            val normalizedEntries = synthesizeMissingDirectories(items)
            ArchiveLoadResult.Success(
                entries = normalizedEntries,
                hasEncryptedEntries = headers.any { it.isEncrypted },
                activeEncodingLabel = chosenCharset.displayName()
            )
        } catch (e: ZipException) {
            if (isPasswordZipException(e)) {
                ArchiveLoadResult.PasswordRequired("此 ZIP 檔案受密碼保護，請輸入密碼")
            } else {
                ArchiveLoadResult.Error("無法讀取 ZIP：${e.message ?: "檔案損毀或格式異常"}")
            }
        } catch (t: Throwable) {
            ArchiveLoadResult.Error("無法讀取 ZIP：${t.message ?: t::class.java.simpleName}")
        }
    }

    fun detectBestZipCharset(file: File): Charset {
        val ms950 = runCatching { Charset.forName("MS950") }
            .getOrElse { Charset.forName("Big5") }
        return runCatching {
            val probe = ZipFile(file).apply {
                charset = Charsets.ISO_8859_1
            }
            val nonUtf8RawStrings = probe.fileHeaders
                .filter { !it.isFileNameUTF8Encoded }
                .map { it.fileName }
            if (nonUtf8RawStrings.isEmpty()) {
                return@runCatching Charsets.UTF_8
            }

            var hasNonAscii = false
            var allValidUtf8 = true
            val utf8Decoder = Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)

            for (raw in nonUtf8RawStrings) {
                val rawBytes = raw.toByteArray(Charsets.ISO_8859_1)
                if (rawBytes.any { (it.toInt() and 0x80) != 0 }) {
                    hasNonAscii = true
                    val valid = runCatching {
                        utf8Decoder.reset()
                        utf8Decoder.decode(ByteBuffer.wrap(rawBytes))
                        true
                    }.getOrDefault(false)
                    if (!valid) {
                        allValidUtf8 = false
                        break
                    }
                }
            }

            if (!hasNonAscii || allValidUtf8) Charsets.UTF_8 else ms950
        }.getOrDefault(Charsets.UTF_8)
    }

    private fun resolveZipCharset(file: File, option: ArchiveEncodingOption): Charset {
        return when (option) {
            ArchiveEncodingOption.AUTO -> detectBestZipCharset(file)
            else -> option.charset ?: Charsets.UTF_8
        }
    }

    private fun listSevenZEntries(file: File, password: String?): ArchiveLoadResult {
        return try {
            val builder = SevenZFile.builder().setFile(file)
            if (!password.isNullOrEmpty()) {
                builder.setPassword(password.toCharArray())
            }
            builder.get().use { sevenZ ->
                val raw = mutableListOf<ArchiveEntryItem>()
                for (entry in sevenZ.entries) {
                    val normalized = normalizeArchivePath(entry.name)
                    if (normalized.isEmpty()) continue
                    val name = normalized.substringAfterLast('/')
                    val parent = if ('/' in normalized) normalized.substringBeforeLast('/') else ""
                    raw.add(
                        ArchiveEntryItem(
                            fullPath = normalized,
                            name = name,
                            parentPath = parent,
                            isDirectory = entry.isDirectory,
                            size = entry.size,
                            compressedSize = entry.size,
                            lastModified = if (entry.hasLastModifiedDate) entry.lastModifiedDate.time else 0L,
                            isEncrypted = !password.isNullOrEmpty(),
                            extension = if (entry.isDirectory) "" else FileFormatUtils.getExtension(name)
                        )
                    )
                }
                ArchiveLoadResult.Success(
                    entries = synthesizeMissingDirectories(raw),
                    hasEncryptedEntries = !password.isNullOrEmpty(),
                    activeEncodingLabel = "7z (Unicode)"
                )
            }
        } catch (_: PasswordRequiredException) {
            ArchiveLoadResult.PasswordRequired("此 7z 檔案已加密，請輸入密碼")
        } catch (t: Throwable) {
            if (t.message?.contains("password", ignoreCase = true) == true) {
                ArchiveLoadResult.PasswordRequired("密碼錯誤或檔案需要密碼")
            } else {
                ArchiveLoadResult.Error("無法讀取 7z：${t.message ?: "格式異常"}")
            }
        }
    }

    private fun listRarEntries(file: File): ArchiveLoadResult {
        return try {
            Archive(file).use { rar ->
                if (rar.isEncrypted) {
                    return ArchiveLoadResult.PasswordRequired("此 RAR 檔案受密碼保護，請改用外部 RAR App 開啟")
                }
                val raw = rar.fileHeaders.mapNotNull { header ->
                    val normalized = normalizeArchivePath(header.fileName)
                    if (normalized.isEmpty()) return@mapNotNull null
                    val name = normalized.substringAfterLast('/')
                    val parent = if ('/' in normalized) normalized.substringBeforeLast('/') else ""
                    ArchiveEntryItem(
                        fullPath = normalized,
                        name = name,
                        parentPath = parent,
                        isDirectory = header.isDirectory,
                        size = header.fullUnpackSize,
                        compressedSize = header.fullPackSize,
                        lastModified = header.mTime?.time ?: 0L,
                        isEncrypted = header.isEncrypted,
                        extension = if (header.isDirectory) "" else FileFormatUtils.getExtension(name)
                    )
                }
                ArchiveLoadResult.Success(
                    entries = synthesizeMissingDirectories(raw),
                    hasEncryptedEntries = rar.isEncrypted,
                    activeEncodingLabel = "RAR"
                )
            }
        } catch (_: UnsupportedRarVersionException) {
            ArchiveLoadResult.UnsupportedFormat("此檔案為新版 RAR5 格式，請點右上方「外部開啟」交由 RAR / ZArchiver 瀏覽")
        } catch (t: Throwable) {
            ArchiveLoadResult.Error("無法讀取 RAR：${t.message ?: "格式異常"}")
        }
    }

    private fun listTarOrCompressedEntries(file: File, ext: String): ArchiveLoadResult {
        if (ext == "gz" || ext == "bz2") {
            // Single compressed stream (not tar) unless it parses as tar
            val innerName = file.nameWithoutExtension.ifEmpty { "extracted_file" }
            return ArchiveLoadResult.Success(
                entries = listOf(
                    ArchiveEntryItem(
                        fullPath = innerName,
                        name = innerName,
                        parentPath = "",
                        isDirectory = false,
                        size = file.length(),
                        compressedSize = file.length(),
                        lastModified = file.lastModified(),
                        isEncrypted = false,
                        extension = FileFormatUtils.getExtension(innerName)
                    )
                ),
                hasEncryptedEntries = false,
                activeEncodingLabel = ext.uppercase()
            )
        }

        return try {
            openTarStream(file, ext).use { tar ->
                val raw = mutableListOf<ArchiveEntryItem>()
                while (true) {
                    val entry = tar.nextEntry ?: break
                    val normalized = normalizeArchivePath(entry.name)
                    if (normalized.isEmpty()) continue
                    val name = normalized.substringAfterLast('/')
                    val parent = if ('/' in normalized) normalized.substringBeforeLast('/') else ""
                    raw.add(
                        ArchiveEntryItem(
                            fullPath = normalized,
                            name = name,
                            parentPath = parent,
                            isDirectory = entry.isDirectory,
                            size = entry.size,
                            compressedSize = entry.size,
                            lastModified = entry.lastModifiedDate?.time ?: 0L,
                            isEncrypted = false,
                            extension = if (entry.isDirectory) "" else FileFormatUtils.getExtension(name)
                        )
                    )
                }
                ArchiveLoadResult.Success(
                    entries = synthesizeMissingDirectories(raw),
                    hasEncryptedEntries = false,
                    activeEncodingLabel = "TAR / UTF-8"
                )
            }
        } catch (t: Throwable) {
            ArchiveLoadResult.Error("無法讀取壓縮檔：${t.message ?: "格式異常"}")
        }
    }

    private fun extractSelected(
        archiveFile: File,
        targetEntries: List<String>?,
        destinationDir: File,
        encodingOption: ArchiveEncodingOption,
        password: String?,
        flatten: Boolean
    ): ArchiveExtractResult {
        if (!destinationDir.exists()) destinationDir.mkdirs()
        val ext = FileFormatUtils.getExtension(archiveFile.name)

        return when (ext) {
            "zip", "cbz" -> extractZip(archiveFile, targetEntries, destinationDir, encodingOption, password, flatten)
            "7z" -> extractSevenZ(archiveFile, targetEntries, destinationDir, password, flatten)
            "rar" -> extractRar(archiveFile, targetEntries, destinationDir, flatten)
            "tar", "gz", "tgz", "tar.gz", "bz2", "tbz2", "tar.bz2" ->
                extractTarOrCompressed(archiveFile, ext, targetEntries, destinationDir, flatten)
            else -> ArchiveExtractResult.Error("不支援解壓 .$ext 格式")
        }
    }

    private fun extractZip(
        archiveFile: File,
        targetEntries: List<String>?,
        destinationDir: File,
        encodingOption: ArchiveEncodingOption,
        password: String?,
        flatten: Boolean
    ): ArchiveExtractResult {
        return try {
            val charset = resolveZipCharset(archiveFile, encodingOption)
            val zipFile = ZipFile(archiveFile).apply {
                this.charset = charset
                if (!password.isNullOrEmpty()) {
                    setPassword(password.toCharArray())
                }
            }
            val targetSet = targetEntries?.toSet()
            val extracted = mutableListOf<File>()

            for (header in zipFile.fileHeaders) {
                val normalized = normalizeArchivePath(header.fileName)
                if (normalized.isEmpty()) continue
                if (targetSet != null && normalized !in targetSet) continue

                if (header.isDirectory) {
                    if (!flatten) {
                        val dir = safeDestinationFile(destinationDir, normalized)
                        dir.mkdirs()
                    }
                    continue
                }

                val outFile = if (flatten) {
                    val baseName = FileFormatUtils.sanitizeFileName(normalized.substringAfterLast('/'))
                    safeDestinationFile(destinationDir, baseName)
                } else {
                    safeDestinationFile(destinationDir, normalized)
                }
                outFile.parentFile?.mkdirs()

                zipFile.getInputStream(header).use { input ->
                    FileOutputStream(outFile).use { output ->
                        input.copyTo(output, bufferSize = 32 * 1024)
                    }
                }
                extracted.add(outFile)
            }

            if (targetEntries != null && extracted.isEmpty()) {
                ArchiveExtractResult.Error("在壓縮檔中找不到指定的項目")
            } else {
                ArchiveExtractResult.Success(extracted, destinationDir)
            }
        } catch (e: ZipException) {
            if (isPasswordZipException(e)) {
                ArchiveExtractResult.PasswordRequired("ZIP 密碼錯誤或需要輸入密碼")
            } else {
                ArchiveExtractResult.Error("解壓失敗：${e.message ?: "未知錯誤"}")
            }
        } catch (t: Throwable) {
            ArchiveExtractResult.Error("解壓失敗：${t.message ?: t::class.java.simpleName}")
        }
    }

    private fun extractSevenZ(
        archiveFile: File,
        targetEntries: List<String>?,
        destinationDir: File,
        password: String?,
        flatten: Boolean
    ): ArchiveExtractResult {
        return try {
            val builder = SevenZFile.builder().setFile(archiveFile)
            if (!password.isNullOrEmpty()) builder.setPassword(password.toCharArray())
            val targetSet = targetEntries?.toSet()
            val extracted = mutableListOf<File>()

            builder.get().use { sevenZ ->
                val buffer = ByteArray(32 * 1024)
                while (true) {
                    val entry = sevenZ.nextEntry ?: break
                    val normalized = normalizeArchivePath(entry.name)
                    if (normalized.isEmpty()) continue
                    if (targetSet != null && normalized !in targetSet) continue

                    if (entry.isDirectory) {
                        if (!flatten) safeDestinationFile(destinationDir, normalized).mkdirs()
                        continue
                    }

                    val outFile = if (flatten) {
                        safeDestinationFile(destinationDir, FileFormatUtils.sanitizeFileName(normalized.substringAfterLast('/')))
                    } else {
                        safeDestinationFile(destinationDir, normalized)
                    }
                    outFile.parentFile?.mkdirs()
                    FileOutputStream(outFile).use { out ->
                        while (true) {
                            val n = sevenZ.read(buffer)
                            if (n <= 0) break
                            out.write(buffer, 0, n)
                        }
                    }
                    extracted.add(outFile)
                }
            }
            ArchiveExtractResult.Success(extracted, destinationDir)
        } catch (_: PasswordRequiredException) {
            ArchiveExtractResult.PasswordRequired("此 7z 檔案需要密碼")
        } catch (t: Throwable) {
            ArchiveExtractResult.Error("解壓 7z 失敗：${t.message ?: "未知錯誤"}")
        }
    }

    private fun extractRar(
        archiveFile: File,
        targetEntries: List<String>?,
        destinationDir: File,
        flatten: Boolean
    ): ArchiveExtractResult {
        return try {
            val targetSet = targetEntries?.toSet()
            val extracted = mutableListOf<File>()
            Archive(archiveFile).use { rar ->
                for (header in rar.fileHeaders) {
                    val normalized = normalizeArchivePath(header.fileName)
                    if (normalized.isEmpty()) continue
                    if (targetSet != null && normalized !in targetSet) continue
                    if (header.isDirectory) {
                        if (!flatten) safeDestinationFile(destinationDir, normalized).mkdirs()
                        continue
                    }
                    val outFile = if (flatten) {
                        safeDestinationFile(destinationDir, FileFormatUtils.sanitizeFileName(normalized.substringAfterLast('/')))
                    } else {
                        safeDestinationFile(destinationDir, normalized)
                    }
                    outFile.parentFile?.mkdirs()
                    FileOutputStream(outFile).use { out ->
                        rar.extractFile(header, out)
                    }
                    extracted.add(outFile)
                }
            }
            ArchiveExtractResult.Success(extracted, destinationDir)
        } catch (_: UnsupportedRarVersionException) {
            ArchiveExtractResult.Error("不支援 RAR5 解壓，請改用外部 App 開啟")
        } catch (t: Throwable) {
            ArchiveExtractResult.Error("解壓 RAR 失敗：${t.message ?: "未知錯誤"}")
        }
    }

    private fun extractTarOrCompressed(
        archiveFile: File,
        ext: String,
        targetEntries: List<String>?,
        destinationDir: File,
        flatten: Boolean
    ): ArchiveExtractResult {
        return try {
            if (ext == "gz" || ext == "bz2") {
                val outName = FileFormatUtils.sanitizeFileName(archiveFile.nameWithoutExtension.ifEmpty { "output" })
                val outFile = safeDestinationFile(destinationDir, outName)
                val rawIn = BufferedInputStream(FileInputStream(archiveFile))
                val decompressed: InputStream = if (ext == "gz") {
                    GzipCompressorInputStream(rawIn)
                } else {
                    BZip2CompressorInputStream(rawIn)
                }
                decompressed.use { input ->
                    FileOutputStream(outFile).use { output ->
                        input.copyTo(output, bufferSize = 32 * 1024)
                    }
                }
                return ArchiveExtractResult.Success(listOf(outFile), destinationDir)
            }

            val targetSet = targetEntries?.toSet()
            val extracted = mutableListOf<File>()
            openTarStream(archiveFile, ext).use { tar ->
                while (true) {
                    val entry = tar.nextEntry ?: break
                    val normalized = normalizeArchivePath(entry.name)
                    if (normalized.isEmpty()) continue
                    if (targetSet != null && normalized !in targetSet) continue
                    if (entry.isDirectory) {
                        if (!flatten) safeDestinationFile(destinationDir, normalized).mkdirs()
                        continue
                    }
                    val outFile = if (flatten) {
                        safeDestinationFile(destinationDir, FileFormatUtils.sanitizeFileName(normalized.substringAfterLast('/')))
                    } else {
                        safeDestinationFile(destinationDir, normalized)
                    }
                    outFile.parentFile?.mkdirs()
                    FileOutputStream(outFile).use { out ->
                        tar.copyTo(out, bufferSize = 32 * 1024)
                    }
                    extracted.add(outFile)
                }
            }
            ArchiveExtractResult.Success(extracted, destinationDir)
        } catch (t: Throwable) {
            ArchiveExtractResult.Error("解壓失敗：${t.message ?: "未知錯誤"}")
        }
    }

    private fun openTarStream(file: File, ext: String): TarArchiveInputStream {
        val raw = BufferedInputStream(FileInputStream(file))
        val inner: InputStream = when (ext) {
            "tgz", "tar.gz" -> GzipCompressorInputStream(raw)
            "tbz2", "tar.bz2" -> BZip2CompressorInputStream(raw)
            else -> raw
        }
        return TarArchiveInputStream(inner)
    }

    internal fun normalizeArchivePath(rawPath: String): String {
        return rawPath
            .replace('\\', '/')
            .trim('/')
            .split('/')
            .filter { it.isNotEmpty() && it != "." }
            .joinToString("/")
    }

    internal fun safeDestinationFile(destinationDir: File, relativePath: String): File {
        val normalized = normalizeArchivePath(relativePath)
        require(!normalized.split('/').contains("..")) {
            "Unsafe archive path traversal detected: $relativePath"
        }
        val destCanonical = destinationDir.canonicalFile
        val target = File(destCanonical, normalized).canonicalFile
        val destPrefix = destCanonical.path.let { if (it.endsWith(File.separator)) it else it + File.separator }
        if (target.path != destCanonical.path && !target.path.startsWith(destPrefix)) {
            throw SecurityException("Zip Slip blocked for path: $relativePath")
        }
        return target
    }

    internal fun synthesizeMissingDirectories(rawEntries: List<ArchiveEntryItem>): List<ArchiveEntryItem> {
        val byPath = LinkedHashMap<String, ArchiveEntryItem>()
        for (entry in rawEntries) {
            byPath[entry.fullPath] = entry
        }
        for (entry in rawEntries) {
            var currentParent = entry.parentPath
            while (currentParent.isNotEmpty()) {
                if (currentParent !in byPath) {
                    val dirName = currentParent.substringAfterLast('/')
                    val grandParent = if ('/' in currentParent) currentParent.substringBeforeLast('/') else ""
                    byPath[currentParent] = ArchiveEntryItem(
                        fullPath = currentParent,
                        name = dirName,
                        parentPath = grandParent,
                        isDirectory = true,
                        size = 0L,
                        compressedSize = 0L,
                        lastModified = entry.lastModified,
                        isEncrypted = false,
                        extension = ""
                    )
                }
                currentParent = if ('/' in currentParent) currentParent.substringBeforeLast('/') else ""
            }
        }
        return byPath.values.sortedWith(
            compareByDescending<ArchiveEntryItem> { it.isDirectory }.thenBy { it.name.lowercase() }
        )
    }

    private fun isPasswordZipException(e: ZipException): Boolean {
        return e.type == ZipException.Type.WRONG_PASSWORD ||
            e.message?.contains("password", ignoreCase = true) == true
    }
}
