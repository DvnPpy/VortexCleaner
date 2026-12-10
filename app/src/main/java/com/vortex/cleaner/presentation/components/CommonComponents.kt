package com.vortex.cleaner.presentation.components

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Cached
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.PlayCircleOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SdStorage
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.vortex.cleaner.BuildConfig
import com.vortex.cleaner.core.scanner.DeepScanConfig
import com.vortex.cleaner.core.scanner.ScanProgress
import com.vortex.cleaner.core.scanner.StorageScanScope
import com.vortex.cleaner.core.service.FileOperationProgress
import com.vortex.cleaner.core.service.FileOperationType
import com.vortex.cleaner.core.storage.MoveDestinationMode
import com.vortex.cleaner.core.storage.MoveFilesConfig
import com.vortex.cleaner.core.storage.StorageVolumeInfo
import com.vortex.cleaner.core.update.GitHubReleaseUpdate
import com.vortex.cleaner.core.util.ByteFormatter
import com.vortex.cleaner.core.util.DateFormatter
import com.vortex.cleaner.core.util.PathFormatter
import com.vortex.cleaner.data.local.entity.FileCategory
import com.vortex.cleaner.data.local.entity.FileEntity
import com.vortex.cleaner.data.local.entity.PrivilegeMode
import com.vortex.cleaner.data.local.entity.StorageLocation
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
import java.io.File

fun FileCategory.icon(): ImageVector = when (this) {
    FileCategory.IMAGES -> Icons.Rounded.Image
    FileCategory.VIDEOS -> Icons.Rounded.VideoFile
    FileCategory.AUDIO -> Icons.Rounded.AudioFile
    FileCategory.DOCUMENTS -> Icons.Rounded.Description
    FileCategory.APKS -> Icons.Rounded.Android
    FileCategory.ARCHIVES -> Icons.Rounded.FolderZip
    FileCategory.CACHE -> Icons.Rounded.Cached
    FileCategory.LOGS -> Icons.Rounded.BugReport
    FileCategory.OTHERS -> Icons.AutoMirrored.Rounded.InsertDriveFile
}

@Composable
fun PrivilegeModePillBadge(
    mode: PrivilegeMode,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val (accentColor, shortLabel, icon) = when (mode) {
        PrivilegeMode.ROOT -> Triple(VortexSuccess, "ROOT", Icons.Rounded.Security)
        PrivilegeMode.SHIZUKU -> Triple(ElectricViolet, "SHIZUKU", Icons.Rounded.Terminal)
        PrivilegeMode.STANDARD -> Triple(NeonCyan, "STANDARD", Icons.Rounded.Shield)
    }

    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(50),
        color = accentColor.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.55f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(accentColor)
            )
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accentColor,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = shortLabel,
                style = MaterialTheme.typography.labelMedium,
                color = accentColor,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
fun StorageLocationBadge(
    location: StorageLocation,
    modifier: Modifier = Modifier
) {
    val color = if (location == StorageLocation.EXTERNAL_SD) VortexWarning else NeonCyan
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(5.dp),
        color = color.copy(alpha = 0.16f),
        border = BorderStroke(0.6.dp, color.copy(alpha = 0.6f))
    ) {
        Text(
            text = location.badgeLabel,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
            maxLines = 1
        )
    }
}

@Composable
fun PrivilegeGuideDialog(
    mode: PrivilegeMode,
    allFilesGranted: Boolean,
    shizukuBinderReady: Boolean,
    shizukuGranted: Boolean,
    onRequestShizuku: () -> Unit,
    onOpenAllFilesSettings: () -> Unit,
    onRefreshMode: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = VortexSurface,
        titleContentColor = TextPrimary,
        textContentColor = TextSecondary,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Security,
                    contentDescription = null,
                    tint = NeonCyan
                )
                Text(
                    text = "Mode Akses & Hak Istimewa",
                    style = MaterialTheme.typography.titleLarge
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = VortexSurfaceVariant,
                    border = BorderStroke(1.dp, VortexBorder)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Mode Aktif Saat Ini",
                            style = MaterialTheme.typography.labelMedium,
                            color = TextMuted
                        )
                        Text(
                            text = mode.label,
                            style = MaterialTheme.typography.titleMedium,
                            color = NeonCyan
                        )
                    }
                }

                Text(
                    text = "• Root (UID 0): Akses penuh /data/user/0, /Android/data, pembersihan cache sistem & toybox rm -rf.\n" +
                        "• Shizuku (ADB UID 2000): Akses /Android/data, /Android/obb, dan pm trim-caches tanpa Root.\n" +
                        "• Standard: Memerlukan izin Akses Semua File untuk memindai penyimpanan publik.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )

                StatusRowLine(label = "Akses Semua File", granted = allFilesGranted)
                StatusRowLine(
                    label = "Layanan Shizuku",
                    granted = shizukuBinderReady,
                    positiveText = "Aktif",
                    negativeText = "Tidak Berjalan"
                )
                StatusRowLine(label = "Izin Shizuku", granted = shizukuGranted)

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!allFilesGranted) {
                        Button(
                            onClick = onOpenAllFilesSettings,
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(containerColor = NeonCyan)
                        ) {
                            Text("Aktifkan Akses Semua File", color = Color.Black)
                        }
                    }

                    OutlinedButton(
                        onClick = onRequestShizuku,
                        modifier = Modifier.fillMaxWidth(),
                        border = BorderStroke(1.dp, ElectricViolet)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Terminal,
                            contentDescription = null,
                            tint = ElectricViolet,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Minta Izin Shizuku", color = TextPrimary)
                    }

                    OutlinedButton(
                        onClick = onRefreshMode,
                        modifier = Modifier.fillMaxWidth(),
                        border = BorderStroke(1.dp, VortexBorder)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = null,
                            tint = NeonCyan,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Deteksi Ulang Hak Akses", color = TextPrimary)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Tutup", color = NeonCyan)
            }
        }
    )
}

@Composable
private fun StatusRowLine(
    label: String,
    granted: Boolean,
    positiveText: String = "Diizinkan",
    negativeText: String = "Belum Aktif"
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = label, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
        Text(
            text = if (granted) positiveText else negativeText,
            style = MaterialTheme.typography.labelMedium,
            color = if (granted) VortexSuccess else VortexWarning,
            fontWeight = FontWeight.SemiBold
        )
    }
}

/**
 * Dialog Checklist Pindai Mendalam: Memilih Target Memori (Internal / Eksternal SD / Campuran)
 * dan seluruh step pemindaian dalam bentuk checklist.
 */
@Composable
fun DeepScanChecklistDialog(
    hasExternalSd: Boolean,
    initialConfig: DeepScanConfig = DeepScanConfig(),
    onStartScan: (DeepScanConfig) -> Unit,
    onDismiss: () -> Unit
) {
    var scope by remember { mutableStateOf(initialConfig.storageScope) }
    var scanFiles by remember { mutableStateOf(initialConfig.scanFiles) }
    var scanProtected by remember { mutableStateOf(initialConfig.scanProtectedDirs) }
    var extractMetadata by remember { mutableStateOf(initialConfig.extractMediaMetadata) }
    var detectDuplicates by remember { mutableStateOf(initialConfig.detectExactDuplicates) }
    var detectSimilar by remember { mutableStateOf(initialConfig.detectSimilarPhotos) }
    var scanApps by remember { mutableStateOf(initialConfig.scanInstalledApps) }

    val allSelected = scanFiles && scanProtected && extractMetadata && detectDuplicates && detectSimilar && scanApps
    val anyStepSelected = scanFiles || detectDuplicates || detectSimilar || scanApps

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = VortexSurface,
        titleContentColor = TextPrimary,
        textContentColor = TextSecondary,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Rounded.Checklist, contentDescription = null, tint = NeonCyan)
                Text("Pilih Step Pindai Mendalam", style = MaterialTheme.typography.titleLarge)
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Target Memori Penyimpanan",
                    style = MaterialTheme.typography.labelLarge,
                    color = NeonCyan
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    StorageScanScope.entries.forEach { option ->
                        val enabled = option != StorageScanScope.EXTERNAL_SD || hasExternalSd
                        val selected = scope == option
                        FilterChip(
                            selected = selected,
                            enabled = enabled,
                            onClick = { scope = option },
                            label = {
                                Text(
                                    text = when (option) {
                                        StorageScanScope.MIXED -> "Campuran"
                                        StorageScanScope.INTERNAL -> "Internal"
                                        StorageScanScope.EXTERNAL_SD -> "SD Card"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = NeonCyan.copy(alpha = 0.2f),
                                selectedLabelColor = NeonCyan,
                                containerColor = VortexSurfaceVariant,
                                labelColor = TextSecondary
                            ),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                if (!hasExternalSd) {
                    Text(
                        text = "Info: Kartu SD eksternal tidak terdeteksi di perangkat ini.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted
                    )
                }

                HorizontalDivider(color = VortexBorder)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Checklist Langkah Pemindaian",
                        style = MaterialTheme.typography.labelLarge,
                        color = TextPrimary
                    )
                    TextButton(
                        onClick = {
                            val target = !allSelected
                            scanFiles = target
                            scanProtected = target
                            extractMetadata = target
                            detectDuplicates = target
                            detectSimilar = target
                            scanApps = target
                        }
                    ) {
                        Text(
                            text = if (allSelected) "Hapus Semua" else "Pilih Semua",
                            color = NeonCyan,
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }

                ScanStepCheckRow(
                    title = "1. Indeks File Penyimpanan",
                    subtitle = "Memetakan ukuran, kategori, dan tanggal semua file.",
                    checked = scanFiles,
                    onCheckedChange = { scanFiles = it }
                )
                ScanStepCheckRow(
                    title = "2. Folder Terproteksi (/Android/data & OBB)",
                    subtitle = "Memindai data aplikasi menggunakan Shizuku / Root.",
                    checked = scanProtected,
                    enabled = scanFiles,
                    onCheckedChange = { scanProtected = it }
                )
                ScanStepCheckRow(
                    title = "3. Ekstrak Metadata Media (EXIF & Video)",
                    subtitle = "Membaca resolusi foto, info kamera, dan durasi video.",
                    checked = extractMetadata,
                    enabled = scanFiles,
                    onCheckedChange = { extractMetadata = it }
                )
                ScanStepCheckRow(
                    title = "4. Deteksi Duplikat Persis (2-Tahap Hash)",
                    subtitle = "Mencocokkan file identik via MD5 4KB & Hash Penuh.",
                    checked = detectDuplicates,
                    onCheckedChange = { detectDuplicates = it }
                )
                ScanStepCheckRow(
                    title = "5. Deteksi Foto Serupa (2D DCT pHash)",
                    subtitle = "Mengelompokkan foto mirip / burst shot secara visual.",
                    checked = detectSimilar,
                    onCheckedChange = { detectSimilar = it }
                )
                ScanStepCheckRow(
                    title = "6. Pindai Penggunaan Aplikasi",
                    subtitle = "Membaca ukuran APK, Data pengguna, dan Cache tiap aplikasi.",
                    checked = scanApps,
                    onCheckedChange = { scanApps = it }
                )
            }
        },
        confirmButton = {
            Button(
                enabled = anyStepSelected,
                onClick = {
                    onStartScan(
                        DeepScanConfig(
                            storageScope = scope,
                            scanFiles = scanFiles,
                            scanProtectedDirs = scanProtected && scanFiles,
                            extractMediaMetadata = extractMetadata && scanFiles,
                            detectExactDuplicates = detectDuplicates,
                            detectSimilarPhotos = detectSimilar,
                            scanInstalledApps = scanApps
                        )
                    )
                },
                colors = ButtonDefaults.buttonColors(containerColor = NeonCyan, contentColor = Color.Black)
            ) {
                Text("Mulai Pindai", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Batal", color = TextSecondary)
            }
        }
    )
}

@Composable
private fun ScanStepCheckRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(enabled = enabled) { onCheckedChange(!checked) },
        shape = RoundedCornerShape(10.dp),
        color = if (checked && enabled) NeonCyan.copy(alpha = 0.08f) else VortexSurfaceVariant,
        border = BorderStroke(
            1.dp,
            if (checked && enabled) NeonCyan.copy(alpha = 0.4f) else VortexBorder
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(
                checked = checked && enabled,
                enabled = enabled,
                onCheckedChange = onCheckedChange,
                colors = CheckboxDefaults.colors(
                    checkedColor = NeonCyan,
                    checkmarkColor = Color.Black,
                    uncheckedColor = TextMuted
                )
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (enabled) TextPrimary else TextMuted,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted
                )
            }
        }
    }
}

/**
 * Dialog Pindah File: Mendukung Mode Otomatis (Struktur & Tata Letak Folder Sama Persis)
 * serta Mode Tujuan Manual dengan pilihan memori **Kartu SD Eksternal** maupun **Memori Internal**
 * (via System Folder Picker, tombol preset cepat, atau ketik path manual).
 */
@Composable
fun MoveFilesDialog(
    fileCount: Int,
    totalBytes: Long,
    mountedVolumes: List<StorageVolumeInfo>,
    onConfirmMove: (MoveFilesConfig) -> Unit,
    onDismiss: () -> Unit,
    folderCount: Int = 0
) {
    val context = LocalContext.current
    val hasSd = mountedVolumes.any { it.location == StorageLocation.EXTERNAL_SD }
    val internalRoot = mountedVolumes.firstOrNull { it.location == StorageLocation.INTERNAL }?.rootPath?.trimEnd('/')
        ?: "/storage/emulated/0"
    val sdVolume = mountedVolumes.firstOrNull { it.location == StorageLocation.EXTERNAL_SD }
    val sdRoot = sdVolume?.rootPath?.trimEnd('/')

    val moveTitle = when {
        folderCount > 0 && fileCount > 0 -> "Pindahkan $folderCount Folder & $fileCount File"
        folderCount > 0 -> "Pindahkan $folderCount Folder"
        else -> "Pindahkan $fileCount File"
    }

    var mode by remember { mutableStateOf(MoveDestinationMode.AUTO_MIRROR_STRUCTURE) }
    var targetLocation by remember {
        mutableStateOf(if (hasSd) StorageLocation.EXTERNAL_SD else StorageLocation.INTERNAL)
    }
    var manualTargetStorage by remember {
        mutableStateOf(if (hasSd) StorageLocation.EXTERNAL_SD else StorageLocation.INTERNAL)
    }
    var manualPath by remember {
        mutableStateOf(
            if (hasSd && sdRoot != null) "$sdRoot/VortexMoved" else "$internalRoot/VortexMoved"
        )
    }
    var manualTreeUri by remember { mutableStateOf<Uri?>(null) }
    var preserveSubfoldersInManual by remember { mutableStateOf(true) }

    fun applyManualBaseStorage(newStorage: StorageLocation, subFolder: String? = null) {
        manualTargetStorage = newStorage
        manualTreeUri = null
        val baseRoot = if (newStorage == StorageLocation.EXTERNAL_SD && sdRoot != null) {
            sdRoot
        } else {
            internalRoot
        }
        val resolvedSub = subFolder ?: run {
            val trimmed = manualPath.trim().trimEnd('/')
            when {
                sdRoot != null && trimmed.startsWith("$sdRoot/") -> trimmed.removePrefix("$sdRoot/")
                trimmed.startsWith("$internalRoot/") -> trimmed.removePrefix("$internalRoot/")
                else -> "VortexMoved"
            }
        }
        manualPath = if (resolvedSub.isBlank()) baseRoot else "$baseRoot/${resolvedSub.trimStart('/')}"
    }

    fun buildInitialPickerUri(storage: StorageLocation): Uri? {
        return runCatching {
            val volumeId = if (storage == StorageLocation.EXTERNAL_SD && sdRoot != null) {
                sdRoot.substringAfterLast('/')
            } else {
                "primary"
            }
            Uri.parse("content://com.android.externalstorage.documents/document/${Uri.encode("$volumeId:")}")
        }.getOrNull()
    }

    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
            manualTreeUri = uri
            val lastSeg = uri.lastPathSegment.orEmpty()
            val readable = if (lastSeg.startsWith("primary:")) {
                manualTargetStorage = StorageLocation.INTERNAL
                val sub = lastSeg.removePrefix("primary:").trimStart('/')
                if (sub.isEmpty()) internalRoot else "$internalRoot/$sub"
            } else if (lastSeg.contains(":")) {
                manualTargetStorage = StorageLocation.EXTERNAL_SD
                val parts = lastSeg.split(":")
                val vol = parts[0]
                val sub = parts.getOrElse(1) { "" }.trimStart('/')
                if (sub.isEmpty()) "/storage/$vol" else "/storage/$vol/$sub"
            } else {
                uri.toString()
            }
            manualPath = readable
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = VortexSurface,
        titleContentColor = TextPrimary,
        textContentColor = TextSecondary,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.AutoMirrored.Rounded.DriveFileMove, contentDescription = null, tint = NeonCyan)
                Text(moveTitle, style = MaterialTheme.typography.titleLarge)
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Total ukuran: ${ByteFormatter.format(totalBytes)}. Item akan disalin, diverifikasi ukurannya, lalu sumber dihapus agar 100% aman.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )

                if (folderCount > 0) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = VortexSuccess.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, VortexSuccess.copy(alpha = 0.45f))
                    ) {
                        Text(
                            text = "Pindah Folder Aktif: Seluruh isi & struktur subfolder di dalamnya akan ikut dipindahkan rapi. Subfolder/file yang dikunci (Whitelist) tetap aman di lokasi asal.",
                            style = MaterialTheme.typography.bodySmall,
                            color = VortexSuccess,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                // Pilihan Mode Otomatis vs Manual
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = mode == MoveDestinationMode.AUTO_MIRROR_STRUCTURE,
                        onClick = { mode = MoveDestinationMode.AUTO_MIRROR_STRUCTURE },
                        label = { Text("Otomatis (Rapi)", maxLines = 1) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = NeonCyan.copy(alpha = 0.2f),
                            selectedLabelColor = NeonCyan,
                            containerColor = VortexSurfaceVariant,
                            labelColor = TextSecondary
                        ),
                        modifier = Modifier.weight(1f)
                    )
                    FilterChip(
                        selected = mode == MoveDestinationMode.MANUAL_FOLDER,
                        onClick = { mode = MoveDestinationMode.MANUAL_FOLDER },
                        label = { Text("Tujuan Manual", maxLines = 1) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = ElectricViolet.copy(alpha = 0.24f),
                            selectedLabelColor = Color.White,
                            containerColor = VortexSurfaceVariant,
                            labelColor = TextSecondary
                        ),
                        modifier = Modifier.weight(1f)
                    )
                }

                if (mode == MoveDestinationMode.AUTO_MIRROR_STRUCTURE) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = VortexSurfaceVariant,
                        border = BorderStroke(1.dp, VortexBorder)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Mode Otomatis: Mempertahankan tata letak & subfolder persis seperti lokasi asal (contoh: DCIM/Camera → SD/DCIM/Camera).",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                FilterChip(
                                    selected = targetLocation == StorageLocation.EXTERNAL_SD,
                                    enabled = hasSd,
                                    onClick = { targetLocation = StorageLocation.EXTERNAL_SD },
                                    leadingIcon = {
                                        Icon(Icons.Rounded.SdStorage, contentDescription = null, modifier = Modifier.size(16.dp))
                                    },
                                    label = { Text("Ke SD Card", maxLines = 1) },
                                    modifier = Modifier.weight(1f)
                                )
                                FilterChip(
                                    selected = targetLocation == StorageLocation.INTERNAL,
                                    onClick = { targetLocation = StorageLocation.INTERNAL },
                                    leadingIcon = {
                                        Icon(Icons.Rounded.Smartphone, contentDescription = null, modifier = Modifier.size(16.dp))
                                    },
                                    label = { Text("Ke Internal", maxLines = 1) },
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            if (!hasSd) {
                                Text(
                                    text = "Kartu SD tidak terdeteksi. Gunakan mode Tujuan Manual untuk memindahkan ke folder pilihan di Internal.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = VortexWarning
                                )
                            } else if (sdVolume != null && targetLocation == StorageLocation.EXTERNAL_SD) {
                                Text(
                                    text = "Tujuan: ${sdVolume.rootPath} (Tersedia ${ByteFormatter.format(sdVolume.availableBytes)})",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = NeonCyan
                                )
                            }
                        }
                    }
                } else {
                    // Mode Tujuan Manual: mendukung pilihan Memori SD Card maupun Internal!
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Pilih Memori Tujuan Manual",
                            style = MaterialTheme.typography.labelMedium,
                            color = TextPrimary
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilterChip(
                                selected = manualTargetStorage == StorageLocation.EXTERNAL_SD,
                                enabled = hasSd,
                                onClick = { applyManualBaseStorage(StorageLocation.EXTERNAL_SD) },
                                leadingIcon = {
                                    Icon(Icons.Rounded.SdStorage, contentDescription = null, modifier = Modifier.size(16.dp))
                                },
                                label = { Text("Memori SD", maxLines = 1) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = VortexWarning.copy(alpha = 0.22f),
                                    selectedLabelColor = VortexWarning,
                                    selectedLeadingIconColor = VortexWarning,
                                    containerColor = VortexSurfaceVariant,
                                    labelColor = TextSecondary
                                ),
                                modifier = Modifier.weight(1f)
                            )
                            FilterChip(
                                selected = manualTargetStorage == StorageLocation.INTERNAL,
                                onClick = { applyManualBaseStorage(StorageLocation.INTERNAL) },
                                leadingIcon = {
                                    Icon(Icons.Rounded.Smartphone, contentDescription = null, modifier = Modifier.size(16.dp))
                                },
                                label = { Text("Internal", maxLines = 1) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = NeonCyan.copy(alpha = 0.2f),
                                    selectedLabelColor = NeonCyan,
                                    selectedLeadingIconColor = NeonCyan,
                                    containerColor = VortexSurfaceVariant,
                                    labelColor = TextSecondary
                                ),
                                modifier = Modifier.weight(1f)
                            )
                        }

                        if (manualTargetStorage == StorageLocation.EXTERNAL_SD && sdVolume != null) {
                            Text(
                                text = "SD Card aktif: ${sdVolume.rootPath} • Tersedia ${ByteFormatter.format(sdVolume.availableBytes)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = VortexWarning
                            )
                        } else if (!hasSd) {
                            Text(
                                text = "Kartu SD eksternal tidak terdeteksi di HP ini (hanya memori Internal yang tersedia).",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextMuted
                            )
                        }

                        // Tombol pilih folder via System Picker (diarahkan ke SD Card atau Internal sesuai pilihan)
                        OutlinedButton(
                            onClick = {
                                folderPickerLauncher.launch(buildInitialPickerUri(manualTargetStorage))
                            },
                            modifier = Modifier.fillMaxWidth(),
                            border = BorderStroke(
                                1.dp,
                                if (manualTargetStorage == StorageLocation.EXTERNAL_SD) VortexWarning else ElectricViolet
                            )
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.FolderOpen,
                                contentDescription = null,
                                tint = if (manualTargetStorage == StorageLocation.EXTERNAL_SD) VortexWarning else ElectricViolet,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (manualTargetStorage == StorageLocation.EXTERNAL_SD) {
                                    "Pilih Folder di Kartu SD (Disarankan)"
                                } else {
                                    "Pilih Folder di Memori Internal"
                                },
                                color = TextPrimary
                            )
                        }

                        // Preset folder cepat sesuai memori yang dipilih (SD Card atau Internal)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf("VortexMoved", "TelegramBackup", "DCIM", "Download").forEach { preset ->
                                Surface(
                                    onClick = { applyManualBaseStorage(manualTargetStorage, preset) },
                                    shape = RoundedCornerShape(8.dp),
                                    color = VortexSurfaceVariant,
                                    border = BorderStroke(1.dp, VortexBorder)
                                ) {
                                    Text(
                                        text = preset,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = TextSecondary,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }

                        OutlinedTextField(
                            value = manualPath,
                            onValueChange = {
                                manualPath = it
                                manualTreeUri = null
                                if (sdRoot != null && it.trim().startsWith(sdRoot)) {
                                    manualTargetStorage = StorageLocation.EXTERNAL_SD
                                } else if (it.trim().startsWith(internalRoot)) {
                                    manualTargetStorage = StorageLocation.INTERNAL
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            label = {
                                Text(
                                    if (manualTargetStorage == StorageLocation.EXTERNAL_SD) {
                                        "Path Folder Tujuan (SD Card)"
                                    } else {
                                        "Path Folder Tujuan (Internal)"
                                    }
                                )
                            },
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = if (manualTargetStorage == StorageLocation.EXTERNAL_SD) VortexWarning else ElectricViolet,
                                unfocusedBorderColor = VortexBorder,
                                focusedTextColor = TextPrimary,
                                unfocusedTextColor = TextPrimary
                            )
                        )

                        ScanStepCheckRow(
                            title = "Pertahankan struktur subfolder asal",
                            subtitle = "Jika dicentang, tata letak folder lama tetap dibuat di dalam folder tujuan.",
                            checked = preserveSubfoldersInManual,
                            onCheckedChange = { preserveSubfoldersInManual = it }
                        )
                    }
                }
            }
        },
        confirmButton = {
            val canMove = if (mode == MoveDestinationMode.AUTO_MIRROR_STRUCTURE) {
                targetLocation == StorageLocation.INTERNAL || hasSd
            } else {
                manualPath.isNotBlank() || manualTreeUri != null
            }

            Button(
                enabled = canMove,
                onClick = {
                    val effectiveTargetLocation = if (mode == MoveDestinationMode.AUTO_MIRROR_STRUCTURE) {
                        targetLocation
                    } else {
                        manualTargetStorage
                    }
                    onConfirmMove(
                        MoveFilesConfig(
                            mode = mode,
                            targetStorageLocation = effectiveTargetLocation,
                            manualFolderPath = manualPath.trim(),
                            manualTreeUriString = manualTreeUri?.toString(),
                            preserveSubfoldersInManual = preserveSubfoldersInManual
                        )
                    )
                },
                colors = ButtonDefaults.buttonColors(containerColor = NeonCyan, contentColor = Color.Black)
            ) {
                Text("Pindahkan Sekarang", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Batal", color = TextSecondary)
            }
        }
    )
}

@Composable
fun LiveScanProgressCard(
    progress: ScanProgress,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = progress.isRunning,
        enter = fadeIn() + slideInVertically(),
        exit = fadeOut() + slideOutVertically()
    ) {
        Card(
            modifier = modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = VortexSurface),
            border = BorderStroke(1.dp, NeonCyan.copy(alpha = 0.45f))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = progress.phase.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = NeonCyan
                        )
                        if (progress.message.isNotBlank()) {
                            Text(
                                text = progress.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    TextButton(
                        onClick = onCancel,
                        colors = ButtonDefaults.textButtonColors(contentColor = VortexError)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Batal",
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("Batal")
                    }
                }

                if (progress.isIndeterminate) {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(4.dp)),
                        color = NeonCyan,
                        trackColor = VortexSurfaceVariant
                    )
                } else {
                    LinearProgressIndicator(
                        progress = { progress.progressFraction.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(4.dp)),
                        color = NeonCyan,
                        trackColor = VortexSurfaceVariant
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = buildString {
                            append("${progress.processedFiles} item")
                            if (progress.totalFiles > 0) append(" / ${progress.totalFiles}")
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = TextPrimary
                    )
                    Text(
                        text = ByteFormatter.format(progress.scannedBytes),
                        style = MaterialTheme.typography.labelMedium,
                        color = ElectricViolet
                    )
                }

                if (progress.currentPath.isNotBlank()) {
                    Text(
                        text = PathFormatter.compactPath(progress.currentPath),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

/**
 * Kartu Animasi Progress Penghapusan & Pemindahan File Real-Time.
 * Tetap tampil mulus bahkan saat Pindai Mendalam sedang berjalan paralel!
 */
@Composable
fun AnimatedFileOperationCard(
    progress: FileOperationProgress,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = progress.isRunning,
        enter = fadeIn() + slideInVertically(initialOffsetY = { -it }),
        exit = fadeOut() + slideOutVertically(targetOffsetY = { -it }),
        modifier = modifier
    ) {
        val isDelete = progress.type == FileOperationType.DELETE
        val accent = if (isDelete) VortexError else NeonCyan
        val icon = if (isDelete) Icons.Rounded.DeleteSweep else Icons.AutoMirrored.Rounded.DriveFileMove

        val infiniteTransition = rememberInfiniteTransition(label = "file_op_pulse")
        val pulseScale by infiniteTransition.animateFloat(
            initialValue = 0.92f,
            targetValue = 1.12f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 650, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "icon_pulse"
        )

        val animatedFraction by animateFloatAsState(
            targetValue = progress.progressFraction.coerceIn(0f, 1f),
            animationSpec = tween(durationMillis = 260),
            label = "op_progress"
        )
        val percent = (animatedFraction * 100f).toInt().coerceIn(0, 100)

        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 6.dp),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = VortexSurfaceVariant),
            border = BorderStroke(1.2.dp, accent.copy(alpha = 0.7f)),
            elevation = CardDefaults.cardElevation(defaultElevation = 8.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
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
                                .size(38.dp)
                                .scale(pulseScale)
                                .clip(CircleShape)
                                .background(accent.copy(alpha = 0.18f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                tint = accent,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        Column {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = progress.type.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = accent,
                                    fontWeight = FontWeight.Bold
                                )
                                SmallPillTag(text = "$percent%", color = accent)
                            }
                            Text(
                                text = progress.statusMessage.ifBlank {
                                    "${progress.processedCount}/${progress.totalCount} file"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    TextButton(
                        onClick = onCancel,
                        colors = ButtonDefaults.textButtonColors(contentColor = TextSecondary)
                    ) {
                        Text("Batal", style = MaterialTheme.typography.labelMedium)
                    }
                }

                LinearProgressIndicator(
                    progress = { animatedFraction },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(6.dp)),
                    color = accent,
                    trackColor = VortexSurface
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = progress.currentFileName.ifBlank { "Memproses..." },
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "${ByteFormatter.format(progress.processedBytes)} / ${ByteFormatter.format(progress.totalBytes)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = NeonCyan,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

@Composable
fun FileThumbnail(
    file: FileEntity,
    size: Dp = 48.dp,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val categoryColor = file.category.accentColor()
    val isVisualMedia = file.category == FileCategory.IMAGES || file.category == FileCategory.VIDEOS

    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(10.dp))
            .background(categoryColor.copy(alpha = 0.14f))
            .border(1.dp, VortexBorder, RoundedCornerShape(10.dp))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        contentAlignment = Alignment.Center
    ) {
        if (isVisualMedia) {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(File(file.path))
                    .size(160)
                    .crossfade(true)
                    .build(),
                contentDescription = file.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            if (file.category == FileCategory.VIDEOS) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.35f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayCircleOutline,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        } else {
            Icon(
                imageVector = file.category.icon(),
                contentDescription = file.category.displayName,
                tint = categoryColor,
                modifier = Modifier.size(size * 0.5f)
            )
        }
    }
}

@Composable
fun FileListItem(
    file: FileEntity,
    subtitleOverride: String? = null,
    badgeText: String? = null,
    badgeColor: Color = NeonCyan,
    onOpenFile: (() -> Unit)? = null,
    onToggleSelect: (Boolean) -> Unit,
    onToggleWhitelist: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val borderColor = when {
        file.isWhitelisted -> VortexSuccess.copy(alpha = 0.45f)
        file.isMarkedForDeletion -> VortexError.copy(alpha = 0.55f)
        else -> VortexBorder
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable {
                if (!file.isWhitelisted) {
                    onToggleSelect(!file.isMarkedForDeletion)
                }
            },
        shape = RoundedCornerShape(14.dp),
        color = if (file.isMarkedForDeletion) VortexError.copy(alpha = 0.08f) else VortexSurface,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(
                checked = file.isMarkedForDeletion && !file.isWhitelisted,
                enabled = !file.isWhitelisted,
                onCheckedChange = onToggleSelect,
                colors = CheckboxDefaults.colors(
                    checkedColor = VortexError,
                    uncheckedColor = TextMuted,
                    disabledUncheckedColor = VortexSuccess.copy(alpha = 0.4f)
                )
            )

            // Ketuk thumbnail langsung membuka pratinjau file dengan aplikasi eksternal (tanpa menghilangkan pilihan)
            FileThumbnail(
                file = file,
                size = 44.dp,
                onClick = onOpenFile
            )

            Spacer(Modifier.width(9.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                // Nama file lengkap (detail multi-baris agar nama panjang terbaca utuh)
                Text(
                    text = file.name,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextPrimary,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )

                // Lokasi & badge status
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    StorageLocationBadge(location = file.storageLocation)
                    if (badgeText != null) {
                        SmallPillTag(text = badgeText, color = badgeColor)
                    } else if (file.isWhitelisted) {
                        SmallPillTag(text = "Dilindungi", color = VortexSuccess)
                    } else if (file.isAutoDownloadPattern) {
                        SmallPillTag(text = "Auto-DL", color = VortexWarning)
                    }
                    if (file.extension.isNotBlank()) {
                        SmallPillTag(text = file.extension.uppercase(), color = TextSecondary)
                    }
                }

                // Path detail (hingga 2 baris agar folder asal terbaca jelas)
                Text(
                    text = subtitleOverride ?: PathFormatter.compactPath(file.parentPath),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                // Ukuran + Tanggal & Waktu detail
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = ByteFormatter.format(file.fileSize),
                        style = MaterialTheme.typography.labelMedium,
                        color = NeonCyan,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = DateFormatter.formatDateTime(file.lastModified),
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Tombol aksi ringkas vertikal agar nama file punya ruang horizontal luas
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                if (onOpenFile != null) {
                    IconButton(
                        onClick = onOpenFile,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Visibility,
                            contentDescription = "Buka / Pratinjau File",
                            tint = NeonCyan,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                IconButton(
                    onClick = { onToggleWhitelist(!file.isWhitelisted) },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = if (file.isWhitelisted) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                        contentDescription = if (file.isWhitelisted) "Hapus dari Whitelist" else "Tambahkan ke Whitelist",
                        tint = if (file.isWhitelisted) VortexSuccess else TextMuted,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun SmallPillTag(
    text: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(6.dp),
        color = color.copy(alpha = 0.16f),
        border = BorderStroke(0.5.dp, color.copy(alpha = 0.5f))
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            maxLines = 1
        )
    }
}

@Composable
fun StickyDeletionBar(
    selectedCount: Int,
    selectedBytes: Long,
    onClearSelection: () -> Unit,
    onMoveClick: (() -> Unit)? = null,
    onDeleteClick: () -> Unit,
    selectedFolderCount: Int = 0,
    modifier: Modifier = Modifier
) {
    val hasSelection = selectedCount > 0 || selectedFolderCount > 0
    val selectionLabel = when {
        selectedFolderCount > 0 && selectedCount > 0 -> "$selectedFolderCount folder, $selectedCount file"
        selectedFolderCount > 0 -> "$selectedFolderCount folder dipilih"
        else -> "$selectedCount dipilih"
    }

    AnimatedVisibility(
        visible = hasSelection,
        enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
        exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
        modifier = modifier
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = VortexSurfaceVariant,
            border = BorderStroke(1.dp, NeonCyan.copy(alpha = 0.45f)),
            shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp),
            shadowElevation = 12.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    IconButton(
                        onClick = onClearSelection,
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Batal Pilih",
                            tint = TextSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(Modifier.width(4.dp))
                    Column {
                        Text(
                            text = selectionLabel,
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = ByteFormatter.format(selectedBytes),
                            style = MaterialTheme.typography.labelMedium,
                            color = NeonCyan,
                            maxLines = 1
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (onMoveClick != null) {
                        OutlinedButton(
                            onClick = onMoveClick,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, ElectricViolet)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.DriveFileMove,
                                contentDescription = null,
                                tint = ElectricViolet,
                                modifier = Modifier.size(17.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text("Pindah", color = TextPrimary, fontWeight = FontWeight.SemiBold)
                        }
                    }

                    Button(
                        onClick = onDeleteClick,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = VortexError,
                            contentColor = Color.White
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteForever,
                            contentDescription = null,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("Hapus", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
fun DeleteConfirmationDialog(
    fileCount: Int,
    totalBytes: Long,
    privilegeMode: PrivilegeMode,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    folderCount: Int = 0
) {
    val targetSummary = when {
        folderCount > 0 && fileCount > 0 -> "$folderCount folder dan $fileCount file"
        folderCount > 0 -> "$folderCount folder beserta isinya"
        else -> "$fileCount file"
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = VortexSurface,
        titleContentColor = TextPrimary,
        textContentColor = TextSecondary,
        icon = {
            Icon(
                imageVector = Icons.Rounded.WarningAmber,
                contentDescription = null,
                tint = VortexError,
                modifier = Modifier.size(32.dp)
            )
        },
        title = {
            Text(
                text = "Konfirmasi Hapus Permanen",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Anda akan menghapus $targetSummary secara permanen dengan perkiraan total ukuran ${ByteFormatter.format(totalBytes)}.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextPrimary
                )
                if (folderCount > 0) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = VortexSuccess.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, VortexSuccess.copy(alpha = 0.45f))
                    ) {
                        Text(
                            text = "Keamanan Whitelist aktif: jika di dalam folder yang dipilih terdapat subfolder atau file yang dikunci (Whitelist), item tersebut akan tetap dipertahankan 100% aman.",
                            style = MaterialTheme.typography.bodySmall,
                            color = VortexSuccess,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
                Text(
                    text = "Penghapusan berjalan dengan animasi progres dan tetap dapat dilakukan meskipun pemindaian sedang berlangsung.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
                Text(
                    text = "Metode eksekusi: ${privilegeMode.label}",
                    style = MaterialTheme.typography.labelMedium,
                    color = NeonCyan
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(
                    containerColor = VortexError,
                    contentColor = Color.White
                )
            ) {
                Text("Hapus Sekarang", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Batal", color = TextSecondary)
            }
        }
    )
}

/**
 * Dialog panduan & tombol perbaikan untuk "Setelan Terbatas" (Restricted Settings) pada HP Samsung One UI
 * dan Android 13–15 saat mengaktifkan Akses Data Penggunaan (Usage Access).
 */
@Composable
fun UsageAccessRestrictedGuideDialog(
    privilegeMode: PrivilegeMode,
    onUnlockViaShell: () -> Unit,
    onOpenUsageAccessSettings: () -> Unit,
    onOpenAppInfoSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    val isElevated = privilegeMode != PrivilegeMode.STANDARD
    val scrollState = rememberScrollState()

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = VortexSurface,
        titleContentColor = TextPrimary,
        textContentColor = TextSecondary,
        title = {
            Text(
                text = "Buka Akses Penggunaan & Setelan Terbatas",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(scrollState),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Pada HP Samsung (One UI) & Android 13+, aplikasi yang diinstal langsung dari APK dibatasi oleh \"Setelan terbatas\" dan menu pembukanya disembunyikan sampai Langkah 1 dijalankan.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )

                // Opsi 0: Bypass Instan via Shizuku / Root
                if (isElevated) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = VortexSuccess.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, VortexSuccess.copy(alpha = 0.5f))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "Mode ${privilegeMode.name} Aktif — Buka Otomatis 1 Klik!",
                                style = MaterialTheme.typography.labelLarge,
                                color = VortexSuccess
                            )
                            Text(
                                text = "VortexCleaner dapat langsung membuka Setelan Terbatas & mengaktifkan izin Akses Penggunaan tanpa perlu masuk ke Pengaturan Samsung.",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                            Button(
                                onClick = onUnlockViaShell,
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = VortexSuccess,
                                    contentColor = Color.Black
                                )
                            ) {
                                Text("Aktifkan Otomatis via ${privilegeMode.name}", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                // Langkah 1
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = VortexSurfaceVariant,
                    border = BorderStroke(1.dp, VortexBorder)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Langkah 1 (WAJIB agar menu unlock muncul)",
                            style = MaterialTheme.typography.labelLarge,
                            color = NeonCyan
                        )
                        Text(
                            text = "Ketuk tombol di bawah → cari \"VortexCleaner\" di daftar → ketuk saklarnya sekali sampai muncul peringatan \"Setelan terbatas\" → klik OK.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                        OutlinedButton(
                            onClick = onOpenUsageAccessSettings,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, NeonCyan.copy(alpha = 0.6f))
                        ) {
                            Text("1. Buka Akses Data Penggunaan", color = NeonCyan)
                        }
                    }
                }

                // Langkah 2
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = VortexSurfaceVariant,
                    border = BorderStroke(1.dp, VortexBorder)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Langkah 2 — Buka Kunci di Info Aplikasi",
                            style = MaterialTheme.typography.labelLarge,
                            color = ElectricViolet
                        )
                        Text(
                            text = "Buka Info Aplikasi di bawah → ketuk ikon ⋮ (titik tiga di pojok kanan atas) → pilih \"Izinkan setelan terbatas\" → verifikasi PIN/sidik jari.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                        OutlinedButton(
                            onClick = onOpenAppInfoSettings,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, ElectricViolet.copy(alpha = 0.65f))
                        ) {
                            Text("2. Buka Info Aplikasi (Menu ⋮)", color = ElectricViolet)
                        }
                    }
                }

                // Langkah 3
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = VortexSurfaceVariant,
                    border = BorderStroke(1.dp, VortexBorder)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Langkah 3 — Aktifkan Saklar",
                            style = MaterialTheme.typography.labelLarge,
                            color = VortexSuccess
                        )
                        Text(
                            text = "Kembali tekan tombol Langkah 1 di atas, lalu aktifkan saklar VortexCleaner. Setelah itu kembali ke sini dan pindai ulang.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                }

                // Catatan khusus Samsung Auto Blocker & ADB
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = VortexWarning.copy(alpha = 0.1f),
                    border = BorderStroke(1.dp, VortexWarning.copy(alpha = 0.35f))
                ) {
                    Text(
                        text = "Tips Samsung One UI 6/7: Jika menu ⋮ tetap tidak muncul di Info Aplikasi, pastikan fitur \"Keamanan & Privasi → Pemblokir Otomatis (Auto Blocker)\" dimatikan sementara, ATAU instal aplikasi langsung via Android Studio (kabel USB) agar tidak kena Setelan Terbatas.",
                        style = MaterialTheme.typography.labelSmall,
                        color = VortexWarning,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Tutup", color = TextPrimary)
            }
        }
    )
}

/**
 * Dialog Pembaruan Wajib dari GitHub Releases (non-dismissable):
 * Muncul otomatis saat versi di GitHub (`DvnPpy/VortexCleaner`) lebih baru daripada versi terpasang.
 */
@Composable
fun MandatoryUpdateDialog(
    release: GitHubReleaseUpdate,
    isChecking: Boolean,
    onDownloadUpdate: () -> Unit,
    onOpenGitHubReleasePage: () -> Unit,
    onRecheck: () -> Unit
) {
    AlertDialog(
        onDismissRequest = { /* Wajib update — dialog tidak dapat ditutup */ },
        properties = DialogProperties(
            dismissOnBackPress = false,
            dismissOnClickOutside = false
        ),
        containerColor = VortexSurface,
        titleContentColor = TextPrimary,
        textContentColor = TextSecondary,
        icon = {
            Icon(
                imageVector = Icons.Rounded.SystemUpdate,
                contentDescription = null,
                tint = NeonCyan,
                modifier = Modifier.size(34.dp)
            )
        },
        title = {
            Text(
                text = "Pembaruan Wajib Tersedia",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = NeonCyan.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, NeonCyan.copy(alpha = 0.45f))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = release.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = NeonCyan,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Versi terpasang: v${BuildConfig.VERSION_NAME} → Terbaru: ${release.tagName}",
                            style = MaterialTheme.typography.labelMedium,
                            color = TextPrimary
                        )
                    }
                }

                Text(
                    text = "Versi baru VortexCleaner telah dirilis di GitHub. Anda wajib mengunduh dan memasang pembaruan ini untuk melanjutkan penggunaan aplikasi.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = VortexSurfaceVariant,
                    border = BorderStroke(1.dp, VortexBorder)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Catatan Rilis:",
                            style = MaterialTheme.typography.labelMedium,
                            color = ElectricViolet,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = release.releaseNotes,
                            style = MaterialTheme.typography.bodySmall,
                            color = TextPrimary
                        )
                    }
                }

                Button(
                    onClick = onDownloadUpdate,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = NeonCyan,
                        contentColor = Color.Black
                    )
                ) {
                    Text(
                        text = if (!release.apkAssetName.isNullOrBlank()) {
                            "Unduh ${release.apkAssetName}"
                        } else {
                            "Unduh Pembaruan (${release.tagName})"
                        },
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                OutlinedButton(
                    onClick = onOpenGitHubReleasePage,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, ElectricViolet)
                ) {
                    Text("Buka Halaman Rilis GitHub", color = TextPrimary)
                }

                Text(
                    text = "© 2026 DvnPpy • github.com/DvnPpy/VortexCleaner",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = !isChecking,
                onClick = onRecheck
            ) {
                Text(
                    text = if (isChecking) "Memeriksa..." else "Cek Ulang",
                    color = NeonCyan
                )
            }
        }
    )
}
