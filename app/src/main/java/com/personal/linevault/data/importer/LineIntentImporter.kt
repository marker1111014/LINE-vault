package com.personal.linevault.data.importer

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import com.personal.linevault.data.metadata.VaultMetadataStore
import com.personal.linevault.util.FileFormatUtils
import com.personal.linevault.util.PermissionHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

data class ImportedFileResult(
    val savedFile: File,
    val wasDeduplicated: Boolean
)

class LineIntentImporter(
    private val context: Context,
    private val metadataStore: VaultMetadataStore
) {

    fun getPublicVaultDir(): File {
        val downloadDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        return File(downloadDir, "LINE_Vault")
    }

    fun getFallbackVaultDir(): File {
        return context.getExternalFilesDir("LINE_Vault") ?: File(context.filesDir, "LINE_Vault")
    }

    fun getActiveVaultDir(): File {
        val publicVault = getPublicVaultDir()
        if (PermissionHelper.hasAllFilesAccess(context)) {
            if (!publicVault.exists()) publicVault.mkdirs()
            if (publicVault.exists() && publicVault.canWrite()) return publicVault
        }
        return getFallbackVaultDir().apply { if (!exists()) mkdirs() }
    }

    fun extractUrisFromIntent(intent: Intent?): List<Uri> {
        if (intent == null) return emptyList()
        val action = intent.action ?: return emptyList()
        val uris = mutableListOf<Uri>()
        when (action) {
            Intent.ACTION_VIEW -> {
                intent.data?.let { uris.add(it) }
            }
            Intent.ACTION_SEND -> {
                val streamUri = getParcelableExtraUri(intent, Intent.EXTRA_STREAM)
                if (streamUri != null) {
                    uris.add(streamUri)
                } else {
                    intent.data?.let { uris.add(it) }
                }
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val list = getParcelableArrayListExtraUri(intent, Intent.EXTRA_STREAM)
                uris.addAll(list)
            }
        }
        // Check ClipData fallback if extras were empty
        if (uris.isEmpty()) {
            val clipData = intent.clipData
            if (clipData != null) {
                for (i in 0 until clipData.itemCount) {
                    clipData.getItemAt(i)?.uri?.let { uris.add(it) }
                }
            }
        }
        return uris.distinct()
    }

    @Suppress("DEPRECATION")
    private fun getParcelableExtraUri(intent: Intent, key: String): Uri? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(key, Uri::class.java)
        } else {
            intent.getParcelableExtra(key)
        }
    }

    @Suppress("DEPRECATION")
    private fun getParcelableArrayListExtraUri(intent: Intent, key: String): List<Uri> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableArrayListExtra(key, Uri::class.java).orEmpty()
        } else {
            intent.getParcelableArrayListExtra<Uri>(key).orEmpty()
        }
    }

    suspend fun importUris(
        uris: List<Uri>,
        fromLineIntent: Boolean
    ): List<ImportedFileResult> = withContext(Dispatchers.IO) {
        if (uris.isEmpty()) return@withContext emptyList()
        val targetDir = getActiveVaultDir()
        val results = mutableListOf<ImportedFileResult>()

        for (uri in uris) {
            runCatching {
                importSingleUri(uri, targetDir, fromLineIntent)
            }.onSuccess { result ->
                if (result != null) results.add(result)
            }
        }
        results
    }

    private fun importSingleUri(
        uri: Uri,
        targetDir: File,
        fromLineIntent: Boolean
    ): ImportedFileResult? {
        val resolver = context.contentResolver
        var displayName: String? = null
        if (uri.scheme == "content") {
            runCatching {
                resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) displayName = cursor.getString(idx)
                    }
                }
            }
        }
        if (displayName.isNullOrBlank()) {
            displayName = uri.lastPathSegment?.substringAfterLast('/')
        }

        // Write into temporary file first to inspect magic bytes & compute CRC32 for deduplication
        val tempFile = File(context.cacheDir, "import_tmp_${System.nanoTime()}")
        try {
            val inputStream = resolver.openInputStream(uri) ?: return null
            inputStream.use { input ->
                FileOutputStream(tempFile).use { output ->
                    input.copyTo(output, bufferSize = 32 * 1024)
                }
            }
            if (!tempFile.exists() || tempFile.length() == 0L) {
                tempFile.delete()
                return null
            }

            var finalName = FileFormatUtils.sanitizeFileName(displayName.orEmpty())
            val currentExt = FileFormatUtils.getExtension(finalName)
            if (currentExt.isEmpty()) {
                val header = ByteArray(16)
                val readBytes = tempFile.inputStream().use { it.read(header) }
                val magicExt = if (readBytes > 0) {
                    FileFormatUtils.detectExtensionFromMagicBytes(header.copyOf(readBytes))
                } else null
                val mimeExt = resolver.getType(uri)?.let { mime ->
                    MimeTypeMap.getSingleton().getExtensionFromMimeType(mime)
                }
                val resolvedExt = magicExt ?: mimeExt
                if (!resolvedExt.isNullOrBlank()) {
                    finalName = "$finalName.$resolvedExt"
                }
            }

            // Check if identical file already exists in targetDir
            val candidateSameName = File(targetDir, finalName)
            if (candidateSameName.exists() && candidateSameName.length() == tempFile.length()) {
                val existingCrc = FileFormatUtils.computeFileCrc32(candidateSameName)
                val newCrc = FileFormatUtils.computeFileCrc32(tempFile)
                if (existingCrc == newCrc) {
                    tempFile.delete()
                    val canonical = runCatching { candidateSameName.canonicalPath }
                        .getOrDefault(candidateSameName.absolutePath)
                    if (fromLineIntent) {
                        metadataStore.markImportedFromLine(canonical)
                    }
                    return ImportedFileResult(candidateSameName, wasDeduplicated = true)
                }
            }

            val destFile = FileFormatUtils.resolveUniqueFile(targetDir, finalName)
            val moved = tempFile.renameTo(destFile)
            if (!moved) {
                tempFile.copyTo(destFile, overwrite = true)
                tempFile.delete()
            }

            val canonical = runCatching { destFile.canonicalPath }.getOrDefault(destFile.absolutePath)
            if (fromLineIntent) {
                metadataStore.markImportedFromLine(canonical)
            }
            return ImportedFileResult(destFile, wasDeduplicated = false)
        } catch (t: Throwable) {
            tempFile.delete()
            throw t
        }
    }

    suspend fun copyExistingFileToVault(source: File): File? = withContext(Dispatchers.IO) {
        if (!source.exists() || !source.isFile) return@withContext null
        val vaultDir = getActiveVaultDir()
        val sameDir = runCatching {
            source.parentFile?.canonicalPath == vaultDir.canonicalPath
        }.getOrDefault(false)
        if (sameDir) return@withContext source

        val dest = FileFormatUtils.resolveUniqueFile(vaultDir, source.name)
        source.copyTo(dest, overwrite = false)
        val canonical = runCatching { dest.canonicalPath }.getOrDefault(dest.absolutePath)
        metadataStore.markImportedFromLine(canonical)
        dest
    }

    suspend fun migrateFallbackToPublicVault(): Int = withContext(Dispatchers.IO) {
        if (!PermissionHelper.hasAllFilesAccess(context)) return@withContext 0
        val fallback = getFallbackVaultDir()
        if (!fallback.exists()) return@withContext 0
        val publicVault = getPublicVaultDir().apply { if (!exists()) mkdirs() }
        if (!publicVault.canWrite()) return@withContext 0

        var movedCount = 0
        fallback.listFiles()?.forEach { file ->
            if (file.isFile) {
                val oldPath = runCatching { file.canonicalPath }.getOrDefault(file.absolutePath)
                val target = FileFormatUtils.resolveUniqueFile(publicVault, file.name)
                val moved = file.renameTo(target)
                if (!moved) {
                    file.copyTo(target, overwrite = true)
                    file.delete()
                }
                val newPath = runCatching { target.canonicalPath }.getOrDefault(target.absolutePath)
                metadataStore.renamePath(oldPath, newPath)
                movedCount++
            }
        }
        movedCount
    }
}
