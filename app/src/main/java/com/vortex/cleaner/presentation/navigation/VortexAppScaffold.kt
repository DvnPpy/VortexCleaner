package com.vortex.cleaner.presentation.navigation

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.AutoAwesomeMotion
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.vortex.cleaner.core.scanner.StorageScanScope
import com.vortex.cleaner.core.service.CleanerForegroundService
import com.vortex.cleaner.core.service.CleanerTaskCoordinator
import com.vortex.cleaner.core.service.CleanerTaskEvent
import com.vortex.cleaner.core.update.GitHubUpdateChecker
import com.vortex.cleaner.core.util.ByteFormatter
import com.vortex.cleaner.core.util.DateFormatter
import com.vortex.cleaner.domain.model.StorageScopeFilter
import com.vortex.cleaner.presentation.apps.AppsScreen
import com.vortex.cleaner.presentation.components.AnimatedFileOperationCard
import com.vortex.cleaner.presentation.components.MandatoryUpdateDialog
import com.vortex.cleaner.presentation.dashboard.DashboardScreen
import com.vortex.cleaner.presentation.duplicates.DuplicatesScreen
import com.vortex.cleaner.presentation.duplicates.DuplicatesTabRequest
import com.vortex.cleaner.presentation.explorer.ExplorerPresetRequest
import com.vortex.cleaner.presentation.explorer.ExplorerScreen
import com.vortex.cleaner.presentation.settings.SettingsScreen
import com.vortex.cleaner.ui.theme.AmoledBlack
import com.vortex.cleaner.ui.theme.NeonCyan
import com.vortex.cleaner.ui.theme.TextMuted
import com.vortex.cleaner.ui.theme.TextPrimary
import com.vortex.cleaner.ui.theme.VortexSurface
import com.vortex.cleaner.ui.theme.VortexSurfaceVariant
import kotlinx.coroutines.launch

enum class VortexDestination(
    val route: String,
    val label: String,
    val icon: ImageVector
) {
    DASHBOARD("dashboard", "Beranda", Icons.Rounded.Dashboard),
    EXPLORER("explorer", "Jelajah", Icons.Rounded.FolderOpen),
    DUPLICATES("duplicates", "Duplikat", Icons.Rounded.AutoAwesomeMotion),
    APPS("apps", "Aplikasi", Icons.Rounded.Apps),
    SETTINGS("settings", "Pengaturan", Icons.Rounded.Tune)
}

@Composable
fun VortexAppScaffold(
    taskCoordinator: CleanerTaskCoordinator,
    gitHubUpdateChecker: GitHubUpdateChecker,
    onOpenAllFilesPermission: () -> Unit,
    onOpenUsageAccessSettings: () -> Unit,
    onOpenAppInfoSettings: () -> Unit,
    onRequestNotificationPermission: () -> Unit
) {
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    val fileOpProgress by taskCoordinator.fileOpProgress.collectAsStateWithLifecycle()
    val mandatoryUpdate by gitHubUpdateChecker.mandatoryUpdate.collectAsStateWithLifecycle()
    val isCheckingUpdate by gitHubUpdateChecker.isChecking.collectAsStateWithLifecycle()

    var explorerPreset by remember { mutableStateOf<ExplorerPresetRequest?>(null) }
    var duplicatesTabRequest by remember { mutableStateOf<DuplicatesTabRequest?>(null) }

    fun showMessage(msg: String) {
        scope.launch {
            snackbarHostState.showSnackbar(msg)
        }
    }

    // Cek pembaruan wajib dari GitHub Releases saat aplikasi dibuka
    LaunchedEffect(gitHubUpdateChecker) {
        gitHubUpdateChecker.checkForUpdate(notifyIfAvailable = true)
    }

    // Dialog Wajib Update: memblokir aplikasi hingga pengguna mengunduh versi baru di GitHub
    mandatoryUpdate?.let { release ->
        MandatoryUpdateDialog(
            release = release,
            isChecking = isCheckingUpdate,
            onDownloadUpdate = { gitHubUpdateChecker.openDownloadUrl(context, release) },
            onOpenGitHubReleasePage = { gitHubUpdateChecker.openWebUrl(context, release.htmlUrl) },
            onRecheck = {
                scope.launch {
                    gitHubUpdateChecker.checkForUpdate(notifyIfAvailable = false)
                }
            }
        )
    }

    // Listen to Foreground Service completion/error events globally
    LaunchedEffect(taskCoordinator) {
        taskCoordinator.events.collect { event ->
            val msg = when (event) {
                is CleanerTaskEvent.ScanCompleted ->
                    "Pemindaian selesai (${DateFormatter.formatDuration(event.durationMs)}): ${event.totalFiles} file, ${event.duplicateFiles} duplikat, ${event.similarFiles} foto serupa."
                is CleanerTaskEvent.AppScanCompleted ->
                    "Pindai aplikasi selesai: ${event.totalApps} aplikasi (${ByteFormatter.format(event.totalBytes)} total ruang)."
                is CleanerTaskEvent.CacheTrimCompleted -> event.detailMessage
                is CleanerTaskEvent.BulkDeleteCompleted -> {
                    val failNote = if (event.failedCount > 0) " (${event.failedCount} gagal)" else ""
                    "Terhapus ${event.deletedCount} item (${ByteFormatter.format(event.freedBytes)} dibebaskan)$failNote."
                }
                is CleanerTaskEvent.MoveFilesCompleted -> {
                    val failNote = if (event.failedCount > 0) {
                        val reason = event.failureReason?.let { ": $it" } ?: ""
                        " (${event.failedCount} gagal$reason)"
                    } else {
                        ""
                    }
                    "Berhasil memindahkan ${event.movedCount} item (${ByteFormatter.format(event.movedBytes)})$failNote."
                }
                is CleanerTaskEvent.TaskCancelled -> event.message
                is CleanerTaskEvent.TaskFailed -> "Gagal: ${event.errorMessage}"
            }
            snackbarHostState.showSnackbar(msg)
        }
    }

    fun navigateToTab(destination: VortexDestination) {
        navController.navigate(destination.route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = AmoledBlack,
        snackbarHost = {
            SnackbarHost(hostState = snackbarHostState) { data ->
                Snackbar(
                    snackbarData = data,
                    containerColor = VortexSurfaceVariant,
                    contentColor = TextPrimary,
                    actionColor = NeonCyan
                )
            }
        },
        bottomBar = {
            NavigationBar(
                containerColor = VortexSurface,
                tonalElevation = 0.dp
            ) {
                VortexDestination.entries.forEach { destination ->
                    val selected = currentRoute == destination.route
                    NavigationBarItem(
                        selected = selected,
                        onClick = { navigateToTab(destination) },
                        icon = {
                            Icon(
                                imageVector = destination.icon,
                                contentDescription = destination.label
                            )
                        },
                        label = {
                            Text(
                                text = destination.label,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = NeonCyan,
                            selectedTextColor = NeonCyan,
                            unselectedIconColor = TextMuted,
                            unselectedTextColor = TextMuted,
                            indicatorColor = NeonCyan.copy(alpha = 0.14f)
                        )
                    )
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Animasi progres Hapus / Pindah file tampil di semua tab & tetap berjalan paralel saat Pindai aktif
            AnimatedVisibility(
                visible = fileOpProgress.isRunning,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                AnimatedFileOperationCard(
                    progress = fileOpProgress,
                    onCancel = { CleanerForegroundService.cancelFileOpTask(context) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }

            NavHost(
                navController = navController,
                startDestination = VortexDestination.DASHBOARD.route,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                composable(VortexDestination.DASHBOARD.route) {
                    DashboardScreen(
                        onOpenAllFilesPermission = onOpenAllFilesPermission,
                        onNavigateToExplorerCategory = { category, scanScope ->
                            val scopeFilter = when (scanScope) {
                                StorageScanScope.MIXED -> StorageScopeFilter.MIXED
                                StorageScanScope.INTERNAL -> StorageScopeFilter.INTERNAL
                                StorageScanScope.EXTERNAL_SD -> StorageScopeFilter.EXTERNAL_SD
                            }
                            explorerPreset = ExplorerPresetRequest(
                                token = System.nanoTime(),
                                category = category,
                                minSizeBytes = 0L,
                                storageScope = scopeFilter
                            )
                            navigateToTab(VortexDestination.EXPLORER)
                        },
                        onNavigateToLargeFiles = {
                            explorerPreset = ExplorerPresetRequest(
                                token = System.nanoTime(),
                                category = null,
                                minSizeBytes = 10L * 1024L * 1024L,
                                storageScope = StorageScopeFilter.MIXED
                            )
                            navigateToTab(VortexDestination.EXPLORER)
                        },
                        onNavigateToDuplicatesTab = { tabIndex ->
                            duplicatesTabRequest = DuplicatesTabRequest(
                                token = System.nanoTime(),
                                tabIndex = tabIndex
                            )
                            navigateToTab(VortexDestination.DUPLICATES)
                        },
                        onShowMessage = ::showMessage
                    )
                }

                composable(VortexDestination.EXPLORER.route) {
                    ExplorerScreen(
                        presetRequest = explorerPreset,
                        onShowMessage = ::showMessage
                    )
                }

                composable(VortexDestination.DUPLICATES.route) {
                    DuplicatesScreen(
                        tabRequest = duplicatesTabRequest,
                        onShowMessage = ::showMessage
                    )
                }

                composable(VortexDestination.APPS.route) {
                    AppsScreen(
                        onOpenUsageAccessSettings = onOpenUsageAccessSettings,
                        onOpenAppInfoSettings = onOpenAppInfoSettings,
                        onShowMessage = ::showMessage
                    )
                }

                composable(VortexDestination.SETTINGS.route) {
                    SettingsScreen(
                        onOpenAllFilesPermission = onOpenAllFilesPermission,
                        onOpenUsageAccessSettings = onOpenUsageAccessSettings,
                        onOpenAppInfoSettings = onOpenAppInfoSettings,
                        onRequestNotificationPermission = onRequestNotificationPermission,
                        onShowMessage = ::showMessage
                    )
                }
            }
        }
    }
}
