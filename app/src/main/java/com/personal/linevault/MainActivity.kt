package com.personal.linevault

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.personal.linevault.ui.screens.ArchiveViewerScreen
import com.personal.linevault.ui.screens.PreviewScreen
import com.personal.linevault.ui.screens.VaultHomeScreen
import com.personal.linevault.ui.state.MainViewModel
import com.personal.linevault.ui.theme.LineFileVaultTheme

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        if (savedInstanceState == null) {
            viewModel.handleIncomingIntent(intent)
        }

        setContent {
            LineFileVaultTheme {
                val uiState by viewModel.uiState.collectAsState()

                val openDocumentsLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.OpenMultipleDocuments()
                ) { uris ->
                    if (uris.isNotEmpty()) {
                        viewModel.importManualUris(uris)
                    }
                }

                // Refresh permissions & scan whenever returning from OPPO system settings
                LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
                    viewModel.refreshAndScan()
                }

                val activePreview = uiState.activePreview
                val activeArchive = uiState.activeArchive

                when {
                    activePreview != null -> {
                        PreviewScreen(
                            target = activePreview,
                            onBack = { viewModel.closePreview() }
                        )
                    }
                    activeArchive != null -> {
                        ArchiveViewerScreen(
                            archiveFile = activeArchive.file,
                            savedLocalMessage = activeArchive.savedLocalMessage,
                            extractAllDestinationProvider = {
                                viewModel.getExtractionDestinationDir(activeArchive.file)
                            },
                            extractSingleDestinationProvider = {
                                viewModel.getSingleExtractDestinationDir()
                            },
                            onPreviewExtractedFile = { extractedFile ->
                                viewModel.openLocalFile(extractedFile, fromArchive = true)
                            },
                            onExtractedSuccess = { destDir, count ->
                                viewModel.notifyExtractionSuccess(destDir, count)
                            },
                            onBack = { viewModel.closeArchive() }
                        )
                    }
                    else -> {
                        VaultHomeScreen(
                            uiState = uiState,
                            vaultDisplayPath = viewModel.getPublicVaultDisplayPath(),
                            onSearchChange = viewModel::updateSearchQuery,
                            onCategorySelected = viewModel::selectCategory,
                            onSourceSelected = viewModel::selectSource,
                            onSortSelected = viewModel::selectSortOrder,
                            onRefresh = viewModel::refreshAndScan,
                            onOpenFile = viewModel::openVaultFile,
                            onToggleFavorite = viewModel::toggleFavorite,
                            onUpdateNote = viewModel::updateNote,
                            onRenameFile = viewModel::renameFile,
                            onDeleteFile = viewModel::deleteFile,
                            onEnterSelectionMode = viewModel::enterSelectionMode,
                            onExitSelectionMode = viewModel::exitSelectionMode,
                            onToggleFileSelection = viewModel::toggleFileSelection,
                            onSelectAllVisible = viewModel::selectAllVisible,
                            onDeleteSelectedFiles = viewModel::deleteSelectedFiles,
                            onPickImportFiles = { openDocumentsLauncher.launch(arrayOf("*/*")) },
                            onConsumeStatus = viewModel::consumeStatusMessage
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        viewModel.handleIncomingIntent(intent)
    }
}
