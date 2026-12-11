package com.personal.linevault.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.NoteAlt
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.personal.linevault.data.model.FileCategory
import com.personal.linevault.data.model.SortOrder
import com.personal.linevault.data.model.SourceFilter
import com.personal.linevault.data.model.VaultFile
import com.personal.linevault.ui.state.VaultUiState
import com.personal.linevault.util.ExternalAppLauncher
import com.personal.linevault.util.FileFormatUtils
import com.personal.linevault.util.PermissionHelper
import java.io.File

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun VaultHomeScreen(
    uiState: VaultUiState,
    vaultDisplayPath: String,
    onSearchChange: (String) -> Unit,
    onCategorySelected: (FileCategory) -> Unit,
    onSourceSelected: (SourceFilter) -> Unit,
    onSortSelected: (SortOrder) -> Unit,
    onRefresh: () -> Unit,
    onOpenFile: (VaultFile) -> Unit,
    onToggleFavorite: (VaultFile) -> Unit,
    onUpdateNote: (VaultFile, String) -> Unit,
    onRenameFile: (VaultFile, String) -> Unit,
    onDeleteFile: (VaultFile) -> Unit,
    onEnterSelectionMode: (VaultFile?) -> Unit,
    onExitSelectionMode: () -> Unit,
    onToggleFileSelection: (VaultFile) -> Unit,
    onSelectAllVisible: () -> Unit,
    onDeleteSelectedFiles: () -> Unit,
    onPickImportFiles: () -> Unit,
    onConsumeStatus: () -> Unit
) {
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    var showSearchBar by remember { mutableStateOf(false) }
    var showSortMenu by remember { mutableStateOf(false) }
    var showGuideDialog by remember { mutableStateOf(false) }
    var showBatchDeleteConfirm by remember { mutableStateOf(false) }

    var renameTarget by remember { mutableStateOf<VaultFile?>(null) }
    var renameText by remember { mutableStateOf("") }

    var noteTarget by remember { mutableStateOf<VaultFile?>(null) }
    var noteText by remember { mutableStateOf("") }

    var deleteTarget by remember { mutableStateOf<VaultFile?>(null) }

    BackHandler(enabled = uiState.isSelectionMode) {
        onExitSelectionMode()
    }

    LaunchedEffect(uiState.statusMessage) {
        val msg = uiState.statusMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        onConsumeStatus()
    }

    Scaffold(
        snackbarHost = {
            SnackbarHost(snackbarHostState) { data ->
                Snackbar(
                    snackbarData = data,
                    shape = RectangleShape
                )
            }
        },
        topBar = {
            if (uiState.isSelectionMode) {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer
                    ),
                    title = {
                        Text(
                            text = "已選取 ${uiState.selectedPaths.size} 項",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = onExitSelectionMode) {
                            Icon(Icons.Default.Close, contentDescription = "取消選取")
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = onSelectAllVisible,
                            enabled = uiState.visibleFiles.isNotEmpty()
                        ) {
                            Icon(Icons.Default.SelectAll, contentDescription = "全選 / 取消全選")
                        }
                        IconButton(
                            onClick = {
                                ExternalAppLauncher.shareFiles(
                                    context,
                                    uiState.selectedPaths.map { File(it) }
                                )
                            },
                            enabled = uiState.selectedPaths.isNotEmpty()
                        ) {
                            Icon(
                                Icons.Default.Share,
                                contentDescription = "批量分享",
                                tint = if (uiState.selectedPaths.isNotEmpty()) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }
                        IconButton(
                            onClick = { showBatchDeleteConfirm = true },
                            enabled = uiState.selectedPaths.isNotEmpty()
                        ) {
                            Icon(
                                Icons.Default.Delete,
                                contentDescription = "批量刪除",
                                tint = if (uiState.selectedPaths.isNotEmpty()) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }
                    }
                )
            } else {
                TopAppBar(
                    title = {
                        Text(
                            text = "共 ${uiState.visibleFiles.size} 個檔案",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    actions = {
                        IconButton(onClick = { showSearchBar = !showSearchBar }) {
                            Icon(
                                if (showSearchBar) Icons.Default.Close else Icons.Default.Search,
                                contentDescription = "搜尋"
                            )
                        }
                        IconButton(
                            onClick = { onEnterSelectionMode(null) },
                            enabled = uiState.visibleFiles.isNotEmpty()
                        ) {
                            Icon(Icons.Default.Checklist, contentDescription = "批量選取刪除")
                        }
                        IconButton(onClick = onRefresh) {
                            Icon(Icons.Default.Refresh, contentDescription = "重新掃描")
                        }
                        Box {
                            IconButton(onClick = { showSortMenu = true }) {
                                Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = "排序")
                            }
                            DropdownMenu(
                                expanded = showSortMenu,
                                onDismissRequest = { showSortMenu = false }
                            ) {
                                SortOrder.entries.forEach { order ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                if (order == uiState.sortOrder) "✓ ${order.label}" else order.label
                                            )
                                        },
                                        onClick = {
                                            showSortMenu = false
                                            onSortSelected(order)
                                        }
                                    )
                                }
                            }
                        }
                        IconButton(onClick = { showGuideDialog = true }) {
                            Icon(Icons.AutoMirrored.Filled.HelpOutline, contentDescription = "使用說明")
                        }
                    }
                )
            }
        },
        floatingActionButton = {
            if (!uiState.isSelectionMode) {
                FloatingActionButton(
                    onClick = onPickImportFiles,
                    shape = RectangleShape,
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ) {
                    Icon(Icons.Default.Add, contentDescription = "手動匯入檔案")
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            if (uiState.isScanning) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            if (showSearchBar || uiState.searchQuery.isNotEmpty()) {
                OutlinedTextField(
                    value = uiState.searchQuery,
                    onValueChange = onSearchChange,
                    placeholder = { Text("搜尋檔名、副檔名（zip/pdf）、或備註...") },
                    singleLine = true,
                    shape = RectangleShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    trailingIcon = {
                        if (uiState.searchQuery.isNotEmpty()) {
                            IconButton(onClick = { onSearchChange("") }) {
                                Icon(Icons.Default.Close, contentDescription = "清除搜尋")
                            }
                        }
                    }
                )
            }

            if (!uiState.hasAllFilesAccess) {
                PermissionPromptCard(
                    onGrantClick = { PermissionHelper.openAllFilesAccessSettings(context) }
                )
            }

            // Source filter row (LINE 收歸保險箱 / 我的最愛)
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(SourceFilter.entries) { src ->
                    FilterChip(
                        selected = uiState.selectedSource == src,
                        onClick = { onSourceSelected(src) },
                        shape = RectangleShape,
                        label = { Text(src.label) }
                    )
                }
            }

            // Category filter row
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(FileCategory.entries) { cat ->
                    FilterChip(
                        selected = uiState.selectedCategory == cat,
                        onClick = { onCategorySelected(cat) },
                        shape = RectangleShape,
                        label = { Text(cat.label) }
                    )
                }
            }

            if (uiState.visibleFiles.isEmpty() && !uiState.isScanning) {
                EmptyVaultState(
                    hasAllFilesAccess = uiState.hasAllFilesAccess,
                    isFavoritesTab = uiState.selectedSource == SourceFilter.FAVORITES,
                    vaultDisplayPath = vaultDisplayPath,
                    onPickFiles = onPickImportFiles,
                    onOpenGuide = { showGuideDialog = true }
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 8.dp,
                        bottom = 88.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(uiState.visibleFiles, key = { it.id }) { fileItem ->
                        val isSelected = fileItem.path in uiState.selectedPaths
                        VaultFileCard(
                            item = fileItem,
                            isSelectionMode = uiState.isSelectionMode,
                            isSelected = isSelected,
                            onClick = {
                                if (uiState.isSelectionMode) {
                                    onToggleFileSelection(fileItem)
                                } else {
                                    onOpenFile(fileItem)
                                }
                            },
                            onLongClick = {
                                if (!uiState.isSelectionMode) {
                                    onEnterSelectionMode(fileItem)
                                } else {
                                    onToggleFileSelection(fileItem)
                                }
                            },
                            onToggleFavorite = { onToggleFavorite(fileItem) },
                            onOpenExternal = {
                                ExternalAppLauncher.openWithExternalApp(
                                    context,
                                    File(fileItem.path),
                                    fileItem.mimeType
                                )
                            },
                            onShare = {
                                ExternalAppLauncher.shareFile(context, File(fileItem.path), fileItem.mimeType)
                            },
                            onEditNote = {
                                noteTarget = fileItem
                                noteText = fileItem.note
                            },
                            onRename = {
                                renameTarget = fileItem
                                renameText = fileItem.name
                            },
                            onDelete = { deleteTarget = fileItem }
                        )
                    }
                }
            }
        }
    }

    // Batch Delete Confirmation Dialog
    if (showBatchDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showBatchDeleteConfirm = false },
            shape = RectangleShape,
            title = { Text("確認批量刪除檔案？") },
            text = {
                Text("確定要永久刪除選取的 ${uiState.selectedPaths.size} 個檔案嗎？此動作無法復原。")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showBatchDeleteConfirm = false
                        onDeleteSelectedFiles()
                    },
                    shape = RectangleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Text("確定刪除 (${uiState.selectedPaths.size})")
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { showBatchDeleteConfirm = false },
                    shape = RectangleShape
                ) {
                    Text("取消")
                }
            }
        )
    }

    // Rename Dialog
    renameTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            shape = RectangleShape,
            title = { Text("重新命名檔案") },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it },
                    label = { Text("新檔名（請保留副檔名）") },
                    singleLine = true,
                    shape = RectangleShape,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onRenameFile(target, renameText)
                        renameTarget = null
                    },
                    enabled = renameText.isNotBlank(),
                    shape = RectangleShape
                ) {
                    Text("儲存")
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { renameTarget = null },
                    shape = RectangleShape
                ) {
                    Text("取消")
                }
            }
        )
    }

    // Note Dialog
    noteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { noteTarget = null },
            shape = RectangleShape,
            title = { Text("編輯檔案備註") },
            text = {
                Column {
                    Text(
                        target.name,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = noteText,
                        onValueChange = { noteText = it },
                        label = { Text("備註（例如：專案群組、廠商報價）") },
                        maxLines = 3,
                        shape = RectangleShape,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onUpdateNote(target, noteText)
                        noteTarget = null
                    },
                    shape = RectangleShape
                ) {
                    Text("儲存")
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { noteTarget = null },
                    shape = RectangleShape
                ) {
                    Text("取消")
                }
            }
        )
    }

    // Single Delete Confirmation Dialog
    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            shape = RectangleShape,
            title = { Text("確認刪除檔案？") },
            text = { Text("確定要永久刪除「${target.name}」嗎？此動作無法復原。") },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteFile(target)
                        deleteTarget = null
                    },
                    shape = RectangleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Text("刪除")
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { deleteTarget = null },
                    shape = RectangleShape
                ) {
                    Text("取消")
                }
            }
        )
    }

    // Usage Guide Dialog
    if (showGuideDialog) {
        UsageGuideDialog(
            vaultDisplayPath = vaultDisplayPath,
            onDismiss = { showGuideDialog = false }
        )
    }
}

@Composable
private fun PermissionPromptCard(onGrantClick: () -> Unit) {
    Card(
        shape = RectangleShape,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer
        )
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                Icons.Default.Security,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(28.dp)
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "尚未開啟「所有檔案存取權」",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "授權「允許管理所有檔案」後，從 LINE 匯入的檔案將存入公開資料夾 Download/LINE_Vault（移除 App 也不會遺失）。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = onGrantClick,
                shape = RectangleShape,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Text("授權")
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun VaultFileCard(
    item: VaultFile,
    isSelectionMode: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    onOpenExternal: () -> Unit,
    onShare: () -> Unit,
    onEditNote: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val badgeColor = remember(item.extension) { badgeColorForExtension(item.extension) }
    val badgeText = remember(item.extension) {
        item.extension.uppercase().take(4).ifEmpty { "FILE" }
    }

    Card(
        shape = RectangleShape,
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            ),
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
            } else {
                MaterialTheme.colorScheme.surface
            }
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isSelectionMode) {
                Checkbox(
                    checked = isSelected,
                    onCheckedChange = { onClick() }
                )
                Spacer(Modifier.width(4.dp))
            }

            Surface(
                shape = RectangleShape,
                color = badgeColor.copy(alpha = 0.14f),
                modifier = Modifier.size(46.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = badgeText,
                        color = badgeColor,
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }

            Spacer(Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        shape = RectangleShape,
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Text(
                            text = item.sourceLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    Text(
                        text = "${FileFormatUtils.formatFileSize(item.sizeBytes)} • ${FileFormatUtils.formatTimestamp(item.lastModified)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (item.note.isNotBlank()) {
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = "備註：${item.note}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (!isSelectionMode) {
                IconButton(onClick = onToggleFavorite) {
                    Icon(
                        imageVector = if (item.isFavorite) Icons.Default.Star else Icons.Default.StarBorder,
                        contentDescription = "最愛",
                        tint = if (item.isFavorite) Color(0xFFFFB300) else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Box {
                    IconButton(onClick = { menuExpanded = true }) {
                        Icon(Icons.Default.MoreVert, contentDescription = "選單")
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("在 App 內開啟 / 預覽") },
                            leadingIcon = { Icon(Icons.Default.FolderOpen, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onClick()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("用其他 App 開啟") },
                            leadingIcon = { Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onOpenExternal()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("編輯備註") },
                            leadingIcon = { Icon(Icons.Default.NoteAlt, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onEditNote()
                            }
                        )
                        if (File(item.path).exists()) {
                            DropdownMenuItem(
                                text = { Text("重新命名") },
                                leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null) },
                                onClick = {
                                    menuExpanded = false
                                    onRename()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("分享檔案") },
                                leadingIcon = { Icon(Icons.Default.Share, contentDescription = null) },
                                onClick = {
                                    menuExpanded = false
                                    onShare()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("刪除檔案", color = MaterialTheme.colorScheme.error) },
                                leadingIcon = {
                                    Icon(
                                        Icons.Default.Delete,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                },
                                onClick = {
                                    menuExpanded = false
                                    onDelete()
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyVaultState(
    hasAllFilesAccess: Boolean,
    isFavoritesTab: Boolean,
    vaultDisplayPath: String,
    onPickFiles: () -> Unit,
    onOpenGuide: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            Icons.Default.FolderOpen,
            contentDescription = null,
            modifier = Modifier.size(64.dp),
            tint = MaterialTheme.colorScheme.primary
        )
        Spacer(Modifier.height(16.dp))
        Text(
            text = if (isFavoritesTab) "目前沒有星號收藏的檔案" else "目前保險箱沒有符合條件的檔案",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = when {
                isFavoritesTab -> "在檔案右側點擊星號圖示，即可將重要檔案加入「我的最愛」。"
                hasAllFilesAccess ->
                    "在 LINE 點開 .zip 或其他檔案時選擇「LINE 檔案庫」，就會立即存入本地並預覽：\n$vaultDisplayPath"
                else ->
                    "建議先點擊上方「授權」開啟所有檔案權限，或直接從 LINE 點「分享 / 開啟方式」選本 App。"
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(20.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(
                onClick = onPickFiles,
                shape = RectangleShape
            ) {
                Text("手動匯入檔案")
            }
            OutlinedButton(
                onClick = onOpenGuide,
                shape = RectangleShape
            ) {
                Text("看 LINE 搭配教學")
            }
        }
    }
}

@Composable
private fun UsageGuideDialog(
    vaultDisplayPath: String,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RectangleShape,
        title = { Text("OPPO A79 5G（Android 15）使用指南") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    "1. 建議開啟「所有檔案存取權」",
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleSmall
                )
                Text(
                    "開啟後，從 LINE 匯入的檔案會直接存在公開資料夾 Download/LINE_Vault（移除 App 也不會不見，檔案管理員也看得到）。",
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    "2. 如何把 LINE 的 .zip / 文件收進檔案庫？",
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleSmall
                )
                Text(
                    "在 LINE 聊天室點擊對方傳來的 .zip、PDF 或其他檔案時：\n" +
                        "• 選擇「開啟方式」→「LINE 檔案庫」\n" +
                        "• 或按「分享」→「LINE 檔案庫」\n" +
                        "進入預覽時檔案就已經同步存入：\n$vaultDisplayPath\n頂部也會顯示「已將檔案存入本地」提示！",
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    "3. 批量刪除與 ZIP 支援",
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleSmall
                )
                Text(
                    "• 長按任一檔案或點右上角選取圖示，即可多選與批量刪除。\n" +
                        "• ZIP 支援自動辨識 UTF-8 / Big5 (MS950) 中文檔名與密碼解壓；Office 文件可一鍵透過外部 App 開啟。",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                shape = RectangleShape
            ) {
                Text("了解")
            }
        }
    )
}

private fun badgeColorForExtension(ext: String): Color {
    return when (ext.lowercase()) {
        "zip", "7z", "rar", "tar", "gz", "tgz", "bz2" -> Color(0xFFE65100)
        "pdf" -> Color(0xFFD32F2F)
        "doc", "docx", "odt", "rtf" -> Color(0xFF1976D2)
        "xls", "xlsx", "csv", "ods" -> Color(0xFF2E7D32)
        "ppt", "pptx", "odp" -> Color(0xFFD84315)
        "jpg", "jpeg", "png", "webp", "gif", "heic", "bmp" -> Color(0xFF7B1FA2)
        "mp4", "mkv", "mov", "avi", "webm" -> Color(0xFF00838F)
        "mp3", "m4a", "wav", "aac", "ogg", "flac" -> Color(0xFFC2185B)
        "txt", "log", "json", "xml", "md", "kt", "java", "py" -> Color(0xFF455A64)
        else -> Color(0xFF546E7A)
    }
}
