package com.vortex.cleaner.presentation.apps

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SettingsApplications
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vortex.cleaner.core.util.ByteFormatter
import com.vortex.cleaner.data.local.entity.AppStorageEntity
import com.vortex.cleaner.domain.model.AppSortOption
import com.vortex.cleaner.presentation.components.LiveScanProgressCard
import com.vortex.cleaner.presentation.components.SmallPillTag
import com.vortex.cleaner.presentation.components.UsageAccessRestrictedGuideDialog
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun AppsScreen(
    onOpenUsageAccessSettings: () -> Unit,
    onOpenAppInfoSettings: () -> Unit,
    onShowMessage: (String) -> Unit = {},
    viewModel: AppsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var sortExpanded by remember { mutableStateOf(false) }
    var showRestrictedGuide by remember { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshUsagePermission()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    if (showRestrictedGuide) {
        UsageAccessRestrictedGuideDialog(
            privilegeMode = state.privilegeMode,
            onUnlockViaShell = {
                viewModel.tryGrantUsageAccessViaShell(context) { granted ->
                    if (granted) {
                        showRestrictedGuide = false
                        onShowMessage("Izin Akses Penggunaan berhasil dibuka otomatis! Memindai ulang aplikasi...")
                    } else {
                        onShowMessage("Gagal membuka otomatis. Ikuti Langkah 1 & 2 di panduan.")
                    }
                }
            },
            onOpenUsageAccessSettings = onOpenUsageAccessSettings,
            onOpenAppInfoSettings = onOpenAppInfoSettings,
            onDismiss = { showRestrictedGuide = false }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AmoledBlack)
    ) {
        // Header + Scan Button + Sort
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Pindai Aplikasi & Data",
                        style = MaterialTheme.typography.titleLarge,
                        color = TextPrimary
                    )
                    Text(
                        text = "${state.totalAppsCount} aplikasi • ${ByteFormatter.format(state.totalAllBytes)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = NeonCyan
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box {
                        Surface(
                            onClick = { sortExpanded = true },
                            shape = RoundedCornerShape(10.dp),
                            color = VortexSurfaceVariant,
                            border = BorderStroke(1.dp, VortexBorder)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.Sort,
                                    contentDescription = "Urutkan",
                                    tint = NeonCyan,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = state.sortOption.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextPrimary
                                )
                            }
                        }
                        DropdownMenu(
                            expanded = sortExpanded,
                            onDismissRequest = { sortExpanded = false },
                            containerColor = VortexSurfaceVariant
                        ) {
                            AppSortOption.entries.forEach { option ->
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = option.label,
                                            color = if (state.sortOption == option) NeonCyan else TextPrimary
                                        )
                                    },
                                    onClick = {
                                        viewModel.selectSortOption(option)
                                        sortExpanded = false
                                    }
                                )
                            }
                        }
                    }

                    Button(
                        onClick = { viewModel.startAppScan(context) },
                        enabled = !state.scanProgress.isRunning,
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = NeonCyan, contentColor = Color.Black)
                    ) {
                        Icon(Icons.Rounded.Radar, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Pindai", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    }
                }
            }

            // Usage Access Warning Banner (termasuk panduan Samsung Setelan Terbatas)
            if (!state.hasUsageStatsPermission) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { showRestrictedGuide = true },
                    shape = RoundedCornerShape(12.dp),
                    color = VortexWarning.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, VortexWarning.copy(alpha = 0.45f))
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Aktifkan Akses Penggunaan (Samsung / Android 13+)",
                                style = MaterialTheme.typography.labelLarge,
                                color = VortexWarning
                            )
                            Text(
                                text = "Diblokir \"Setelan terbatas\"? Ketuk di sini untuk panduan buka kunci 3 langkah atau unlock otomatis via Shizuku/Root.",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Buka",
                            style = MaterialTheme.typography.labelMedium,
                            color = VortexWarning,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // Summary Breakdown Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AppSummaryMiniCard("Aplikasi", ByteFormatter.format(state.totalApkBytes), NeonCyan, Modifier.weight(1f))
                AppSummaryMiniCard("Data", ByteFormatter.format(state.totalDataBytes), ElectricViolet, Modifier.weight(1f))
                AppSummaryMiniCard("Cache", ByteFormatter.format(state.totalCacheBytes), VortexError, Modifier.weight(1f))
            }

            // Live Scan Progress if scanning apps
            LiveScanProgressCard(
                progress = state.scanProgress,
                onCancel = { viewModel.cancelScan(context) }
            )

            // Search Bar
            OutlinedTextField(
                value = state.searchQuery,
                onValueChange = viewModel::updateSearchQuery,
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("Cari nama aplikasi atau package...", color = TextMuted) },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = NeonCyan) },
                trailingIcon = {
                    if (state.searchQuery.isNotEmpty()) {
                        IconButton(onClick = { viewModel.updateSearchQuery("") }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Hapus", tint = TextSecondary)
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = NeonCyan,
                    unfocusedBorderColor = VortexBorder,
                    focusedContainerColor = VortexSurface,
                    unfocusedContainerColor = VortexSurface,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary
                )
            )
        }

        // Filter Chips (User / All / System)
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(AppFilterType.entries) { filter ->
                val selected = state.filterType == filter
                FilterChip(
                    selected = selected,
                    onClick = { viewModel.selectFilterType(filter) },
                    label = { Text(filter.label) },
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
                    )
                )
            }
        }

        Spacer(Modifier.height(8.dp))

        if (state.apps.isEmpty()) {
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
                    Icon(Icons.Rounded.Apps, contentDescription = null, tint = TextMuted, modifier = Modifier.size(46.dp))
                    Text("Belum Ada Data Aplikasi", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                    Text(
                        text = "Tekan tombol \"Pindai\" di kanan atas untuk membaca penggunaan ruang & data seluruh aplikasi.",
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
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(
                    items = state.apps,
                    key = { it.packageName }
                ) { app ->
                    AppStorageRow(
                        app = app,
                        onOpenAppSettings = {
                            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                data = Uri.parse("package:${app.packageName}")
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            runCatching { context.startActivity(intent) }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun AppSummaryMiniCard(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = VortexSurface,
        border = BorderStroke(1.dp, VortexBorder)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(text = label, style = MaterialTheme.typography.labelSmall, color = TextMuted)
            Text(
                text = value,
                style = MaterialTheme.typography.labelLarge,
                color = accent,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun AppStorageRow(
    app: AppStorageEntity,
    onOpenAppSettings: () -> Unit
) {
    val context = LocalContext.current
    val appIconBitmap by produceState<ImageBitmap?>(initialValue = null, key1 = app.packageName) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val drawable = context.packageManager.getApplicationIcon(app.packageName)
                drawableToBitmap(drawable).asImageBitmap()
            }.getOrNull()
        }
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpenAppSettings),
        shape = RoundedCornerShape(14.dp),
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
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(VortexSurfaceVariant),
                    contentAlignment = Alignment.Center
                ) {
                    if (appIconBitmap != null) {
                        Image(
                            bitmap = appIconBitmap!!,
                            contentDescription = app.appName,
                            modifier = Modifier.size(38.dp)
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Android,
                            contentDescription = null,
                            tint = VortexSuccess,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = app.appName,
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (app.isSystemApp) {
                            SmallPillTag(text = "Sistem", color = TextMuted)
                        }
                    }
                    Text(
                        text = app.packageName,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = ByteFormatter.format(app.totalBytes),
                        style = MaterialTheme.typography.titleMedium,
                        color = NeonCyan,
                        fontWeight = FontWeight.Bold
                    )
                    Icon(
                        imageVector = Icons.Rounded.SettingsApplications,
                        contentDescription = "Info Aplikasi",
                        tint = TextMuted,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            // Breakdown Pills: APK, Data, Cache
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                SmallPillTag(
                    text = "App: ${ByteFormatter.format(app.appBytes)}",
                    color = NeonCyan
                )
                SmallPillTag(
                    text = "Data: ${ByteFormatter.format(app.dataBytes)}",
                    color = ElectricViolet
                )
                SmallPillTag(
                    text = "Cache: ${ByteFormatter.format(app.cacheBytes)}",
                    color = VortexError
                )
            }
        }
    }
}

private fun drawableToBitmap(drawable: Drawable): Bitmap {
    if (drawable is BitmapDrawable && drawable.bitmap != null) {
        return drawable.bitmap
    }
    val width = drawable.intrinsicWidth.takeIf { it > 0 } ?: 96
    val height = drawable.intrinsicHeight.takeIf { it > 0 } ?: 96
    val bitmap = Bitmap.createBitmap(width.coerceAtMost(128), height.coerceAtMost(128), Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    drawable.setBounds(0, 0, canvas.width, canvas.height)
    drawable.draw(canvas)
    return bitmap
}
