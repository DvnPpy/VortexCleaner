package com.vortex.cleaner.presentation.duplicates

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.South
import androidx.compose.material.icons.rounded.North
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vortex.cleaner.core.selection.DuplicateSelectionStrategy
import com.vortex.cleaner.core.util.ByteFormatter
import com.vortex.cleaner.core.util.PathFormatter
import com.vortex.cleaner.data.local.entity.MediaMetadata
import com.vortex.cleaner.domain.model.DuplicateGroup
import com.vortex.cleaner.presentation.components.DeleteConfirmationDialog
import com.vortex.cleaner.presentation.components.FileListItem
import com.vortex.cleaner.presentation.components.MoveFilesDialog
import com.vortex.cleaner.presentation.components.StickyDeletionBar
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
import com.vortex.cleaner.ui.theme.VortexWarning

data class DuplicatesTabRequest(
    val token: Long,
    val tabIndex: Int
)

@Composable
fun DuplicatesScreen(
    tabRequest: DuplicatesTabRequest? = null,
    onShowMessage: (String) -> Unit,
    viewModel: DuplicatesViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var showMoveDialog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.refreshVolumes()
    }

    LaunchedEffect(tabRequest?.token) {
        if (tabRequest != null) {
            selectedTab = tabRequest.tabIndex.coerceIn(0, 2)
        }
    }

    LaunchedEffect(Unit) {
        viewModel.toastMessage.collect { msg ->
            onShowMessage(msg)
        }
    }

    fun openExternalPreview(filePath: String) {
        if (filePath.contains("/Android/data") || filePath.contains("/Android/obb")) {
            onShowMessage("Menyiapkan pratinjau file terproteksi via Shizuku/Root...")
        }
        viewModel.openFileExternal(context, filePath, onShowMessage)
    }

    if (showDeleteDialog) {
        DeleteConfirmationDialog(
            fileCount = state.selectedCount,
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
            fileCount = state.selectedCount,
            totalBytes = state.selectedBytes,
            mountedVolumes = state.mountedVolumes,
            onConfirmMove = { config ->
                showMoveDialog = false
                viewModel.executeMoveFiles(context, config)
            },
            onDismiss = { showMoveDialog = false }
        )
    }

    val tabTitles = listOf(
        "Duplikat Persis (${state.exactDuplicateGroups.size})",
        "Foto Serupa (${state.similarPhotoGroups.size})",
        "Auto-Download (${state.autoDownloadFiles.size})"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AmoledBlack)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top Title + Smart Auto-Select & Strategy Controls (Otomatis, Terlama, Terbaru, Terbesar, Terkecil)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Duplikat & Media Serupa",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold
                    )

                    OutlinedButton(
                        onClick = viewModel::clearAllSelections,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.height(34.dp),
                        shape = RoundedCornerShape(9.dp),
                        border = BorderStroke(1.dp, VortexBorder),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = TextSecondary)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.RestartAlt,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("Reset", style = MaterialTheme.typography.labelSmall, maxLines = 1)
                    }
                }

                // Pilihan cepat strategi seleksi: Otomatis Cerdas, Terlama, Terbaru, Terbesar, Terkecil
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(DuplicateSelectionStrategy.entries) { strategy ->
                        val isSelected = state.activeStrategy == strategy
                        val icon = when (strategy) {
                            DuplicateSelectionStrategy.SMART_AUTO -> Icons.Rounded.AutoFixHigh
                            DuplicateSelectionStrategy.OLDEST -> Icons.Rounded.History
                            DuplicateSelectionStrategy.NEWEST -> Icons.Rounded.Schedule
                            DuplicateSelectionStrategy.LARGEST -> Icons.Rounded.North
                            DuplicateSelectionStrategy.SMALLEST -> Icons.Rounded.South
                        }
                        val accent = if (strategy == DuplicateSelectionStrategy.SMART_AUTO) ElectricViolet else NeonCyan
                        FilterChip(
                            selected = isSelected,
                            onClick = { viewModel.runSmartAutoSelect(selectedTab, strategy) },
                            leadingIcon = {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp)
                                )
                            },
                            label = {
                                Text(
                                    text = "Pilih ${strategy.shortLabel}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = accent.copy(alpha = 0.22f),
                                selectedLabelColor = if (accent == ElectricViolet) Color.White else NeonCyan,
                                selectedLeadingIconColor = accent,
                                containerColor = VortexSurface,
                                labelColor = TextSecondary,
                                iconColor = TextMuted
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = isSelected,
                                borderColor = VortexBorder,
                                selectedBorderColor = accent
                            ),
                            modifier = Modifier.height(34.dp)
                        )
                    }
                }

                Text(
                    text = "Mode aktif: Pilih ${state.activeStrategy.shortLabel} (${state.activeStrategy.keepDescription})",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // 3 Tabs
            TabRow(
                selectedTabIndex = selectedTab,
                containerColor = VortexSurface,
                contentColor = NeonCyan,
                indicator = { tabPositions ->
                    if (selectedTab < tabPositions.size) {
                        TabRowDefaults.SecondaryIndicator(
                            modifier = Modifier.tabIndicatorOffset(tabPositions[selectedTab]),
                            color = NeonCyan
                        )
                    }
                }
            ) {
                tabTitles.forEachIndexed { index, title ->
                    Tab(
                        selected = selectedTab == index,
                        onClick = { selectedTab = index },
                        selectedContentColor = NeonCyan,
                        unselectedContentColor = TextMuted,
                        text = {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    )
                }
            }

            val bottomPadding = if (state.selectedCount > 0) 96.dp else 16.dp

            when (selectedTab) {
                0 -> {
                    if (state.exactDuplicateGroups.isEmpty()) {
                        EmptyDuplicatesState(
                            title = "Tidak Ada Duplikat Persis",
                            description = "Penyimpanan Anda bersih dari file identik, atau jalankan Pindai Mendalam terlebih dahulu."
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            contentPadding = PaddingValues(
                                start = 16.dp,
                                end = 16.dp,
                                top = 12.dp,
                                bottom = bottomPadding
                            ),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            items(
                                items = state.exactDuplicateGroups,
                                key = { it.groupId }
                            ) { group ->
                                DuplicateGroupCard(
                                    group = group,
                                    isSimilarMode = false,
                                    metadataMap = state.mediaMetadataMap,
                                    onOpenFile = ::openExternalPreview,
                                    onToggleSelect = viewModel::toggleFileSelection,
                                    onToggleWhitelist = viewModel::toggleWhitelist
                                )
                            }
                        }
                    }
                }

                1 -> {
                    if (state.similarPhotoGroups.isEmpty()) {
                        EmptyDuplicatesState(
                            title = "Tidak Ada Foto Serupa (pHash)",
                            description = "Belum ditemukan klaster foto hampir identik dengan Hamming Distance ≤ 5."
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            contentPadding = PaddingValues(
                                start = 16.dp,
                                end = 16.dp,
                                top = 12.dp,
                                bottom = bottomPadding
                            ),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            items(
                                items = state.similarPhotoGroups,
                                key = { it.groupId }
                            ) { group ->
                                DuplicateGroupCard(
                                    group = group,
                                    isSimilarMode = true,
                                    metadataMap = state.mediaMetadataMap,
                                    onOpenFile = ::openExternalPreview,
                                    onToggleSelect = viewModel::toggleFileSelection,
                                    onToggleWhitelist = viewModel::toggleWhitelist
                                )
                            }
                        }
                    }
                }

                else -> {
                    if (state.autoDownloadFiles.isEmpty()) {
                        EmptyDuplicatesState(
                            title = "Tidak Ada File Pola Auto-Download",
                            description = "Tidak ditemukan file dengan pola (1), _copy, WhatsApp Sent, atau salinan Telegram."
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            contentPadding = PaddingValues(
                                start = 16.dp,
                                end = 16.dp,
                                top = 12.dp,
                                bottom = bottomPadding
                            ),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(
                                items = state.autoDownloadFiles,
                                key = { it.path }
                            ) { file ->
                                val badge = when {
                                    file.isWhitelisted -> "Dilindungi" to VortexSuccess
                                    file.isMarkedForDeletion -> "Akan Dihapus" to VortexError
                                    else -> "Pola Auto-DL" to VortexWarning
                                }
                                FileListItem(
                                    file = file,
                                    badgeText = badge.first,
                                    badgeColor = badge.second,
                                    onOpenFile = { openExternalPreview(file.path) },
                                    onToggleSelect = { checked ->
                                        viewModel.toggleFileSelection(file.path, checked)
                                    },
                                    onToggleWhitelist = { whitelisted ->
                                        viewModel.toggleWhitelist(file.path, whitelisted)
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }

        StickyDeletionBar(
            selectedCount = state.selectedCount,
            selectedBytes = state.selectedBytes,
            onClearSelection = viewModel::clearAllSelections,
            onMoveClick = { showMoveDialog = true },
            onDeleteClick = { showDeleteDialog = true },
            modifier = Modifier.align(Alignment.BottomCenter)
        )
    }
}

@Composable
private fun DuplicateGroupCard(
    group: DuplicateGroup,
    isSimilarMode: Boolean,
    metadataMap: Map<String, MediaMetadata>,
    onOpenFile: (String) -> Unit,
    onToggleSelect: (String, Boolean) -> Unit,
    onToggleWhitelist: (String, Boolean) -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = VortexSurface),
        border = BorderStroke(1.dp, VortexBorder)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isSimilarMode) {
                        "Klaster ${group.groupId} • ${group.files.size} foto"
                    } else {
                        "${group.files.size} salinan identik"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary
                )
                Text(
                    text = "Hemat ${ByteFormatter.format(group.reclaimableBytes)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = NeonCyan,
                    fontWeight = FontWeight.Bold
                )
            }

            group.files.forEach { file ->
                val isRecommendedKeep = file.path == group.recommendedKeepPath
                val meta = metadataMap[file.path]
                val subtitle = buildString {
                    if (isSimilarMode && meta != null && meta.width > 0 && meta.height > 0) {
                        append("${meta.resolutionLabel} • ")
                    }
                    append(PathFormatter.compactPath(file.parentPath))
                }

                val (badgeText, badgeColor) = when {
                    file.isWhitelisted -> "Dilindungi" to VortexSuccess
                    file.isMarkedForDeletion -> "Akan Dihapus" to VortexError
                    isRecommendedKeep -> "Asli / Disimpan" to VortexSuccess
                    else -> "Salinan" to ElectricViolet
                }

                FileListItem(
                    file = file,
                    subtitleOverride = subtitle,
                    badgeText = badgeText,
                    badgeColor = badgeColor,
                    onOpenFile = { onOpenFile(file.path) },
                    onToggleSelect = { checked -> onToggleSelect(file.path, checked) },
                    onToggleWhitelist = { whitelisted -> onToggleWhitelist(file.path, whitelisted) }
                )
            }
        }
    }
}

@Composable
private fun EmptyDuplicatesState(
    title: String,
    description: String
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.CheckCircleOutline,
                contentDescription = null,
                tint = VortexSuccess,
                modifier = Modifier.size(46.dp)
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
        }
    }
}
