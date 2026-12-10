package com.vortex.cleaner.presentation.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderSpecial
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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
import com.vortex.cleaner.BuildConfig
import com.vortex.cleaner.core.util.ByteFormatter
import com.vortex.cleaner.core.util.DateFormatter
import com.vortex.cleaner.core.util.PathFormatter
import com.vortex.cleaner.data.local.entity.FileEntity
import com.vortex.cleaner.data.local.entity.ScanSummary
import com.vortex.cleaner.data.local.entity.WhitelistedFolderEntity
import com.vortex.cleaner.presentation.components.SmallPillTag
import com.vortex.cleaner.presentation.components.StorageLocationBadge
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

@Composable
fun SettingsScreen(
    onOpenAllFilesPermission: () -> Unit,
    onOpenUsageAccessSettings: () -> Unit,
    onOpenAppInfoSettings: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onShowMessage: (String) -> Unit,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
    val context = LocalContext.current
    var showRestrictedGuide by remember { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshPermissionsAndPrivileges()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    if (showRestrictedGuide) {
        UsageAccessRestrictedGuideDialog(
            privilegeMode = state.privilegeMode,
            onUnlockViaShell = {
                viewModel.tryGrantUsageAccessViaShell { granted ->
                    if (granted) {
                        showRestrictedGuide = false
                        onShowMessage("Izin Akses Penggunaan berhasil dibuka otomatis!")
                    } else {
                        onShowMessage("Gagal membuka otomatis. Ikuti Langkah 1 & 2 pada panduan.")
                    }
                }
            },
            onOpenUsageAccessSettings = onOpenUsageAccessSettings,
            onOpenAppInfoSettings = onOpenAppInfoSettings,
            onDismiss = { showRestrictedGuide = false }
        )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(AmoledBlack),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Pengaturan & Riwayat",
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary
                )
                OutlinedButton(
                    onClick = {
                        viewModel.refreshPermissionsAndPrivileges()
                        onShowMessage("Hak akses diperiksa ulang")
                    },
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, VortexBorder)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = null,
                        tint = NeonCyan,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("Uji Ulang", style = MaterialTheme.typography.labelMedium, color = TextPrimary)
                }
            }
        }

        // Privilege & Permissions Card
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
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Status Hak Akses & Izin",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary
                        )
                        SmallPillTag(text = state.privilegeMode.name, color = NeonCyan)
                    }

                    PermissionStatusRow(
                        icon = Icons.Rounded.Security,
                        title = "Akses Root (libsu UID 0)",
                        statusText = if (state.isRootGranted) "Tersedia" else "Tidak Terdeteksi",
                        isPositive = state.isRootGranted,
                        actionLabel = "Uji Root",
                        onAction = {
                            viewModel.refreshPermissionsAndPrivileges()
                            onShowMessage("Menguji akses Root melalui libsu...")
                        }
                    )

                    PermissionStatusRow(
                        icon = Icons.Rounded.Terminal,
                        title = "Shizuku IPC (ADB UID 2000)",
                        statusText = when {
                            state.shizukuPermissionGranted -> "Diizinkan & Aktif"
                            state.shizukuBinderReady -> "Binder Aktif (Perlu Izin)"
                            else -> "Tidak Berjalan"
                        },
                        isPositive = state.shizukuPermissionGranted,
                        actionLabel = "Minta Izin",
                        onAction = {
                            val ok = viewModel.requestShizukuPermission()
                            if (!ok) {
                                onShowMessage("Shizuku belum aktif. Jalankan layanan Shizuku terlebih dahulu.")
                            }
                        }
                    )

                    PermissionStatusRow(
                        icon = Icons.Rounded.FolderSpecial,
                        title = "Akses Semua File",
                        statusText = if (state.allFilesAccessGranted) "Diizinkan" else "Belum Aktif",
                        isPositive = state.allFilesAccessGranted,
                        actionLabel = "Buka",
                        onAction = onOpenAllFilesPermission
                    )

                    PermissionStatusRow(
                        icon = Icons.Rounded.Apps,
                        title = "Akses Data Penggunaan Aplikasi",
                        statusText = if (state.usageAccessGranted) "Diizinkan (Akurat)" else "Belum Aktif (Setelan Terbatas)",
                        isPositive = state.usageAccessGranted,
                        actionLabel = if (state.usageAccessGranted) "Buka" else "Panduan",
                        onAction = {
                            if (state.usageAccessGranted) {
                                onOpenUsageAccessSettings()
                            } else {
                                showRestrictedGuide = true
                            }
                        }
                    )

                    PermissionStatusRow(
                        icon = Icons.Rounded.Notifications,
                        title = "Notifikasi Layanan Latar",
                        statusText = if (state.notificationsGranted) "Diizinkan" else "Belum Aktif",
                        isPositive = state.notificationsGranted,
                        actionLabel = "Izinkan",
                        onAction = onRequestNotificationPermission
                    )
                }
            }
        }

        // Folder Whitelist Management Section (Recursive Subfolder Protection)
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Folder,
                        contentDescription = null,
                        tint = VortexSuccess,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "Folder Whitelist (${state.whitelistedFolders.size})",
                        style = MaterialTheme.typography.titleLarge,
                        color = TextPrimary
                    )
                }
            }
        }

        if (state.whitelistedFolders.isEmpty()) {
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = VortexSurface,
                    border = BorderStroke(1.dp, VortexBorder)
                ) {
                    Text(
                        text = "Belum ada folder yang dikunci ke Whitelist. Ketuk ikon gembok pada folder di tab Jelajah untuk melindungi folder beserta seluruh subfolder di dalamnya secara otomatis.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }
        } else {
            items(
                items = state.whitelistedFolders,
                key = { "wl_folder:${it.path}" }
            ) { folder ->
                WhitelistedFolderRow(
                    folder = folder,
                    onRemove = {
                        viewModel.removeFolderFromWhitelist(folder.path)
                        onShowMessage("Folder \"${folder.name}\" & subfoldernya dibuka dari Whitelist")
                    }
                )
            }
        }

        // File Whitelist Management Section
        item {
            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = VortexSuccess,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "File Whitelist (${state.whitelistedFiles.size})",
                        style = MaterialTheme.typography.titleLarge,
                        color = TextPrimary
                    )
                }
            }
        }

        if (state.whitelistedFiles.isEmpty()) {
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = VortexSurface,
                    border = BorderStroke(1.dp, VortexBorder)
                ) {
                    Text(
                        text = "Belum ada file yang dikunci ke Whitelist. Ketuk ikon gembok pada file di Penjelajah atau Duplikat untuk melindunginya dari penghapusan otomatis.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }
        } else {
            items(
                items = state.whitelistedFiles,
                key = { it.path }
            ) { file ->
                WhitelistedFileRow(
                    file = file,
                    onRemove = {
                        viewModel.removeFromWhitelist(file.path)
                        onShowMessage("${file.name} dihapus dari Whitelist")
                    }
                )
            }
        }

        // Scan History Section
        item {
            Spacer(Modifier.height(4.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.History,
                    contentDescription = null,
                    tint = ElectricViolet,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = "Riwayat Pemindaian (${state.scanHistory.size})",
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary
                )
            }
        }

        if (state.scanHistory.isEmpty()) {
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = VortexSurface,
                    border = BorderStroke(1.dp, VortexBorder)
                ) {
                    Text(
                        text = "Belum ada riwayat pemindaian tersimpan.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }
        } else {
            items(
                items = state.scanHistory,
                key = { it.scanId }
            ) { summary ->
                ScanHistoryCard(summary = summary)
            }
        }

        // Tentang Aplikasi, Cek Pembaruan GitHub & Hak Cipta DvnPpy
        item {
            Spacer(Modifier.height(6.dp))
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = VortexSurface),
                border = BorderStroke(1.dp, NeonCyan.copy(alpha = 0.35f))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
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
                            Icon(
                                imageVector = Icons.Rounded.SystemUpdate,
                                contentDescription = null,
                                tint = NeonCyan,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = "VortexCleaner",
                                style = MaterialTheme.typography.titleMedium,
                                color = TextPrimary,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        SmallPillTag(text = "v${BuildConfig.VERSION_NAME}", color = NeonCyan)
                    }

                    Text(
                        text = "Pembaruan otomatis terhubung ke repositori resmi GitHub. Jika versi terbaru dirilis, notifikasi & pembaruan wajib akan muncul otomatis.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            enabled = !state.isCheckingUpdate,
                            onClick = { viewModel.checkGitHubUpdates(onShowMessage) },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = NeonCyan,
                                contentColor = Color.Black
                            )
                        ) {
                            Text(
                                text = if (state.isCheckingUpdate) "Memeriksa..." else "Cek Update GitHub",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        OutlinedButton(
                            onClick = { viewModel.openGitHubRepo(context) },
                            modifier = Modifier.weight(0.9f),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, ElectricViolet)
                        ) {
                            Text(
                                text = "GitHub Repo",
                                style = MaterialTheme.typography.labelMedium,
                                color = TextPrimary
                            )
                        }
                    }

                    Text(
                        text = "Copyright © 2026 DvnPpy. Hak Cipta Dilindungi.\nhttps://github.com/DvnPpy/VortexCleaner",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted
                    )
                }
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun PermissionStatusRow(
    icon: ImageVector,
    title: String,
    statusText: String,
    isPositive: Boolean,
    actionLabel: String,
    onAction: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = VortexSurfaceVariant,
        border = BorderStroke(1.dp, VortexBorder)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (isPositive) VortexSuccess else TextMuted,
                    modifier = Modifier.size(20.dp)
                )
                Column {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextPrimary,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isPositive) VortexSuccess else VortexWarning
                    )
                }
            }

            TextButton(onClick = onAction) {
                Text(
                    text = actionLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = NeonCyan
                )
            }
        }
    }
}

@Composable
private fun WhitelistedFolderRow(
    folder: WhitelistedFolderEntity,
    onRemove: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = VortexSurface,
        border = BorderStroke(1.dp, VortexSuccess.copy(alpha = 0.55f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Folder,
                        contentDescription = null,
                        tint = VortexSuccess,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = folder.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    StorageLocationBadge(location = folder.storageLocation)
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SmallPillTag(text = "Termasuk semua subfolder", color = VortexSuccess)
                }
                Text(
                    text = PathFormatter.compactPath(folder.path),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = onRemove) {
                Icon(
                    imageVector = Icons.Rounded.LockOpen,
                    contentDescription = "Buka Kunci Folder dari Whitelist",
                    tint = VortexError
                )
            }
        }
    }
}

@Composable
private fun WhitelistedFileRow(
    file: FileEntity,
    onRemove: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = VortexSurface,
        border = BorderStroke(1.dp, VortexSuccess.copy(alpha = 0.4f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = file.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${PathFormatter.compactPath(file.parentPath)} • ${ByteFormatter.format(file.fileSize)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = onRemove) {
                Icon(
                    imageVector = Icons.Rounded.LockOpen,
                    contentDescription = "Keluarkan dari Whitelist",
                    tint = VortexError
                )
            }
        }
    }
}

@Composable
private fun ScanHistoryCard(summary: ScanSummary) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = VortexSurface),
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
                Text(
                    text = DateFormatter.formatDateTime(summary.scanTimestamp),
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary
                )
                SmallPillTag(
                    text = summary.privilegeMode.name,
                    color = when (summary.privilegeMode.name) {
                        "ROOT" -> VortexSuccess
                        "SHIZUKU" -> ElectricViolet
                        else -> NeonCyan
                    }
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                HistoryMetric("File Dipindai", "${summary.totalFilesScanned} file", TextPrimary)
                HistoryMetric("Durasi", DateFormatter.formatDuration(summary.scanDurationMs), TextSecondary)
                HistoryMetric("Ruang Dibebaskan", ByteFormatter.format(summary.freedBytes), VortexSuccess)
            }

            Text(
                text = "Total indeks: ${ByteFormatter.format(summary.totalScannedBytes)} • Duplikat: ${summary.exactDuplicateFilesCount} • Serupa: ${summary.similarMediaFilesCount} • Dihapus: ${summary.deletedFilesCount} file",
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted
            )
        }
    }
}

@Composable
private fun HistoryMetric(label: String, value: String, color: Color) {
    Column {
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = TextMuted)
        Text(
            text = value,
            style = MaterialTheme.typography.labelLarge,
            color = color,
            fontWeight = FontWeight.SemiBold
        )
    }
}
