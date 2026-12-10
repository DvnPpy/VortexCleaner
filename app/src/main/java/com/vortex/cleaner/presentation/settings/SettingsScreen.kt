package com.vortex.cleaner.presentation.settings

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderSpecial
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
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
import com.vortex.cleaner.data.local.entity.FileCategory
import com.vortex.cleaner.data.local.entity.FileEntity
import com.vortex.cleaner.data.local.entity.ScanSummary
import com.vortex.cleaner.data.local.entity.WhitelistedFolderEntity
import com.vortex.cleaner.presentation.components.SmallPillTag
import com.vortex.cleaner.presentation.components.StorageLocationBadge
import com.vortex.cleaner.presentation.components.UsageAccessRestrictedGuideDialog
import com.vortex.cleaner.presentation.components.icon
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
import com.vortex.cleaner.ui.theme.accentColor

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

    // Semua kategori Whitelist tertutup secara default
    var folderWhitelistExpanded by rememberSaveable { mutableStateOf(false) }
    var expandedFileCategories by remember { mutableStateOf<Set<FileCategory>>(emptySet()) }

    // Riwayat pemindaian terdahulu tertutup secara default (hanya 1 terbaru yang langsung tampil)
    var olderHistoryExpanded by rememberSaveable { mutableStateOf(false) }

    val whitelistedFilesByCategory = remember(state.whitelistedFiles) {
        state.whitelistedFiles
            .groupBy { it.category }
            .entries
            .sortedByDescending { entry -> entry.value.sumOf { it.fileSize } }
    }
    val totalWhitelistItems = state.whitelistedFolders.size + state.whitelistedFiles.size
    val latestScan = state.scanHistory.firstOrNull()
    val olderScans = remember(state.scanHistory) {
        if (state.scanHistory.size > 1) state.scanHistory.drop(1) else emptyList()
    }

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

        // =====================================================================
        // WHITELIST BERKATEGORI (DEFAULT TERTUTUP AGAR RAPI)
        // =====================================================================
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
                        imageVector = Icons.Rounded.Shield,
                        contentDescription = null,
                        tint = VortexSuccess,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "Whitelist Terkunci ($totalWhitelistItems)",
                        style = MaterialTheme.typography.titleLarge,
                        color = TextPrimary
                    )
                }
                if (totalWhitelistItems > 0) {
                    SmallPillTag(
                        text = "${state.whitelistedFolders.size} folder • ${state.whitelistedFiles.size} file",
                        color = VortexSuccess
                    )
                }
            }
        }

        if (totalWhitelistItems == 0) {
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = VortexSurface,
                    border = BorderStroke(1.dp, VortexBorder)
                ) {
                    Text(
                        text = "Belum ada folder atau file yang dikunci ke Whitelist. Ketuk ikon gembok pada folder atau file di Jelajah/Duplikat untuk melindunginya secara otomatis.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }
        } else {
            // Kategori 1: Folder Whitelist (Rekursif Subfolder) — Default Tertutup
            if (state.whitelistedFolders.isNotEmpty()) {
                item(key = "wl_cat_folders") {
                    CollapsibleCategoryCard(
                        icon = Icons.Rounded.Folder,
                        accent = VortexSuccess,
                        title = "Folder Whitelist",
                        subtitle = "${state.whitelistedFolders.size} folder • Melindungi seluruh subfolder di dalamnya",
                        countBadge = "${state.whitelistedFolders.size}",
                        expanded = folderWhitelistExpanded,
                        onToggle = { folderWhitelistExpanded = !folderWhitelistExpanded }
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            state.whitelistedFolders.forEach { folder ->
                                WhitelistedFolderRow(
                                    folder = folder,
                                    onRemove = {
                                        viewModel.removeFolderFromWhitelist(folder.path)
                                        onShowMessage("Folder \"${folder.name}\" & subfoldernya dibuka dari Whitelist")
                                    }
                                )
                            }
                        }
                    }
                }
            }

            // Kategori File Whitelist per FileCategory (Gambar, Video, Audio, Dokumen, APK, dll.) — Default Tertutup
            whitelistedFilesByCategory.forEach { (category, categoryFiles) ->
                item(key = "wl_cat_${category.name}") {
                    val isExpanded = category in expandedFileCategories
                    val totalBytes = remember(categoryFiles) { categoryFiles.sumOf { it.fileSize } }
                    val accent = category.accentColor()
                    CollapsibleCategoryCard(
                        icon = category.icon(),
                        accent = accent,
                        title = "File ${category.displayName}",
                        subtitle = "${categoryFiles.size} file dilindungi • ${ByteFormatter.format(totalBytes)}",
                        countBadge = "${categoryFiles.size}",
                        expanded = isExpanded,
                        onToggle = {
                            expandedFileCategories = if (isExpanded) {
                                expandedFileCategories - category
                            } else {
                                expandedFileCategories + category
                            }
                        }
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            categoryFiles.forEach { file ->
                                WhitelistedFileRow(
                                    file = file,
                                    onRemove = {
                                        viewModel.removeFromWhitelist(file.path)
                                        onShowMessage("${file.name} dihapus dari Whitelist")
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }

        // =====================================================================
        // RIWAYAT PEMINDAIAN (1 TERBARU LANGSUNG TAMPIL + RIWAYAT LAMA TERTUTUP, MAKS 20)
        // =====================================================================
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
                        imageVector = Icons.Rounded.History,
                        contentDescription = null,
                        tint = ElectricViolet,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "Riwayat Pemindaian",
                        style = MaterialTheme.typography.titleLarge,
                        color = TextPrimary
                    )
                }
                SmallPillTag(
                    text = "${state.scanHistory.size}/20 tersimpan",
                    color = ElectricViolet
                )
            }
        }

        if (latestScan == null) {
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
            // 1 Riwayat Paling Terupdate langsung terlihat
            item(key = "latest_scan_${latestScan.scanId}") {
                ScanHistoryCard(
                    summary = latestScan,
                    isLatest = true
                )
            }

            // Riwayat terdahulu masuk ke kategori collapsible (default tertutup)
            if (olderScans.isNotEmpty()) {
                item(key = "older_scans_accordion") {
                    CollapsibleCategoryCard(
                        icon = Icons.Rounded.History,
                        accent = ElectricViolet,
                        title = "Riwayat Pindai Sebelumnya",
                        subtitle = "${olderScans.size} pemindaian terdahulu (maks. 20 riwayat tersimpan)",
                        countBadge = "${olderScans.size}",
                        expanded = olderHistoryExpanded,
                        onToggle = { olderHistoryExpanded = !olderHistoryExpanded }
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            olderScans.forEach { summary ->
                                ScanHistoryCard(
                                    summary = summary,
                                    isLatest = false
                                )
                            }
                        }
                    }
                }
            }
        }

        // =====================================================================
        // PERKENALAN DEVELOPER (DVNPPY) — TEPAT DI ATAS FUNGSI UPDATE APLIKASI
        // =====================================================================
        item {
            Spacer(Modifier.height(6.dp))
            DeveloperIntroCard(
                onOpenGitHubProfile = {
                    viewModel.openGitHubRepo(context)
                }
            )
        }

        // =====================================================================
        // PEMBARUAN APLIKASI GITHUB & HAK CIPTA DVNPPY
        // =====================================================================
        item {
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
                                text = "Pembaruan Aplikasi",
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
private fun CollapsibleCategoryCard(
    icon: ImageVector,
    accent: Color,
    title: String,
    subtitle: String,
    countBadge: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    content: @Composable () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = VortexSurface,
        border = BorderStroke(
            1.dp,
            if (expanded) accent.copy(alpha = 0.5f) else VortexBorder
        )
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggle)
                    .padding(horizontal = 12.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(accent.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(18.dp)
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                SmallPillTag(text = countBadge, color = accent)

                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = if (expanded) "Tutup Kategori" else "Buka Kategori",
                    tint = if (expanded) accent else TextSecondary,
                    modifier = Modifier.size(20.dp)
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 10.dp, end = 10.dp, bottom = 10.dp)
                ) {
                    content()
                }
            }
        }
    }
}

@Composable
private fun DeveloperIntroCard(
    onOpenGitHubProfile: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = VortexSurface),
        border = BorderStroke(1.dp, ElectricViolet.copy(alpha = 0.5f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(
                                colors = listOf(NeonCyan, ElectricViolet)
                            )
                        )
                        .padding(2.dp)
                        .clip(CircleShape)
                        .background(VortexSurfaceVariant),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "DP",
                        style = MaterialTheme.typography.titleMedium,
                        color = NeonCyan,
                        fontWeight = FontWeight.ExtraBold
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "DvnPpy",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                        SmallPillTag(text = "Developer", color = ElectricViolet)
                    }
                    Text(
                        text = "Pembuat & Pengembang VortexCleaner",
                        style = MaterialTheme.typography.bodySmall,
                        color = NeonCyan
                    )
                }

                Icon(
                    imageVector = Icons.Rounded.Person,
                    contentDescription = null,
                    tint = ElectricViolet,
                    modifier = Modifier.size(20.dp)
                )
            }

            Text(
                text = "Halo! Saya DvnPpy, pengembang di balik VortexCleaner. Aplikasi ini dirancang untuk membantu pengguna Android mengelola, menjelajahi, dan membersihkan penyimpanan secara cepat, transparan, dan 100% lokal di perangkat tanpa iklan maupun pelacakan.",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Code,
                        contentDescription = null,
                        tint = NeonCyan,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "github.com/DvnPpy",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextPrimary
                    )
                }

                TextButton(onClick = onOpenGitHubProfile) {
                    Text(
                        text = "Kunjungi GitHub",
                        style = MaterialTheme.typography.labelMedium,
                        color = NeonCyan,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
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
        shape = RoundedCornerShape(12.dp),
        color = VortexSurfaceVariant,
        border = BorderStroke(1.dp, VortexSuccess.copy(alpha = 0.45f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 9.dp),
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
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = folder.name,
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextPrimary,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    StorageLocationBadge(location = folder.storageLocation)
                }
                Text(
                    text = PathFormatter.compactPath(folder.path),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                    maxLines = 2,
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
        shape = RoundedCornerShape(12.dp),
        color = VortexSurfaceVariant,
        border = BorderStroke(1.dp, VortexSuccess.copy(alpha = 0.35f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = VortexSuccess,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = file.name,
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextPrimary,
                        fontWeight = FontWeight.Medium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = "${PathFormatter.compactPath(file.parentPath)} • ${ByteFormatter.format(file.fileSize)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                    maxLines = 2,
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
private fun ScanHistoryCard(
    summary: ScanSummary,
    isLatest: Boolean = false
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isLatest) VortexSurface else VortexSurfaceVariant
        ),
        border = BorderStroke(
            1.dp,
            if (isLatest) NeonCyan.copy(alpha = 0.45f) else VortexBorder
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(13.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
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
                    if (isLatest) {
                        SmallPillTag(text = "Terbaru", color = NeonCyan)
                    }
                    Text(
                        text = DateFormatter.formatDateTime(summary.scanTimestamp),
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.width(6.dp))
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
