package com.vortex.cleaner.presentation.dashboard

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Collections
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DownloadForOffline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.SdStorage
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vortex.cleaner.core.scanner.StorageScanScope
import com.vortex.cleaner.core.storage.StorageVolumeInfo
import com.vortex.cleaner.core.util.ByteFormatter
import com.vortex.cleaner.core.util.DateFormatter
import com.vortex.cleaner.data.local.entity.CategorySummaryProjection
import com.vortex.cleaner.data.local.entity.FileCategory
import com.vortex.cleaner.data.local.entity.StorageLocation
import com.vortex.cleaner.domain.model.DeviceStorageInfo
import com.vortex.cleaner.presentation.components.DeepScanChecklistDialog
import com.vortex.cleaner.presentation.components.LiveScanProgressCard
import com.vortex.cleaner.presentation.components.PrivilegeGuideDialog
import com.vortex.cleaner.presentation.components.PrivilegeModePillBadge
import com.vortex.cleaner.presentation.components.icon
import com.vortex.cleaner.ui.theme.AmoledBlack
import com.vortex.cleaner.ui.theme.ElectricViolet
import com.vortex.cleaner.ui.theme.NeonCyan
import com.vortex.cleaner.ui.theme.TextMuted
import com.vortex.cleaner.ui.theme.TextPrimary
import com.vortex.cleaner.ui.theme.TextSecondary
import com.vortex.cleaner.ui.theme.VortexBorder
import com.vortex.cleaner.ui.theme.VortexError
import com.vortex.cleaner.ui.theme.VortexSurface
import com.vortex.cleaner.ui.theme.VortexSurfaceVariant
import com.vortex.cleaner.ui.theme.VortexWarning
import com.vortex.cleaner.ui.theme.accentColor

@Composable
fun DashboardScreen(
    onOpenAllFilesPermission: () -> Unit,
    onNavigateToExplorerCategory: (FileCategory, StorageScanScope) -> Unit,
    onNavigateToLargeFiles: () -> Unit,
    onNavigateToDuplicatesTab: (Int) -> Unit,
    onShowMessage: (String) -> Unit,
    viewModel: DashboardViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var showPrivilegeDialog by remember { mutableStateOf(false) }
    var showScanChecklistDialog by remember { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshSystemState()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    if (showPrivilegeDialog) {
        PrivilegeGuideDialog(
            mode = state.privilegeMode,
            allFilesGranted = state.allFilesGranted,
            shizukuBinderReady = state.shizukuBinderReady,
            shizukuGranted = state.shizukuPermissionGranted,
            onRequestShizuku = {
                val requested = viewModel.requestShizukuPermission()
                if (!requested) {
                    onShowMessage("Layanan Shizuku belum aktif. Buka aplikasi Shizuku terlebih dahulu.")
                }
            },
            onOpenAllFilesSettings = {
                showPrivilegeDialog = false
                onOpenAllFilesPermission()
            },
            onRefreshMode = {
                viewModel.refreshSystemState()
                onShowMessage("Status hak akses diperbarui")
            },
            onDismiss = { showPrivilegeDialog = false }
        )
    }

    if (showScanChecklistDialog) {
        DeepScanChecklistDialog(
            hasExternalSd = state.hasExternalSd,
            onStartScan = { config ->
                showScanChecklistDialog = false
                viewModel.startDeepScanWithConfig(context, config)
            },
            onDismiss = { showScanChecklistDialog = false }
        )
    }

    val maxCategoryBytes = remember(state.categorySummaries) {
        state.categorySummaries.maxOfOrNull { it.totalBytes }?.coerceAtLeast(1L) ?: 1L
    }
    val sdVolumes = remember(state.mountedVolumes) {
        state.mountedVolumes.filter { it.location == StorageLocation.EXTERNAL_SD }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(AmoledBlack),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Header + Privilege Mode Pill Badge
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "VortexCleaner",
                        style = MaterialTheme.typography.headlineMedium,
                        color = TextPrimary
                    )
                    Text(
                        text = state.latestScanSummary?.let {
                            "Scan terakhir: ${DateFormatter.formatDateTime(it.scanTimestamp)}"
                        } ?: "Analisis & pembersihan penyimpanan pro",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted
                    )
                }

                PrivilegeModePillBadge(
                    mode = state.privilegeMode,
                    onClick = { showPrivilegeDialog = true }
                )
            }
        }

        // Permission warning banner if All Files Access not granted
        if (!state.allFilesGranted) {
            item {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onOpenAllFilesPermission() },
                    shape = RoundedCornerShape(14.dp),
                    color = VortexWarning.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, VortexWarning.copy(alpha = 0.45f))
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Izin Akses Semua File Diperlukan",
                                style = MaterialTheme.typography.titleMedium,
                                color = VortexWarning
                            )
                            Text(
                                text = "Ketuk untuk mengaktifkan akses penyimpanan penuh agar pemindaian menyeluruh.",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Izinkan",
                            style = MaterialTheme.typography.labelLarge,
                            color = VortexWarning,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        // Storage Hero Card with Donut/Arc Gauge + Main CTA Buttons
        item {
            StorageHeroCard(
                storageInfo = state.storageInfo,
                totalIndexedFiles = state.totalIndexedFiles,
                isBusy = state.scanProgress.isRunning,
                onStartDeepScan = {
                    if (!state.allFilesGranted) {
                        onOpenAllFilesPermission()
                    } else {
                        showScanChecklistDialog = true
                    }
                },
                onStartQuickCacheTrim = {
                    viewModel.startQuickCacheTrim(context)
                }
            )
        }

        // Kartu Info Kartu SD Eksternal (jika terpasang)
        if (sdVolumes.isNotEmpty()) {
            items(sdVolumes, key = { it.rootPath }) { sd ->
                ExternalSdCardInfoBanner(volume = sd)
            }
        }

        // Live Scan Progress Card
        item {
            LiveScanProgressCard(
                progress = state.scanProgress,
                onCancel = { viewModel.cancelScanTask(context) }
            )
        }

        // Quick Insights Grid (2x2)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Wawasan Cepat",
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    QuickInsightCard(
                        title = "Duplikat Persis",
                        value = ByteFormatter.format(state.insights.exactDuplicateReclaimableBytes),
                        subtitle = "${state.insights.exactDuplicateCount} file identik",
                        icon = Icons.Rounded.ContentCopy,
                        accent = NeonCyan,
                        onClick = { onNavigateToDuplicatesTab(0) },
                        modifier = Modifier.weight(1f)
                    )
                    QuickInsightCard(
                        title = "Foto Serupa (pHash)",
                        value = ByteFormatter.format(state.insights.similarPhotoReclaimableBytes),
                        subtitle = "${state.insights.similarPhotoCount} foto mirip",
                        icon = Icons.Rounded.Collections,
                        accent = ElectricViolet,
                        onClick = { onNavigateToDuplicatesTab(1) },
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    QuickInsightCard(
                        title = "File Besar (>10MB)",
                        value = ByteFormatter.format(state.insights.largeFilesBytes),
                        subtitle = "${state.insights.largeFilesCount} file besar",
                        icon = Icons.Rounded.Storage,
                        accent = VortexError,
                        onClick = onNavigateToLargeFiles,
                        modifier = Modifier.weight(1f)
                    )
                    QuickInsightCard(
                        title = "Auto-Download",
                        value = ByteFormatter.format(state.insights.autoDownloadBytes),
                        subtitle = "${state.insights.autoDownloadCount} pola sampah",
                        icon = Icons.Rounded.DownloadForOffline,
                        accent = VortexWarning,
                        onClick = { onNavigateToDuplicatesTab(2) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // WizTree-style Category Breakdown (default mengikuti pindai terakhir + opsional Campuran/Internal/SD)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Distribusi Kategori (WizTree)",
                            style = MaterialTheme.typography.titleLarge,
                            color = TextPrimary
                        )
                        val scopeSubtitle = if (state.categoryScopeMode == DashboardCategoryScopeMode.FOLLOW_LAST_SCAN) {
                            "Mengikuti pindai terakhir • ${state.lastScanScope.label}"
                        } else {
                            "Tampilan manual • ${state.effectiveCategoryScope.label}"
                        }
                        Text(
                            text = scopeSubtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = ByteFormatter.format(state.categorySectionTotalBytes),
                        style = MaterialTheme.typography.labelLarge,
                        color = NeonCyan,
                        fontWeight = FontWeight.Bold
                    )
                }

                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(DashboardCategoryScopeMode.entries) { mode ->
                        val selected = state.categoryScopeMode == mode
                        val accent = when (mode) {
                            DashboardCategoryScopeMode.FOLLOW_LAST_SCAN -> NeonCyan
                            DashboardCategoryScopeMode.MIXED -> ElectricViolet
                            DashboardCategoryScopeMode.INTERNAL -> NeonCyan
                            DashboardCategoryScopeMode.EXTERNAL_SD -> VortexWarning
                        }
                        val icon = when (mode) {
                            DashboardCategoryScopeMode.FOLLOW_LAST_SCAN -> Icons.Rounded.History
                            DashboardCategoryScopeMode.MIXED -> Icons.Rounded.Storage
                            DashboardCategoryScopeMode.INTERNAL -> Icons.Rounded.Smartphone
                            DashboardCategoryScopeMode.EXTERNAL_SD -> Icons.Rounded.SdStorage
                        }
                        val chipLabel = if (mode == DashboardCategoryScopeMode.FOLLOW_LAST_SCAN) {
                            val lastShort = when (state.lastScanScope) {
                                StorageScanScope.MIXED -> "Campuran"
                                StorageScanScope.INTERNAL -> "Internal"
                                StorageScanScope.EXTERNAL_SD -> "SD"
                            }
                            "Pindai Terakhir ($lastShort)"
                        } else {
                            mode.shortLabel
                        }
                        FilterChip(
                            selected = selected,
                            onClick = { viewModel.selectCategoryScopeMode(mode) },
                            leadingIcon = {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = null,
                                    modifier = Modifier.size(14.dp)
                                )
                            },
                            label = {
                                Text(
                                    text = chipLabel,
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
                            modifier = Modifier.height(30.dp)
                        )
                    }
                }
            }
        }

        if (state.categorySummaries.isEmpty()) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = VortexSurface),
                    border = BorderStroke(1.dp, VortexBorder)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = NeonCyan,
                            modifier = Modifier.size(34.dp)
                        )
                        Text(
                            text = if (state.totalIndexedFiles > 0) {
                                "Belum Ada Data di ${state.effectiveCategoryScope.label}"
                            } else {
                                "Belum Ada Indeks Penyimpanan"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary
                        )
                        Text(
                            text = if (state.totalIndexedFiles > 0) {
                                "Pilih opsi tampilan lain di atas atau jalankan Pindai Mendalam pada target memori ini."
                            } else {
                                "Tekan \"Pindai Mendalam\" untuk memilih target memori & checklist langkah pemindaian."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                }
            }
        } else {
            items(
                items = state.categorySummaries,
                key = { it.category.name }
            ) { summary ->
                CategoryProportionalRow(
                    summary = summary,
                    totalIndexedBytes = state.categorySectionTotalBytes,
                    maxCategoryBytes = maxCategoryBytes,
                    onClick = { onNavigateToExplorerCategory(summary.category, state.effectiveCategoryScope) }
                )
            }
        }

        item { Spacer(Modifier.height(12.dp)) }
    }
}

@Composable
private fun ExternalSdCardInfoBanner(volume: StorageVolumeInfo) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = VortexSurface,
        border = BorderStroke(1.dp, VortexWarning.copy(alpha = 0.45f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Rounded.SdStorage, contentDescription = null, tint = VortexWarning)
                    Column {
                        Text(
                            text = volume.label,
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary
                        )
                        Text(
                            text = "Terpakai ${ByteFormatter.format(volume.usedBytes)} / ${ByteFormatter.format(volume.totalBytes)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted
                        )
                    }
                }
                Text(
                    text = "${volume.usedPercent}%",
                    style = MaterialTheme.typography.titleMedium,
                    color = VortexWarning,
                    fontWeight = FontWeight.Bold
                )
            }
            LinearProgressIndicator(
                progress = { volume.usedFraction },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(4.dp)),
                color = VortexWarning,
                trackColor = VortexSurfaceVariant
            )
        }
    }
}

@Composable
private fun StorageHeroCard(
    storageInfo: DeviceStorageInfo,
    totalIndexedFiles: Int,
    isBusy: Boolean,
    onStartDeepScan: () -> Unit,
    onStartQuickCacheTrim: () -> Unit
) {
    val animatedFraction by animateFloatAsState(
        targetValue = storageInfo.usedFraction,
        animationSpec = tween(durationMillis = 800),
        label = "storage_arc"
    )

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = VortexSurface),
        border = BorderStroke(1.dp, VortexBorder)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                Box(
                    modifier = Modifier.size(124.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val strokeWidth = 13.dp.toPx()
                        val inset = strokeWidth / 2f
                        val arcSize = Size(size.width - strokeWidth, size.height - strokeWidth)
                        val topLeft = Offset(inset, inset)

                        drawArc(
                            color = VortexSurfaceVariant,
                            startAngle = 135f,
                            sweepAngle = 270f,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                        )

                        drawArc(
                            brush = Brush.sweepGradient(
                                colors = listOf(NeonCyan, ElectricViolet, NeonCyan)
                            ),
                            startAngle = 135f,
                            sweepAngle = 270f * animatedFraction,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                        )
                    }

                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "${storageInfo.usedPercent}%",
                            style = MaterialTheme.typography.headlineMedium,
                            color = TextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Internal",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StorageMetricRow("Terpakai", ByteFormatter.format(storageInfo.usedBytes), NeonCyan)
                    StorageMetricRow("Tersedia", ByteFormatter.format(storageInfo.availableBytes), TextPrimary)
                    StorageMetricRow("Total Ruang", ByteFormatter.format(storageInfo.totalBytes), TextSecondary)
                    StorageMetricRow("Terindeks", "$totalIndexedFiles file", ElectricViolet)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onStartDeepScan,
                    enabled = !isBusy,
                    modifier = Modifier
                        .weight(1.15f)
                        .height(48.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = NeonCyan,
                        contentColor = Color.Black,
                        disabledContainerColor = NeonCyan.copy(alpha = 0.35f)
                    )
                ) {
                    Icon(Icons.Rounded.Radar, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "Pindai Mendalam",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                OutlinedButton(
                    onClick = onStartQuickCacheTrim,
                    enabled = !isBusy,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, ElectricViolet.copy(alpha = 0.7f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = TextPrimary)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CleaningServices,
                        contentDescription = null,
                        tint = ElectricViolet,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "Bersihkan Cache",
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun StorageMetricRow(label: String, value: String, valueColor: Color) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = label, style = MaterialTheme.typography.bodySmall, color = TextMuted)
        Text(
            text = value,
            style = MaterialTheme.typography.labelLarge,
            color = valueColor,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun QuickInsightCard(
    title: String,
    value: String,
    subtitle: String,
    icon: ImageVector,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = VortexSurface,
        border = BorderStroke(1.dp, VortexBorder)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(accent.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
                }
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(accent.copy(alpha = 0.8f))
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelMedium,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = value,
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun CategoryProportionalRow(
    summary: CategorySummaryProjection,
    totalIndexedBytes: Long,
    maxCategoryBytes: Long,
    onClick: () -> Unit
) {
    val accent = summary.category.accentColor()
    val relativeBarFraction = (summary.totalBytes.toFloat() / maxCategoryBytes.toFloat())
        .coerceIn(0.03f, 1f)
    val percentOfTotal = if (totalIndexedBytes > 0L) {
        ((summary.totalBytes * 100.0) / totalIndexedBytes).toInt()
    } else 0

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = VortexSurface,
        border = BorderStroke(1.dp, VortexBorder)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(accent.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = summary.category.icon(),
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Column {
                        Text(
                            text = summary.category.displayName,
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary
                        )
                        Text(
                            text = "${summary.fileCount} file • $percentOfTotal%",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted
                        )
                    }
                }

                Text(
                    text = ByteFormatter.format(summary.totalBytes),
                    style = MaterialTheme.typography.titleMedium,
                    color = accent,
                    fontWeight = FontWeight.Bold
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(VortexSurfaceVariant)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(relativeBarFraction)
                        .height(6.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(accent)
                )
            }
        }
    }
}
