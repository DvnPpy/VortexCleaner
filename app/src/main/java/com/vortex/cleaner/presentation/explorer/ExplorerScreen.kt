package com.vortex.cleaner.presentation.explorer

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Deselect
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOff
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SdStorage
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vortex.cleaner.core.storage.BrowserFolderItem
import com.vortex.cleaner.core.storage.StorageVolumeInfo
import com.vortex.cleaner.core.util.ByteFormatter
import com.vortex.cleaner.core.util.DateFormatter
import com.vortex.cleaner.data.local.entity.FileCategory
import com.vortex.cleaner.data.local.entity.StorageLocation
import com.vortex.cleaner.domain.model.FileSortOption
import com.vortex.cleaner.domain.model.StorageScopeFilter
import com.vortex.cleaner.presentation.components.DeleteConfirmationDialog
import com.vortex.cleaner.presentation.components.FileListItem
import com.vortex.cleaner.presentation.components.MoveFilesDialog
import com.vortex.cleaner.presentation.components.SmallPillTag
import com.vortex.cleaner.presentation.components.StickyDeletionBar
import com.vortex.cleaner.presentation.components.StorageLocationBadge
import com.vortex.cleaner.ui.theme.AmoledBlack
import com.vortex.cleaner.ui.theme.ElectricViolet
import com.vortex.cleaner.ui.theme.NeonCyan
import com.vortex.cleaner.ui.theme.TextMuted
import com.vortex.cleaner.ui.theme.TextPrimary
import com.vortex.cleaner.ui.theme.TextSecondary
import com.vortex.cleaner.ui.theme.VortexBorder
import com.vortex.cleaner.ui.theme.VortexError
import com.vortex.cleaner.ui.theme.VortexSuccess
import com.vortex.cleaner.ui.theme.VortexSurface
import com.vortex.cleaner.ui.theme.VortexSurfaceVariant
import com.vortex.cleaner.ui.theme.VortexWarning
import java.util.Locale

data class ExplorerPresetRequest(
    val token: Long,
    val category: FileCategory?,
    val minSizeBytes: Long,
    val storageScope: StorageScopeFilter = StorageScopeFilter.MIXED
)

@Composable
fun ExplorerScreen(
    presetRequest: ExplorerPresetRequest? = null,
    onShowMessage: (String) -> Unit = {},
    viewModel: ExplorerViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var sortMenuExpanded by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var showMoveDialog by remember { mutableStateOf(false) }
    var isOptionsMinimized by rememberSaveable { mutableStateOf(false) }

    // Tekan tombol Back HP untuk naik ke folder induk saat berada di dalam subfolder Mode Folder
    BackHandler(
        enabled = state.viewMode == ExplorerViewMode.FOLDER_WIZTREE && state.folderBrowser.canNavigateUp
    ) {
        viewModel.navigateUpDirectory()
    }

    LaunchedEffect(Unit) {
        viewModel.refreshVolumes()
    }

    LaunchedEffect(presetRequest?.token) {
        if (presetRequest != null) {
            viewModel.applyPresetFilter(
                category = presetRequest.category,
                minSizeBytes = presetRequest.minSizeBytes,
                storageScope = presetRequest.storageScope
            )
        }
    }

    fun openExternalFile(path: String) {
        if (path.contains("/Android/data") || path.contains("/Android/obb")) {
            onShowMessage("Menyiapkan pratinjau file terproteksi via Shizuku/Root...")
        }
        viewModel.openFileExternal(context, path, onShowMessage)
    }

    if (showDeleteDialog) {
        DeleteConfirmationDialog(
            fileCount = state.selectedFileCount,
            folderCount = state.selectedFolderCount,
            totalBytes = state.selectedBytes,
            privilegeMode = state.privilegeMode,
            onConfirm = {
                showDeleteDialog = false
                viewModel.executeBulkDelete(context)
            },
            onDismiss = { showDeleteDialog = false }
        )
    }

    if (showMoveDialog) {
        MoveFilesDialog(
            fileCount = state.selectedFileCount,
            folderCount = state.selectedFolderCount,
            totalBytes = state.selectedBytes,
            mountedVolumes = state.mountedVolumes,
            onConfirmMove = { config ->
                showMoveDialog = false
                viewModel.executeMoveFiles(context, config)
            },
            onDismiss = { showMoveDialog = false }
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AmoledBlack)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Compact Top Header: Title + Sort + Minimize/Expand Toggle
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = "Jelajah",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                        if (isOptionsMinimized) {
                            SmallPillTag(
                                text = if (state.viewMode == ExplorerViewMode.FOLDER_WIZTREE) "Folder" else "Indeks",
                                color = NeonCyan
                            )
                            val activeSizePill = ExplorerSizeThreshold.entries.firstOrNull {
                                it.minBytes == state.filter.minSizeBytes
                            }
                            if (state.viewMode == ExplorerViewMode.INDEX_TIMELINE && activeSizePill != null) {
                                SmallPillTag(
                                    text = activeSizePill.label,
                                    color = VortexError
                                )
                            }
                            if (state.filter.searchQuery.isNotBlank()) {
                                SmallPillTag(
                                    text = "\"${state.filter.searchQuery}\"",
                                    color = ElectricViolet
                                )
                            }
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box {
                            Surface(
                                onClick = { sortMenuExpanded = true },
                                shape = RoundedCornerShape(8.dp),
                                color = VortexSurfaceVariant,
                                border = BorderStroke(1.dp, VortexBorder)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.Sort,
                                        contentDescription = "Urutkan",
                                        tint = NeonCyan,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = state.filter.sortOption.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = TextPrimary,
                                        maxLines = 1
                                    )
                                }
                            }

                            DropdownMenu(
                                expanded = sortMenuExpanded,
                                onDismissRequest = { sortMenuExpanded = false },
                                containerColor = VortexSurfaceVariant
                            ) {
                                FileSortOption.entries.forEach { option ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = option.label,
                                                color = if (state.filter.sortOption == option) NeonCyan else TextPrimary,
                                                fontWeight = if (state.filter.sortOption == option) FontWeight.Bold else FontWeight.Normal
                                            )
                                        },
                                        onClick = {
                                            viewModel.selectSortOption(option)
                                            sortMenuExpanded = false
                                        }
                                    )
                                }
                            }
                        }

                        // Tombol Minimize / Expand panel opsi atas
                        Surface(
                            onClick = { isOptionsMinimized = !isOptionsMinimized },
                            shape = RoundedCornerShape(8.dp),
                            color = if (isOptionsMinimized) NeonCyan.copy(alpha = 0.16f) else VortexSurfaceVariant,
                            border = BorderStroke(
                                1.dp,
                                if (isOptionsMinimized) NeonCyan.copy(alpha = 0.65f) else VortexBorder
                            )
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Icon(
                                    imageVector = if (isOptionsMinimized) Icons.Rounded.ExpandMore else Icons.Rounded.ExpandLess,
                                    contentDescription = if (isOptionsMinimized) "Tampilkan Opsi" else "Ciutkan Opsi",
                                    tint = if (isOptionsMinimized) NeonCyan else TextSecondary,
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(
                                    text = if (isOptionsMinimized) "Opsi" else "Ciutkan",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isOptionsMinimized) NeonCyan else TextSecondary,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }

                // Panel Opsi Atas yang Ringkas & Dapat Di-Minimize
                AnimatedVisibility(
                    visible = !isOptionsMinimized,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically()
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        // Slim Segmented Mode Toggle: Mode Folder (WizTree) | Mode Indeks & Bulan
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(VortexSurface)
                                .padding(3.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            ExplorerViewMode.entries.forEach { mode ->
                                val selected = state.viewMode == mode
                                val icon = if (mode == ExplorerViewMode.FOLDER_WIZTREE) {
                                    Icons.Rounded.AccountTree
                                } else {
                                    Icons.Rounded.CalendarMonth
                                }
                                Surface(
                                    onClick = { viewModel.selectViewMode(mode) },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(7.dp),
                                    color = if (selected) NeonCyan.copy(alpha = 0.18f) else Color.Transparent,
                                    border = if (selected) BorderStroke(1.dp, NeonCyan.copy(alpha = 0.65f)) else null
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 5.dp),
                                        horizontalArrangement = Arrangement.Center,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = icon,
                                            contentDescription = null,
                                            tint = if (selected) NeonCyan else TextMuted,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Spacer(Modifier.width(5.dp))
                                        Text(
                                            text = mode.label,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (selected) NeonCyan else TextSecondary,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }

                        // Compact Slim Search Bar (38dp tinggi — hemat ruang layar)
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(38.dp),
                            shape = RoundedCornerShape(10.dp),
                            color = VortexSurface,
                            border = BorderStroke(
                                1.dp,
                                if (state.filter.searchQuery.isNotEmpty()) NeonCyan.copy(alpha = 0.6f) else VortexBorder
                            )
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Search,
                                    contentDescription = null,
                                    tint = NeonCyan,
                                    modifier = Modifier.size(16.dp)
                                )
                                Box(
                                    modifier = Modifier.weight(1f),
                                    contentAlignment = Alignment.CenterStart
                                ) {
                                    if (state.filter.searchQuery.isEmpty()) {
                                        Text(
                                            text = if (state.viewMode == ExplorerViewMode.FOLDER_WIZTREE) {
                                                "Cari folder / file di direktori ini..."
                                            } else {
                                                "Cari file atau folder terindeks..."
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = TextMuted,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    BasicTextField(
                                        value = state.filter.searchQuery,
                                        onValueChange = viewModel::updateSearchQuery,
                                        singleLine = true,
                                        textStyle = MaterialTheme.typography.bodySmall.copy(color = TextPrimary),
                                        cursorBrush = SolidColor(NeonCyan),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                                if (state.filter.searchQuery.isNotEmpty()) {
                                    IconButton(
                                        onClick = { viewModel.updateSearchQuery("") },
                                        modifier = Modifier.size(24.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = "Hapus Pencarian",
                                            tint = TextSecondary,
                                            modifier = Modifier.size(15.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (state.viewMode == ExplorerViewMode.FOLDER_WIZTREE) {
                WizTreeFolderBrowserContent(
                    browser = state.folderBrowser,
                    mountedVolumes = state.mountedVolumes,
                    selectedCount = state.selectedCount,
                    isOptionsMinimized = isOptionsMinimized,
                    onSelectVolume = viewModel::selectVolumeRoot,
                    onOpenFolder = viewModel::openDirectory,
                    onNavigateUp = { viewModel.navigateUpDirectory() },
                    onRefresh = viewModel::refreshCurrentDirectory,
                    onToggleCurrentFolderWhitelist = { viewModel.toggleCurrentFolderWhitelist(onShowMessage) },
                    onToggleSelectAllEntries = viewModel::toggleSelectAllInCurrentFolder,
                    onToggleFolderSelect = viewModel::toggleFolderSelection,
                    onToggleFolderWhitelist = { folder -> viewModel.toggleFolderWhitelist(folder, onShowMessage) },
                    onOpenFile = ::openExternalFile,
                    onToggleFileSelect = viewModel::toggleLiveFileSelection,
                    onToggleFileWhitelist = { file, wl -> viewModel.toggleLiveFileWhitelist(file, wl, onShowMessage) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                )
            } else {
                IndexedTimelineExplorerContent(
                    state = state,
                    isOptionsMinimized = isOptionsMinimized,
                    onSelectStorageScope = viewModel::selectStorageScope,
                    onSelectMinSizeBytes = viewModel::selectMinSizeThreshold,
                    onSelectCategory = viewModel::selectCategory,
                    onSelectYearMonth = viewModel::selectYearMonth,
                    onToggleSelectAllVisible = viewModel::toggleSelectAllVisible,
                    onOpenFile = ::openExternalFile,
                    onToggleFileSelect = viewModel::toggleFileSelection,
                    onToggleFileWhitelist = { path, wl -> viewModel.toggleWhitelist(path, wl, onShowMessage) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                )
            }
        }

        // Sticky Deletion & Move Bottom Bar (mendukung Hapus & Pindah untuk File maupun Folder!)
        StickyDeletionBar(
            selectedCount = state.selectedFileCount,
            selectedFolderCount = state.selectedFolderCount,
            selectedBytes = state.selectedBytes,
            onClearSelection = viewModel::clearAllSelections,
            onMoveClick = { showMoveDialog = true },
            onDeleteClick = { showDeleteDialog = true },
            modifier = Modifier.align(Alignment.BottomCenter)
        )
    }
}

@Composable
private fun WizTreeFolderBrowserContent(
    browser: FolderBrowserState,
    mountedVolumes: List<StorageVolumeInfo>,
    selectedCount: Int,
    isOptionsMinimized: Boolean,
    onSelectVolume: (StorageVolumeInfo) -> Unit,
    onOpenFolder: (String) -> Unit,
    onNavigateUp: () -> Unit,
    onRefresh: () -> Unit,
    onToggleCurrentFolderWhitelist: () -> Unit,
    onToggleSelectAllEntries: () -> Unit,
    onToggleFolderSelect: (BrowserFolderItem, Boolean) -> Unit,
    onToggleFolderWhitelist: (BrowserFolderItem) -> Unit,
    onOpenFile: (String) -> Unit,
    onToggleFileSelect: (com.vortex.cleaner.data.local.entity.FileEntity, Boolean) -> Unit,
    onToggleFileWhitelist: (com.vortex.cleaner.data.local.entity.FileEntity, Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        // Storage Volume Selector (Internal & External SD Card) — ikut diringkas saat minimize
        AnimatedVisibility(
            visible = !isOptionsMinimized && mountedVolumes.isNotEmpty(),
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically()
        ) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(
                    items = mountedVolumes,
                    key = { it.rootPath }
                ) { volume ->
                    val isSelected = browser.activeVolumeRoot == volume.rootPath.trimEnd('/')
                    val accent = if (volume.location == StorageLocation.EXTERNAL_SD) VortexWarning else NeonCyan
                    val icon = if (volume.location == StorageLocation.EXTERNAL_SD) {
                        Icons.Rounded.SdStorage
                    } else {
                        Icons.Rounded.Smartphone
                    }
                    Surface(
                        onClick = { onSelectVolume(volume) },
                        shape = RoundedCornerShape(9.dp),
                        color = if (isSelected) accent.copy(alpha = 0.16f) else VortexSurface,
                        border = BorderStroke(1.dp, if (isSelected) accent else VortexBorder)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                tint = accent,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = buildString {
                                    append(volume.label)
                                    if (volume.totalBytes > 0L) {
                                        append(" (${ByteFormatter.format(volume.usedBytes)}/${ByteFormatter.format(volume.totalBytes)})")
                                    }
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isSelected) accent else TextPrimary,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        // Clickable Compact Breadcrumb Navigation Bar + Back, Lock Folder & Refresh Buttons
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp),
            shape = RoundedCornerShape(10.dp),
            color = VortexSurface,
            border = BorderStroke(1.dp, VortexBorder)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (browser.canNavigateUp) {
                    IconButton(
                        onClick = onNavigateUp,
                        modifier = Modifier.size(30.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Folder Induk",
                            tint = NeonCyan,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }

                LazyRow(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    contentPadding = PaddingValues(horizontal = 4.dp)
                ) {
                    itemsIndexed(browser.breadcrumbs) { idx, seg ->
                        val isLast = idx == browser.breadcrumbs.lastIndex
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { onOpenFolder(seg.path) }
                                .padding(horizontal = 4.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = seg.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isLast) NeonCyan else TextSecondary,
                                fontWeight = if (isLast) FontWeight.Bold else FontWeight.Normal,
                                maxLines = 1
                            )
                        }
                        if (!isLast) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription = null,
                                tint = TextMuted,
                                modifier = Modifier.size(13.dp)
                            )
                        }
                    }
                }

                if (browser.canNavigateUp) {
                    IconButton(
                        onClick = onToggleCurrentFolderWhitelist,
                        modifier = Modifier.size(30.dp)
                    ) {
                        Icon(
                            imageVector = if (browser.isCurrentFolderWhitelisted) {
                                Icons.Rounded.Lock
                            } else {
                                Icons.Rounded.LockOpen
                            },
                            contentDescription = if (browser.isCurrentFolderWhitelisted) {
                                "Buka Kunci Folder Ini"
                            } else {
                                "Kunci (Whitelist) Folder Ini & Semua Subfolder"
                            },
                            tint = if (browser.isCurrentFolderWhitelisted) VortexSuccess else TextSecondary,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }

                IconButton(
                    onClick = onRefresh,
                    modifier = Modifier.size(30.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Muat Ulang Folder",
                        tint = TextSecondary,
                        modifier = Modifier.size(17.dp)
                    )
                }
            }
        }

        if (browser.isCurrentFolderWhitelisted) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 2.dp),
                shape = RoundedCornerShape(8.dp),
                color = VortexSuccess.copy(alpha = 0.12f),
                border = BorderStroke(1.dp, VortexSuccess.copy(alpha = 0.45f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = VortexSuccess,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = if (browser.isCurrentFolderInheritedWhitelisted && !browser.isCurrentFolderDirectlyWhitelisted) {
                            "Folder ini & seluruh isinya terkunci otomatis dari folder induk (Whitelist)."
                        } else {
                            "Folder ini dikunci (Whitelist) — seluruh subfolder & file di dalamnya dilindungi otomatis."
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = VortexSuccess
                    )
                }
            }
        }

        // Compact Current Folder Summary + Live Calculation Status + Pilih Semua
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = ByteFormatter.format(browser.knownTotalBytes),
                    style = MaterialTheme.typography.labelMedium,
                    color = NeonCyan,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "• ${browser.folders.size} dir • ${browser.files.size} file",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (browser.calculatingFolderCount > 0) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(11.dp),
                        strokeWidth = 1.6.dp,
                        color = ElectricViolet
                    )
                }
            }

            if (browser.selectableFolderEntryCount > 0) {
                Surface(
                    onClick = onToggleSelectAllEntries,
                    shape = RoundedCornerShape(8.dp),
                    color = if (browser.allFolderEntriesSelected) VortexError.copy(alpha = 0.16f) else NeonCyan.copy(alpha = 0.15f),
                    border = BorderStroke(
                        1.dp,
                        if (browser.allFolderEntriesSelected) VortexError.copy(alpha = 0.6f) else NeonCyan.copy(alpha = 0.6f)
                    )
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = if (browser.allFolderEntriesSelected) Icons.Rounded.Deselect else Icons.Rounded.SelectAll,
                            contentDescription = null,
                            tint = if (browser.allFolderEntriesSelected) VortexError else NeonCyan,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = if (browser.allFolderEntriesSelected) {
                                "Batal (${browser.selectableFolderEntryCount})"
                            } else {
                                "Pilih Semua (${browser.selectableFolderEntryCount})"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (browser.allFolderEntriesSelected) VortexError else NeonCyan,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        // Non-blocking loading bar strip when any subfolder size is still computing
        if (browser.calculatingFolderCount > 0) {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
                    .height(2.dp)
                    .clip(RoundedCornerShape(999.dp)),
                color = ElectricViolet,
                trackColor = VortexSurfaceVariant
            )
            Spacer(Modifier.height(4.dp))
        }

        when {
            browser.isInitialLoading -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(color = NeonCyan)
                        Text(
                            text = "Membaca isi folder...",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
                        )
                    }
                }
            }

            browser.isUnreadable -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = null,
                            tint = VortexWarning,
                            modifier = Modifier.size(44.dp)
                        )
                        Text(
                            text = "Folder Terproteksi Sistem Android",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary
                        )
                        Text(
                            text = "Aktifkan Akses Semua File atau Shizuku/Root di Pengaturan agar folder ini dapat dijelajahi.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                }
            }

            browser.folders.isEmpty() && browser.files.isEmpty() -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(24.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FolderOff,
                            contentDescription = null,
                            tint = TextMuted,
                            modifier = Modifier.size(44.dp)
                        )
                        Text(
                            text = "Folder Ini Kosong",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary
                        )
                        Text(
                            text = "Tidak ada subfolder atau file yang cocok di lokasi ini.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                }
            }

            else -> {
                val totalKnown = browser.knownTotalBytes.coerceAtLeast(1L)
                val largestEntry = browser.largestEntryBytes.coerceAtLeast(1L)

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentPadding = PaddingValues(
                        start = 12.dp,
                        end = 12.dp,
                        top = 2.dp,
                        bottom = if (selectedCount > 0) 96.dp else 14.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    // Folder WizTree Rows (pilih hapus/pindah, kunci Whitelist rekursif, atau ketuk untuk masuk!)
                    items(
                        items = browser.folders,
                        key = { "dir:${it.path}" }
                    ) { folder ->
                        WizTreeFolderRow(
                            folder = folder,
                            totalParentBytes = totalKnown,
                            largestSiblingBytes = largestEntry,
                            onClick = { onOpenFolder(folder.path) },
                            onToggleSelect = { checked -> onToggleFolderSelect(folder, checked) },
                            onToggleWhitelist = { onToggleFolderWhitelist(folder) }
                        )
                    }

                    // File Rows di dalam folder saat ini
                    items(
                        items = browser.files,
                        key = { "file:${it.path}" }
                    ) { file ->
                        FileListItem(
                            file = file,
                            onOpenFile = { onOpenFile(file.path) },
                            onToggleSelect = { checked -> onToggleFileSelect(file, checked) },
                            onToggleWhitelist = { whitelisted -> onToggleFileWhitelist(file, whitelisted) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WizTreeFolderRow(
    folder: BrowserFolderItem,
    totalParentBytes: Long,
    largestSiblingBytes: Long,
    onClick: () -> Unit,
    onToggleSelect: (Boolean) -> Unit,
    onToggleWhitelist: () -> Unit
) {
    val sharePercent = if (!folder.isCalculating && folder.sizeBytes >= 0L && totalParentBytes > 0L) {
        (folder.sizeBytes.toDouble() / totalParentBytes.toDouble() * 100.0).coerceIn(0.0, 100.0)
    } else {
        0.0
    }
    val barTargetFraction = if (!folder.isCalculating && folder.sizeBytes > 0L && largestSiblingBytes > 0L) {
        (folder.sizeBytes.toFloat() / largestSiblingBytes.toFloat()).coerceIn(0.03f, 1f)
    } else {
        0f
    }
    val animatedBarFraction by animateFloatAsState(
        targetValue = barTargetFraction,
        animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
        label = "wiztree_bar"
    )

    val pulseTransition = rememberInfiniteTransition(label = "folder_loading_pulse")
    val pulseAlpha by pulseTransition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(700, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "folder_pulse_alpha"
    )

    val folderTint = when {
        folder.isWhitelisted -> VortexSuccess
        folder.isSelectedForDeletion -> VortexError
        folder.storageLocation == StorageLocation.EXTERNAL_SD -> VortexWarning
        else -> NeonCyan
    }

    val cardBorderColor = when {
        folder.isWhitelisted -> VortexSuccess.copy(alpha = 0.55f)
        folder.isSelectedForDeletion -> VortexError.copy(alpha = 0.6f)
        folder.isCalculating -> ElectricViolet.copy(alpha = 0.4f)
        else -> VortexBorder
    }

    val cardBgColor = when {
        folder.isSelectedForDeletion && !folder.isWhitelisted -> VortexError.copy(alpha = 0.08f)
        folder.isWhitelisted -> VortexSuccess.copy(alpha = 0.06f)
        else -> VortexSurface
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(13.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(13.dp),
        color = cardBgColor,
        border = BorderStroke(1.dp, cardBorderColor)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Checkbox(
                    checked = folder.isSelectedForDeletion && !folder.isWhitelisted,
                    enabled = !folder.isWhitelisted,
                    onCheckedChange = onToggleSelect,
                    colors = CheckboxDefaults.colors(
                        checkedColor = VortexError,
                        uncheckedColor = TextMuted,
                        disabledUncheckedColor = VortexSuccess.copy(alpha = 0.4f)
                    )
                )

                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(folderTint.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Folder,
                        contentDescription = null,
                        tint = folderTint,
                        modifier = Modifier.size(21.dp)
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    // Nama folder lengkap detail multi-baris agar nama panjang terbaca utuh
                    Text(
                        text = folder.name,
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextPrimary,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )

                    // Tag lokasi + status kunci Whitelist + ukuran
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        StorageLocationBadge(location = folder.storageLocation)
                        if (folder.isCalculating) {
                            Text(
                                text = "Menghitung...",
                                style = MaterialTheme.typography.labelSmall,
                                color = ElectricViolet,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.alpha(pulseAlpha)
                            )
                        } else {
                            Text(
                                text = ByteFormatter.format(folder.sizeBytes.coerceAtLeast(0L)),
                                style = MaterialTheme.typography.labelMedium,
                                color = if (folder.sizeBytes >= 100L * 1024L * 1024L) VortexWarning else NeonCyan,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        when {
                            folder.isDirectlyWhitelisted -> {
                                SmallPillTag(text = "Dilindungi", color = VortexSuccess)
                            }
                            folder.isInheritedWhitelisted -> {
                                SmallPillTag(text = "Terkunci Induk", color = VortexSuccess)
                            }
                            folder.hasProtectedInside -> {
                                SmallPillTag(text = "Subfolder Terkunci", color = VortexSuccess)
                            }
                        }
                    }

                    // Detail jumlah isi, persentase & tanggal modifikasi
                    if (folder.isCalculating) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            modifier = Modifier.alpha(pulseAlpha)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(10.dp),
                                strokeWidth = 1.5.dp,
                                color = ElectricViolet
                            )
                            Text(
                                text = "Membaca detail isi folder...",
                                style = MaterialTheme.typography.labelSmall,
                                color = ElectricViolet,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    } else {
                        val metaLabel = buildString {
                            if (folder.fileCount >= 0) {
                                append("${folder.fileCount} file")
                                if (folder.subfolderCount > 0) {
                                    append(" • ${folder.subfolderCount} subfolder")
                                }
                            } else {
                                append("Terbaca via Shell")
                            }
                            if (sharePercent >= 0.1) {
                                append(String.format(Locale.US, " • %.1f%%", sharePercent))
                            }
                            if (folder.lastModified > 0L) {
                                append(" • ${DateFormatter.formatDateTime(folder.lastModified)}")
                            }
                        }
                        Text(
                            text = metaLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    IconButton(
                        onClick = onToggleWhitelist,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = if (folder.isWhitelisted) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                            contentDescription = if (folder.isWhitelisted) {
                                "Buka Kunci Folder dari Whitelist"
                            } else {
                                "Kunci (Whitelist) Folder & Semua Subfolder"
                            },
                            tint = if (folder.isWhitelisted) VortexSuccess else TextMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = "Buka Folder",
                        tint = TextMuted,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            // WizTree Proportional Disk Usage Bar / Loading Shimmer Bar
            if (folder.isCalculating) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp)
                        .height(3.5.dp)
                        .clip(RoundedCornerShape(999.dp)),
                    color = ElectricViolet,
                    trackColor = VortexSurfaceVariant
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp)
                        .height(4.5.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(VortexSurfaceVariant)
                ) {
                    if (animatedBarFraction > 0f) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(animatedBarFraction)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(999.dp))
                                .background(
                                    Brush.horizontalGradient(
                                        colors = when {
                                            folder.isWhitelisted -> listOf(VortexSuccess, NeonCyan)
                                            folder.isSelectedForDeletion -> listOf(VortexError, VortexWarning)
                                            folder.storageLocation == StorageLocation.EXTERNAL_SD -> listOf(VortexWarning, ElectricViolet)
                                            else -> listOf(NeonCyan, ElectricViolet)
                                        }
                                    )
                                )
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun IndexedTimelineExplorerContent(
    state: ExplorerUiState,
    isOptionsMinimized: Boolean,
    onSelectStorageScope: (StorageScopeFilter) -> Unit,
    onSelectMinSizeBytes: (Long) -> Unit,
    onSelectCategory: (FileCategory?) -> Unit,
    onSelectYearMonth: (Int?, Int?) -> Unit,
    onToggleSelectAllVisible: () -> Unit,
    onOpenFile: (String) -> Unit,
    onToggleFileSelect: (String, Boolean) -> Unit,
    onToggleFileWhitelist: (String, Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val totalShownBytes = remember(state.files) { state.files.sumOf { it.fileSize } }

    Column(modifier = modifier) {
        // Semua filter chip di atas bisa di-minimize sekaligus agar ruang daftar file maksimal
        AnimatedVisibility(
            visible = !isOptionsMinimized,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically()
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                // Filter Memori: Campuran | Internal | Eksternal (SD)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    StorageScopeFilter.entries.forEach { scopeOption ->
                        val selected = state.filter.storageScope == scopeOption
                        val accent = when (scopeOption) {
                            StorageScopeFilter.EXTERNAL_SD -> VortexWarning
                            StorageScopeFilter.INTERNAL -> NeonCyan
                            StorageScopeFilter.MIXED -> ElectricViolet
                        }
                        val icon = when (scopeOption) {
                            StorageScopeFilter.EXTERNAL_SD -> Icons.Rounded.SdStorage
                            StorageScopeFilter.INTERNAL -> Icons.Rounded.Smartphone
                            StorageScopeFilter.MIXED -> Icons.Rounded.Storage
                        }
                        FilterChip(
                            selected = selected,
                            onClick = { onSelectStorageScope(scopeOption) },
                            leadingIcon = {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = null,
                                    modifier = Modifier.size(14.dp)
                                )
                            },
                            label = {
                                Text(
                                    text = scopeOption.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = accent.copy(alpha = 0.2f),
                                selectedLabelColor = accent,
                                selectedLeadingIconColor = accent,
                                containerColor = VortexSurface,
                                labelColor = TextSecondary
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = selected,
                                borderColor = VortexBorder,
                                selectedBorderColor = accent
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(32.dp)
                        )
                    }
                }

                // Filter Ukuran Minimum (>10 MB, >50 MB, >100 MB, >1 GB)
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(ExplorerSizeThreshold.entries) { threshold ->
                        val selected = state.filter.minSizeBytes == threshold.minBytes
                        val chipAccent = when (threshold) {
                            ExplorerSizeThreshold.OVER_10_MB -> VortexWarning
                            ExplorerSizeThreshold.OVER_50_MB -> VortexWarning
                            ExplorerSizeThreshold.OVER_100_MB -> VortexError
                            ExplorerSizeThreshold.OVER_1_GB -> VortexError
                        }
                        FilterChip(
                            selected = selected,
                            onClick = { onSelectMinSizeBytes(threshold.minBytes) },
                            label = {
                                Text(
                                    text = threshold.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = chipAccent.copy(alpha = 0.22f),
                                selectedLabelColor = chipAccent,
                                containerColor = VortexSurface,
                                labelColor = TextSecondary
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = selected,
                                borderColor = VortexBorder,
                                selectedBorderColor = chipAccent
                            ),
                            modifier = Modifier.height(30.dp)
                        )
                    }
                }

                // Category Chips
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    item {
                        val allSelected = state.filter.category == null
                        FilterChip(
                            selected = allSelected,
                            onClick = { onSelectCategory(null) },
                            label = { Text("Semua", style = MaterialTheme.typography.labelSmall) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = NeonCyan.copy(alpha = 0.18f),
                                selectedLabelColor = NeonCyan,
                                containerColor = VortexSurface,
                                labelColor = TextSecondary
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = allSelected,
                                borderColor = VortexBorder,
                                selectedBorderColor = NeonCyan
                            ),
                            modifier = Modifier.height(30.dp)
                        )
                    }

                    items(FileCategory.entries) { category ->
                        val selected = state.filter.category == category
                        FilterChip(
                            selected = selected,
                            onClick = { onSelectCategory(category) },
                            label = { Text(category.displayName, style = MaterialTheme.typography.labelSmall) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = NeonCyan.copy(alpha = 0.18f),
                                selectedLabelColor = NeonCyan,
                                containerColor = VortexSurface,
                                labelColor = TextSecondary
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = selected,
                                borderColor = VortexBorder,
                                selectedBorderColor = NeonCyan
                            ),
                            modifier = Modifier.height(30.dp)
                        )
                    }
                }

                // Year / Month Hierarchical Chips
                if (state.yearMonthSummaries.isNotEmpty()) {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        item {
                            val allTime = state.filter.year == null && state.filter.month == null
                            FilterChip(
                                selected = allTime,
                                onClick = { onSelectYearMonth(null, null) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.CalendarMonth,
                                        contentDescription = null,
                                        modifier = Modifier.size(14.dp)
                                    )
                                },
                                label = { Text("Semua Waktu", style = MaterialTheme.typography.labelSmall) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = ElectricViolet.copy(alpha = 0.22f),
                                    selectedLabelColor = Color.White,
                                    selectedLeadingIconColor = ElectricViolet,
                                    containerColor = VortexSurface,
                                    labelColor = TextSecondary
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = allTime,
                                    borderColor = VortexBorder,
                                    selectedBorderColor = ElectricViolet
                                ),
                                modifier = Modifier.height(30.dp)
                            )
                        }

                        items(
                            items = state.yearMonthSummaries,
                            key = { it.yearMonth }
                        ) { ym ->
                            val isSelected = state.filter.year == ym.year && state.filter.month == ym.month
                            FilterChip(
                                selected = isSelected,
                                onClick = { onSelectYearMonth(ym.year, ym.month) },
                                label = {
                                    Text(
                                        "${DateFormatter.formatYearMonth(ym.year, ym.month)} (${ym.fileCount})",
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = ElectricViolet.copy(alpha = 0.22f),
                                    selectedLabelColor = Color.White,
                                    containerColor = VortexSurface,
                                    labelColor = TextSecondary
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = isSelected,
                                    borderColor = VortexBorder,
                                    selectedBorderColor = ElectricViolet
                                ),
                                modifier = Modifier.height(30.dp)
                            )
                        }
                    }
                }
            }
        }

        // Compact Result Summary + Tombol Pilih Semua
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = "${state.files.size} file • ${ByteFormatter.format(totalShownBytes)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = NeonCyan,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
                val activeTimeLabel = if (state.filter.year != null && state.filter.month != null) {
                    DateFormatter.formatYearMonth(state.filter.year, state.filter.month)
                } else {
                    state.filter.storageScope.label
                }
                Text(
                    text = "($activeTimeLabel)",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (state.selectableVisibleCount > 0) {
                Surface(
                    onClick = onToggleSelectAllVisible,
                    shape = RoundedCornerShape(8.dp),
                    color = if (state.allVisibleSelected) VortexError.copy(alpha = 0.16f) else NeonCyan.copy(alpha = 0.15f),
                    border = BorderStroke(
                        1.dp,
                        if (state.allVisibleSelected) VortexError.copy(alpha = 0.6f) else NeonCyan.copy(alpha = 0.6f)
                    )
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = if (state.allVisibleSelected) Icons.Rounded.Deselect else Icons.Rounded.SelectAll,
                            contentDescription = null,
                            tint = if (state.allVisibleSelected) VortexError else NeonCyan,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = if (state.allVisibleSelected) {
                                "Batal (${state.selectableVisibleCount})"
                            } else {
                                "Pilih Semua (${state.selectableVisibleCount})"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (state.allVisibleSelected) VortexError else NeonCyan,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        // File List
        if (state.files.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(24.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FolderOff,
                        contentDescription = null,
                        tint = TextMuted,
                        modifier = Modifier.size(44.dp)
                    )
                    Text(
                        text = "Tidak Ada File Ditemukan",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary
                    )
                    Text(
                        text = "Ubah filter penyimpanan/kategori atau jalankan Pindai Mendalam dari Beranda.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(
                    start = 12.dp,
                    end = 12.dp,
                    top = 2.dp,
                    bottom = if (state.selectedCount > 0) 96.dp else 14.dp
                ),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                items(
                    items = state.files,
                    key = { it.path }
                ) { file ->
                    FileListItem(
                        file = file,
                        onOpenFile = { onOpenFile(file.path) },
                        onToggleSelect = { checked -> onToggleFileSelect(file.path, checked) },
                        onToggleWhitelist = { whitelisted -> onToggleFileWhitelist(file.path, whitelisted) }
                    )
                }
            }
        }
    }
}
