package com.personal.linevault.ui.state

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.personal.linevault.data.importer.LineIntentImporter
import com.personal.linevault.data.metadata.VaultMetadataStore
import com.personal.linevault.data.model.FileCategory
import com.personal.linevault.data.model.SortOrder
import com.personal.linevault.data.model.SourceFilter
import com.personal.linevault.data.model.VaultFile
import com.personal.linevault.data.scanner.StorageScanner
import com.personal.linevault.util.FileFormatUtils
import com.personal.linevault.util.PermissionHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class PreviewTarget(
    val file: File,
    val displayName: String,
    val mimeType: String,
    val vaultFile: VaultFile? = null,
    val fromArchive: Boolean = false,
    val savedLocalMessage: String? = null
)

data class ArchiveTarget(
    val file: File,
    val savedLocalMessage: String? = null
)

data class VaultUiState(
    val allFiles: List<VaultFile> = emptyList(),
    val visibleFiles: List<VaultFile> = emptyList(),
    val isScanning: Boolean = false,
    val hasAllFilesAccess: Boolean = false,
    val hasMediaAccess: Boolean = false,
    val searchQuery: String = "",
    val selectedCategory: FileCategory = FileCategory.ALL,
    val selectedSource: SourceFilter = SourceFilter.VAULT,
    val sortOrder: SortOrder = SortOrder.DATE_DESC,
    val isSelectionMode: Boolean = false,
    val selectedPaths: Set<String> = emptySet(),
    val activeArchive: ArchiveTarget? = null,
    val activePreview: PreviewTarget? = null,
    val statusMessage: String? = null
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val metadataStore = VaultMetadataStore(appContext)
    private val importer = LineIntentImporter(appContext, metadataStore)
    private val scanner = StorageScanner(appContext, metadataStore, importer)

    private val _uiState = MutableStateFlow(
        VaultUiState(
            hasAllFilesAccess = PermissionHelper.hasAllFilesAccess(appContext),
            hasMediaAccess = PermissionHelper.hasMediaAccess(appContext)
        )
    )
    val uiState: StateFlow<VaultUiState> = _uiState.asStateFlow()

    init {
        refreshAndScan()
    }

    fun refreshAndScan() {
        viewModelScope.launch {
            val allAccess = PermissionHelper.hasAllFilesAccess(appContext)
            val mediaAccess = PermissionHelper.hasMediaAccess(appContext)
            _uiState.update {
                it.copy(
                    isScanning = true,
                    hasAllFilesAccess = allAccess,
                    hasMediaAccess = mediaAccess
                )
            }

            if (allAccess) {
                val migrated = importer.migrateFallbackToPublicVault()
                if (migrated > 0) {
                    _uiState.update {
                        it.copy(statusMessage = "已將 $migrated 個暫存檔案同步移入 Download/LINE_Vault")
                    }
                }
            }

            val scanned = scanner.scanAllFiles()
            _uiState.update { state ->
                val filtered = applyFilters(
                    files = scanned,
                    query = state.searchQuery,
                    category = state.selectedCategory,
                    source = state.selectedSource,
                    sortOrder = state.sortOrder
                )
                val validSelected = state.selectedPaths.intersect(scanned.map { it.path }.toSet())
                state.copy(
                    allFiles = scanned,
                    visibleFiles = filtered,
                    selectedPaths = validSelected,
                    isSelectionMode = state.isSelectionMode && scanned.isNotEmpty(),
                    isScanning = false
                )
            }
        }
    }

    fun handleIncomingIntent(intent: Intent?) {
        val uris = importer.extractUrisFromIntent(intent)
        if (uris.isEmpty()) return

        viewModelScope.launch {
            _uiState.update { it.copy(isScanning = true) }
            val imported = importer.importUris(uris, fromLineIntent = true)
            val scanned = scanner.scanAllFiles()

            val singleResult = if (imported.size == 1) imported.first() else null
            val locationLabel = if (PermissionHelper.hasAllFilesAccess(appContext)) {
                "Download/LINE_Vault"
            } else {
                "本地保險箱"
            }
            val savedNotice = singleResult?.let { res ->
                if (res.wasDeduplicated) {
                    "已將檔案存入本地（$locationLabel 已有相同檔案）：${res.savedFile.name}"
                } else {
                    "已將檔案存入本地（$locationLabel）：${res.savedFile.name}"
                }
            }

            _uiState.update { state ->
                val filtered = applyFilters(
                    files = scanned,
                    query = state.searchQuery,
                    category = state.selectedCategory,
                    source = state.selectedSource,
                    sortOrder = state.sortOrder
                )
                val message = when {
                    imported.isEmpty() -> "無法讀取匯入的檔案"
                    imported.size == 1 -> savedNotice
                    else -> "已將 ${imported.size} 個檔案存入本地（$locationLabel）"
                }
                state.copy(
                    allFiles = scanned,
                    visibleFiles = filtered,
                    isScanning = false,
                    statusMessage = message
                )
            }

            if (singleResult != null) {
                val targetFile = singleResult.savedFile
                val matchingVault = _uiState.value.allFiles.find {
                    it.path == runCatching { targetFile.canonicalPath }.getOrDefault(targetFile.absolutePath)
                }
                openLocalFile(
                    file = targetFile,
                    vaultFile = matchingVault,
                    savedLocalMessage = savedNotice
                )
            }
        }
    }

    fun importManualUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _uiState.update { it.copy(isScanning = true) }
            val imported = importer.importUris(uris, fromLineIntent = false)
            val locationLabel = if (PermissionHelper.hasAllFilesAccess(appContext)) {
                "Download/LINE_Vault"
            } else {
                "本地保險箱"
            }
            val savedNotice = if (imported.size == 1) {
                "已將檔案存入本地（$locationLabel）：${imported.first().savedFile.name}"
            } else null

            refreshAfterMutation(
                when {
                    imported.isEmpty() -> "沒有成功匯入檔案"
                    imported.size == 1 -> savedNotice
                    else -> "已將 ${imported.size} 個檔案存入本地（$locationLabel）"
                }
            )
            if (imported.size == 1) {
                openLocalFile(imported.first().savedFile, savedLocalMessage = savedNotice)
            }
        }
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { state ->
            state.copy(
                searchQuery = query,
                visibleFiles = applyFilters(
                    state.allFiles, query, state.selectedCategory, state.selectedSource, state.sortOrder
                )
            )
        }
    }

    fun selectCategory(category: FileCategory) {
        _uiState.update { state ->
            state.copy(
                selectedCategory = category,
                visibleFiles = applyFilters(
                    state.allFiles, state.searchQuery, category, state.selectedSource, state.sortOrder
                )
            )
        }
    }

    fun selectSource(source: SourceFilter) {
        _uiState.update { state ->
            state.copy(
                selectedSource = source,
                visibleFiles = applyFilters(
                    state.allFiles, state.searchQuery, state.selectedCategory, source, state.sortOrder
                )
            )
        }
    }

    fun selectSortOrder(order: SortOrder) {
        _uiState.update { state ->
            state.copy(
                sortOrder = order,
                visibleFiles = applyFilters(
                    state.allFiles, state.searchQuery, state.selectedCategory, state.selectedSource, order
                )
            )
        }
    }

    fun enterSelectionMode(initialFile: VaultFile? = null) {
        _uiState.update { state ->
            val nextSet = if (initialFile != null) {
                state.selectedPaths + initialFile.path
            } else {
                state.selectedPaths
            }
            state.copy(isSelectionMode = true, selectedPaths = nextSet)
        }
    }

    fun exitSelectionMode() {
        _uiState.update {
            it.copy(isSelectionMode = false, selectedPaths = emptySet())
        }
    }

    fun toggleFileSelection(vaultFile: VaultFile) {
        _uiState.update { state ->
            val next = state.selectedPaths.toMutableSet()
            if (!next.add(vaultFile.path)) {
                next.remove(vaultFile.path)
            }
            state.copy(isSelectionMode = true, selectedPaths = next)
        }
    }

    fun selectAllVisible() {
        _uiState.update { state ->
            val visiblePaths = state.visibleFiles.map { it.path }.toSet()
            val allSelected = visiblePaths.isNotEmpty() && visiblePaths.all { it in state.selectedPaths }
            val next = if (allSelected) {
                state.selectedPaths - visiblePaths
            } else {
                state.selectedPaths + visiblePaths
            }
            state.copy(isSelectionMode = true, selectedPaths = next)
        }
    }

    fun deleteSelectedFiles() {
        val pathsToDelete = _uiState.value.selectedPaths.toList()
        if (pathsToDelete.isEmpty()) return

        viewModelScope.launch(Dispatchers.IO) {
            var deletedCount = 0
            val removedPaths = mutableListOf<String>()
            for (path in pathsToDelete) {
                val target = File(path)
                if (!target.exists() || target.delete()) {
                    deletedCount++
                    removedPaths.add(path)
                }
            }
            metadataStore.removePaths(removedPaths)
            withContext(Dispatchers.Main) {
                _uiState.update { it.copy(isSelectionMode = false, selectedPaths = emptySet()) }
            }
            refreshAfterMutation("已批量刪除 $deletedCount 個檔案")
        }
    }

    fun openVaultFile(vaultFile: VaultFile) {
        openLocalFile(File(vaultFile.path), vaultFile)
    }

    fun openLocalFile(
        file: File,
        vaultFile: VaultFile? = null,
        fromArchive: Boolean = false,
        savedLocalMessage: String? = null
    ) {
        if (!file.exists()) {
            _uiState.update { it.copy(statusMessage = "找不到檔案：${file.name}") }
            return
        }
        val ext = FileFormatUtils.getExtension(file.name)
        if (FileFormatUtils.isArchive(ext)) {
            _uiState.update {
                it.copy(
                    activeArchive = ArchiveTarget(file = file, savedLocalMessage = savedLocalMessage),
                    activePreview = null
                )
            }
        } else {
            _uiState.update {
                it.copy(
                    activePreview = PreviewTarget(
                        file = file,
                        displayName = file.name,
                        mimeType = FileFormatUtils.guessMimeType(file.name),
                        vaultFile = vaultFile,
                        fromArchive = fromArchive,
                        savedLocalMessage = savedLocalMessage
                    )
                )
            }
        }
    }

    fun closePreview() {
        _uiState.update { it.copy(activePreview = null) }
    }

    fun closeArchive() {
        _uiState.update { it.copy(activeArchive = null, activePreview = null) }
    }

    fun toggleFavorite(vaultFile: VaultFile) {
        viewModelScope.launch(Dispatchers.IO) {
            metadataStore.toggleFavorite(vaultFile.path)
            refreshAfterMutation(null)
        }
    }

    fun updateNote(vaultFile: VaultFile, note: String) {
        viewModelScope.launch(Dispatchers.IO) {
            metadataStore.setNote(vaultFile.path, note)
            refreshAfterMutation("已儲存備註")
        }
    }

    fun renameFile(vaultFile: VaultFile, newNameInput: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val target = File(vaultFile.path)
            val parent = target.parentFile ?: return@launch
            val safeNewName = FileFormatUtils.sanitizeFileName(newNameInput)
            if (safeNewName == target.name) return@launch

            val dest = FileFormatUtils.resolveUniqueFile(parent, safeNewName)
            val ok = target.renameTo(dest)
            if (ok) {
                val newCanonical = runCatching { dest.canonicalPath }.getOrDefault(dest.absolutePath)
                metadataStore.renamePath(vaultFile.path, newCanonical)
                refreshAfterMutation("已重新命名為 ${dest.name}")
            } else {
                _uiState.update { it.copy(statusMessage = "重新命名失敗，請確認檔案權限") }
            }
        }
    }

    fun deleteFile(vaultFile: VaultFile) {
        viewModelScope.launch(Dispatchers.IO) {
            val target = File(vaultFile.path)
            val deleted = target.exists() && target.delete()
            if (deleted) {
                metadataStore.removePath(vaultFile.path)
                refreshAfterMutation("已刪除 ${vaultFile.name}")
            } else {
                _uiState.update { it.copy(statusMessage = "刪除失敗，請確認檔案權限") }
            }
        }
    }

    fun getExtractionDestinationDir(archiveFile: File): File {
        val vaultRoot = importer.getActiveVaultDir()
        val extractedRoot = File(vaultRoot, "Extracted")
        if (!extractedRoot.exists()) extractedRoot.mkdirs()
        val baseName = FileFormatUtils.sanitizeFileName(archiveFile.nameWithoutExtension)
        return FileFormatUtils.resolveUniqueFile(extractedRoot, baseName)
    }

    fun getSingleExtractDestinationDir(): File {
        val vaultRoot = importer.getActiveVaultDir()
        return File(vaultRoot, "Extracted").apply { if (!exists()) mkdirs() }
    }

    fun notifyExtractionSuccess(destDir: File, count: Int) {
        viewModelScope.launch {
            refreshAfterMutation("已解壓 $count 個檔案至 ${destDir.name}")
        }
    }

    fun consumeStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    fun getPublicVaultDisplayPath(): String {
        return importer.getActiveVaultDir().absolutePath
    }

    private suspend fun refreshAfterMutation(message: String?) {
        val scanned = scanner.scanAllFiles()
        withContext(Dispatchers.Main) {
            _uiState.update { state ->
                state.copy(
                    allFiles = scanned,
                    visibleFiles = applyFilters(
                        scanned,
                        state.searchQuery,
                        state.selectedCategory,
                        state.selectedSource,
                        state.sortOrder
                    ),
                    isScanning = false,
                    statusMessage = message ?: state.statusMessage
                )
            }
        }
    }

    private fun applyFilters(
        files: List<VaultFile>,
        query: String,
        category: FileCategory,
        source: SourceFilter,
        sortOrder: SortOrder
    ): List<VaultFile> {
        val q = query.trim().lowercase()
        val filtered = files.filter { item ->
            val matchSource = when (source) {
                SourceFilter.VAULT -> true
                SourceFilter.FAVORITES -> item.isFavorite
            }
            val matchCategory = category == FileCategory.ALL || item.category == category
            val matchQuery = q.isEmpty() ||
                item.name.lowercase().contains(q) ||
                item.note.lowercase().contains(q) ||
                item.sourceLabel.lowercase().contains(q) ||
                item.extension.lowercase().contains(q)
            matchSource && matchCategory && matchQuery
        }

        return when (sortOrder) {
            SortOrder.DATE_DESC -> filtered.sortedByDescending { it.lastModified }
            SortOrder.DATE_ASC -> filtered.sortedBy { it.lastModified }
            SortOrder.NAME_ASC -> filtered.sortedBy { it.name.lowercase() }
            SortOrder.SIZE_DESC -> filtered.sortedByDescending { it.sizeBytes }
        }
    }
}
