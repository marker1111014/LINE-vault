package com.personal.linevault.ui.screens

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Unarchive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.personal.linevault.archive.ArchiveEncodingOption
import com.personal.linevault.archive.ArchiveEntryItem
import com.personal.linevault.archive.ArchiveExtractResult
import com.personal.linevault.archive.ArchiveLoadResult
import com.personal.linevault.archive.ArchiveReader
import com.personal.linevault.util.ExternalAppLauncher
import com.personal.linevault.util.FileFormatUtils
import kotlinx.coroutines.launch
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArchiveViewerScreen(
    archiveFile: File,
    savedLocalMessage: String? = null,
    extractAllDestinationProvider: () -> File,
    extractSingleDestinationProvider: () -> File,
    onPreviewExtractedFile: (File) -> Unit,
    onExtractedSuccess: (File, Int) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var showSavedBanner by remember(archiveFile.absolutePath, savedLocalMessage) {
        mutableStateOf(!savedLocalMessage.isNullOrBlank())
    }
    var encodingOption by remember(archiveFile.absolutePath) { mutableStateOf(ArchiveEncodingOption.AUTO) }
    var password by remember(archiveFile.absolutePath) { mutableStateOf<String?>(null) }
    var showPasswordDialog by remember { mutableStateOf(false) }
    var passwordInput by remember { mutableStateOf("") }
    var passwordPromptHint by remember { mutableStateOf("此壓縮檔需要密碼") }
    var pendingActionAfterPassword by remember { mutableStateOf<(() -> Unit)?>(null) }

    var loadState by remember(archiveFile.absolutePath) { mutableStateOf<ArchiveLoadResult?>(null) }
    var isBusy by remember { mutableStateOf(true) }
    var currentDir by remember(archiveFile.absolutePath) { mutableStateOf("") }
    var searchQuery by remember(archiveFile.absolutePath) { mutableStateOf("") }
    var showSearch by remember { mutableStateOf(false) }
    var showEncodingMenu by remember { mutableStateOf(false) }

    fun reloadArchive() {
        scope.launch {
            isBusy = true
            val result = ArchiveReader.listEntries(archiveFile, encodingOption, password)
            loadState = result
            isBusy = false
            if (result is ArchiveLoadResult.PasswordRequired) {
                passwordPromptHint = result.message
                pendingActionAfterPassword = { reloadArchive() }
                showPasswordDialog = true
            }
        }
    }

    LaunchedEffect(archiveFile.absolutePath, encodingOption) {
        currentDir = ""
        reloadArchive()
    }

    BackHandler {
        if (currentDir.isNotEmpty() && searchQuery.isEmpty()) {
            currentDir = if ('/' in currentDir) currentDir.substringBeforeLast('/') else ""
        } else {
            onBack()
        }
    }

    fun openEntryPreview(entry: ArchiveEntryItem, externalOnly: Boolean = false) {
        scope.launch {
            isBusy = true
            val res = ArchiveReader.extractEntryToCache(
                archiveFile = archiveFile,
                entryFullPath = entry.fullPath,
                cacheBaseDir = context.cacheDir,
                encodingOption = encodingOption,
                password = password
            )
            isBusy = false
            when (res) {
                is ArchiveExtractResult.Success -> {
                    val file = res.extractedFiles.firstOrNull()
                    if (file != null) {
                        if (externalOnly) {
                            ExternalAppLauncher.openWithExternalApp(context, file)
                        } else {
                            onPreviewExtractedFile(file)
                        }
                    } else {
                        Toast.makeText(context, "找不到解壓後的檔案", Toast.LENGTH_SHORT).show()
                    }
                }
                is ArchiveExtractResult.PasswordRequired -> {
                    passwordPromptHint = res.message
                    pendingActionAfterPassword = { openEntryPreview(entry, externalOnly) }
                    showPasswordDialog = true
                }
                is ArchiveExtractResult.Error -> {
                    Toast.makeText(context, res.message, Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    fun extractAll() {
        scope.launch {
            isBusy = true
            val destDir = extractAllDestinationProvider()
            val res = ArchiveReader.extractAllToFolder(
                archiveFile = archiveFile,
                destinationDir = destDir,
                encodingOption = encodingOption,
                password = password
            )
            isBusy = false
            when (res) {
                is ArchiveExtractResult.Success -> {
                    Toast.makeText(
                        context,
                        "已全部解壓 (${res.extractedFiles.size} 個檔案) 至 ${destDir.name}",
                        Toast.LENGTH_LONG
                    ).show()
                    onExtractedSuccess(destDir, res.extractedFiles.size)
                }
                is ArchiveExtractResult.PasswordRequired -> {
                    passwordPromptHint = res.message
                    pendingActionAfterPassword = { extractAll() }
                    showPasswordDialog = true
                }
                is ArchiveExtractResult.Error -> {
                    Toast.makeText(context, res.message, Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    fun extractSingle(entry: ArchiveEntryItem) {
        scope.launch {
            isBusy = true
            val destDir = extractSingleDestinationProvider()
            val res = ArchiveReader.extractSingleToFolder(
                archiveFile = archiveFile,
                entryFullPath = entry.fullPath,
                destinationDir = destDir,
                encodingOption = encodingOption,
                password = password
            )
            isBusy = false
            when (res) {
                is ArchiveExtractResult.Success -> {
                    val saved = res.extractedFiles.firstOrNull()
                    Toast.makeText(
                        context,
                        "已儲存：${saved?.name ?: entry.name}",
                        Toast.LENGTH_LONG
                    ).show()
                    onExtractedSuccess(destDir, res.extractedFiles.size)
                }
                is ArchiveExtractResult.PasswordRequired -> {
                    passwordPromptHint = res.message
                    pendingActionAfterPassword = { extractSingle(entry) }
                    showPasswordDialog = true
                }
                is ArchiveExtractResult.Error -> {
                    Toast.makeText(context, res.message, Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = archiveFile.name,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.titleMedium
                        )
                        val subtitle = when (val st = loadState) {
                            is ArchiveLoadResult.Success ->
                                "${st.entries.count { !it.isDirectory }} 個檔案 • 編碼：${st.activeEncodingLabel}"
                            else -> FileFormatUtils.formatFileSize(archiveFile.length())
                        }
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = {
                        if (currentDir.isNotEmpty() && searchQuery.isEmpty()) {
                            currentDir = if ('/' in currentDir) currentDir.substringBeforeLast('/') else ""
                        } else {
                            onBack()
                        }
                    }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    IconButton(onClick = { showSearch = !showSearch }) {
                        Icon(
                            if (showSearch) Icons.Default.Close else Icons.Default.Search,
                            contentDescription = "搜尋壓縮檔內檔案"
                        )
                    }
                    Box {
                        IconButton(onClick = { showEncodingMenu = true }) {
                            Icon(Icons.Default.Translate, contentDescription = "切換檔名編碼")
                        }
                        DropdownMenu(
                            expanded = showEncodingMenu,
                            onDismissRequest = { showEncodingMenu = false }
                        ) {
                            ArchiveEncodingOption.entries.forEach { option ->
                                if (option == ArchiveEncodingOption.AUTO || option.charset != null) {
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                if (option == encodingOption) "✓ ${option.label}" else option.label
                                            )
                                        },
                                        onClick = {
                                            showEncodingMenu = false
                                            encodingOption = option
                                        }
                                    )
                                }
                            }
                        }
                    }
                    IconButton(onClick = { extractAll() }) {
                        Icon(Icons.Default.Unarchive, contentDescription = "全部解壓縮")
                    }
                    IconButton(onClick = {
                        ExternalAppLauncher.openWithExternalApp(context, archiveFile)
                    }) {
                        Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = "外部開啟")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            if (showSavedBanner && !savedLocalMessage.isNullOrBlank()) {
                SavedLocalNoticeBanner(
                    message = savedLocalMessage,
                    onDismiss = { showSavedBanner = false }
                )
            }

            if (showSearch) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("搜尋壓縮檔內的檔名...") },
                    singleLine = true,
                    shape = RectangleShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Default.Close, contentDescription = "清除")
                            }
                        }
                    }
                )
            }

            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = RectangleShape,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    val pathText = if (searchQuery.isNotBlank()) {
                        "搜尋結果：「$searchQuery」"
                    } else if (currentDir.isEmpty()) {
                        "壓縮檔根目錄"
                    } else {
                        "根目錄 / ${currentDir.replace("/", " / ")}"
                    }
                    Text(
                        text = pathText,
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (currentDir.isNotEmpty() && searchQuery.isBlank()) {
                        TextButton(
                            onClick = {
                                currentDir = if ('/' in currentDir) currentDir.substringBeforeLast('/') else ""
                            },
                            shape = RectangleShape,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                        ) {
                            Text("上一層")
                        }
                    }
                }
            }

            Box(modifier = Modifier.fillMaxSize()) {
                when (val state = loadState) {
                    null -> {
                        if (isBusy) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator()
                            }
                        }
                    }
                    is ArchiveLoadResult.PasswordRequired -> {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                Icons.Default.Lock,
                                contentDescription = null,
                                modifier = Modifier.size(56.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(Modifier.height(12.dp))
                            Text(state.message, style = MaterialTheme.typography.bodyLarge)
                            Spacer(Modifier.height(16.dp))
                            Button(
                                onClick = { showPasswordDialog = true },
                                shape = RectangleShape
                            ) {
                                Text("輸入密碼解鎖")
                            }
                        }
                    }
                    is ArchiveLoadResult.UnsupportedFormat, is ArchiveLoadResult.Error -> {
                        val message = when (state) {
                            is ArchiveLoadResult.UnsupportedFormat -> state.message
                            is ArchiveLoadResult.Error -> state.message
                            else -> ""
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                Icons.Default.FolderZip,
                                contentDescription = null,
                                modifier = Modifier.size(56.dp),
                                tint = MaterialTheme.colorScheme.secondary
                            )
                            Spacer(Modifier.height(12.dp))
                            Text(message, style = MaterialTheme.typography.bodyLarge)
                            Spacer(Modifier.height(16.dp))
                            Button(
                                onClick = {
                                    ExternalAppLauncher.openWithExternalApp(context, archiveFile)
                                },
                                shape = RectangleShape
                            ) {
                                Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text("用系統其他 App 開啟")
                            }
                        }
                    }
                    is ArchiveLoadResult.Success -> {
                        val visibleEntries = remember(state.entries, currentDir, searchQuery) {
                            val q = searchQuery.trim().lowercase()
                            if (q.isNotEmpty()) {
                                state.entries.filter { !it.isDirectory && it.name.lowercase().contains(q) }
                            } else {
                                state.entries.filter { it.parentPath == currentDir }
                            }
                        }

                        if (visibleEntries.isEmpty()) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text("此目錄沒有項目", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(visibleEntries, key = { it.fullPath }) { entry ->
                                    ArchiveEntryRow(
                                        entry = entry,
                                        showFullPath = searchQuery.isNotBlank(),
                                        onClick = {
                                            if (entry.isDirectory) {
                                                currentDir = entry.fullPath
                                            } else {
                                                openEntryPreview(entry, externalOnly = false)
                                            }
                                        },
                                        onOpenExternal = { openEntryPreview(entry, externalOnly = true) },
                                        onExtractSingle = { extractSingle(entry) }
                                    )
                                }
                            }
                        }
                    }
                }

                if (isBusy && loadState != null) {
                    Surface(
                        color = Color.Black.copy(alpha = 0.25f),
                        shape = RectangleShape,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Card(shape = RectangleShape) {
                                Row(
                                    modifier = Modifier.padding(20.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    CircularProgressIndicator(modifier = Modifier.size(24.dp))
                                    Spacer(Modifier.width(12.dp))
                                    Text("處理壓縮檔中...")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showPasswordDialog) {
        AlertDialog(
            onDismissRequest = { showPasswordDialog = false },
            shape = RectangleShape,
            title = { Text("輸入壓縮檔密碼") },
            text = {
                Column {
                    Text(passwordPromptHint, style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = passwordInput,
                        onValueChange = { passwordInput = it },
                        label = { Text("密碼") },
                        singleLine = true,
                        shape = RectangleShape,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        password = passwordInput
                        showPasswordDialog = false
                        pendingActionAfterPassword?.invoke()
                    },
                    shape = RectangleShape
                ) {
                    Text("確定")
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { showPasswordDialog = false },
                    shape = RectangleShape
                ) {
                    Text("取消")
                }
            }
        )
    }
}

@Composable
private fun ArchiveEntryRow(
    entry: ArchiveEntryItem,
    showFullPath: Boolean,
    onClick: () -> Unit,
    onOpenExternal: () -> Unit,
    onExtractSingle: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Card(
        shape = RectangleShape,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = RectangleShape,
                color = if (entry.isDirectory) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceVariant
                },
                modifier = Modifier.size(42.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = when {
                            entry.isDirectory -> Icons.Default.Folder
                            FileFormatUtils.isArchive(entry.extension) -> Icons.Default.FolderZip
                            else -> Icons.AutoMirrored.Filled.InsertDriveFile
                        },
                        contentDescription = null,
                        tint = if (entry.isDirectory) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
            }

            Spacer(Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = entry.name,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (entry.isEncrypted) {
                        Spacer(Modifier.width(6.dp))
                        Icon(
                            Icons.Default.Lock,
                            contentDescription = "已加密",
                            modifier = Modifier.size(14.dp),
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
                val info = buildString {
                    if (entry.isDirectory) {
                        append("資料夾")
                    } else {
                        append(FileFormatUtils.formatFileSize(entry.size))
                        if (entry.extension.isNotEmpty()) {
                            append(" • ${entry.extension.uppercase()}")
                        }
                    }
                    if (showFullPath && entry.parentPath.isNotEmpty()) {
                        append(" • ${entry.parentPath}")
                    }
                }
                Text(
                    text = info,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (!entry.isDirectory) {
                Box {
                    IconButton(onClick = { menuExpanded = true }) {
                        Icon(Icons.Default.MoreVert, contentDescription = "更多操作")
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("直接預覽") },
                            leadingIcon = { Icon(Icons.AutoMirrored.Filled.InsertDriveFile, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onClick()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("用外部 App 開啟") },
                            leadingIcon = { Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onOpenExternal()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("解壓此檔到 LINE_Vault") },
                            leadingIcon = { Icon(Icons.Default.Download, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onExtractSingle()
                            }
                        )
                    }
                }
            }
        }
    }
}
