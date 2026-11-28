package com.personal.linevault.data.scanner

import android.content.Context
import com.personal.linevault.data.importer.LineIntentImporter
import com.personal.linevault.data.metadata.VaultMetadataSnapshot
import com.personal.linevault.data.metadata.VaultMetadataStore
import com.personal.linevault.data.model.SourceFilter
import com.personal.linevault.data.model.VaultFile
import com.personal.linevault.util.FileFormatUtils
import com.personal.linevault.util.PermissionHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

data class ScanRoot(
    val directory: File,
    val sourceFilter: SourceFilter,
    val sourceLabel: String,
    val maxDepth: Int
)

class StorageScanner(
    private val context: Context,
    private val metadataStore: VaultMetadataStore,
    private val importer: LineIntentImporter
) {

    suspend fun scanAllFiles(): List<VaultFile> = withContext(Dispatchers.IO) {
        val metadata = metadataStore.getSnapshot()
        val hasAllFiles = PermissionHelper.hasAllFilesAccess(context)

        val seenPaths = HashSet<String>()
        val collected = ArrayList<VaultFile>()

        if (hasAllFiles) {
            scanDirectory(
                ScanRoot(importer.getPublicVaultDir(), SourceFilter.VAULT, "LINE 收歸保險箱", maxDepth = 5),
                metadata,
                seenPaths,
                collected
            )
        }

        // Always scan app fallback vault as well (pre-permission imports)
        scanDirectory(
            ScanRoot(importer.getFallbackVaultDir(), SourceFilter.VAULT, "LINE 收歸保險箱", maxDepth = 4),
            metadata,
            seenPaths,
            collected
        )

        collected.sortByDescending { it.lastModified }
        collected
    }

    private fun scanDirectory(
        root: ScanRoot,
        metadata: VaultMetadataSnapshot,
        seenPaths: MutableSet<String>,
        out: MutableList<VaultFile>
    ) {
        val dir = root.directory
        if (!dir.exists() || !dir.isDirectory || !dir.canRead()) return

        fun walk(current: File, depth: Int) {
            if (depth > root.maxDepth) return
            val children = current.listFiles() ?: return
            for (child in children) {
                val name = child.name
                if (name.startsWith(".")) continue
                if (child.isDirectory) {
                    walk(child, depth + 1)
                } else if (child.isFile && child.length() >= 0) {
                    val canonical = runCatching { child.canonicalPath }.getOrDefault(child.absolutePath)
                    if (!seenPaths.add(canonical)) continue

                    val ext = FileFormatUtils.getExtension(name)
                    val importedAt = metadata.importedFromLine[canonical] ?: 0L
                    val sourceLabel = when {
                        child.parentFile?.name.equals("Extracted", ignoreCase = true) -> "ZIP 解壓縮"
                        canonical.contains("/LINE_Vault/Extracted/") -> "ZIP 解壓縮"
                        else -> root.sourceLabel
                    }

                    out.add(
                        VaultFile(
                            id = canonical,
                            name = name,
                            path = canonical,
                            sizeBytes = child.length(),
                            lastModified = child.lastModified(),
                            extension = ext,
                            mimeType = FileFormatUtils.guessMimeType(name),
                            category = FileFormatUtils.classifyExtension(ext),
                            sourceFilter = SourceFilter.VAULT,
                            sourceLabel = sourceLabel,
                            isFavorite = canonical in metadata.favorites,
                            note = metadata.notes[canonical].orEmpty(),
                            importedFromLine = importedAt > 0L,
                            importedAt = importedAt
                        )
                    )
                }
            }
        }

        walk(dir, 0)
    }
}
