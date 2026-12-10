package com.vortex.cleaner.presentation.apps

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vortex.cleaner.core.scanner.ScanProgress
import com.vortex.cleaner.core.service.CleanerForegroundService
import com.vortex.cleaner.core.service.CleanerTaskCoordinator
import com.vortex.cleaner.data.local.entity.AppStorageEntity
import com.vortex.cleaner.data.local.entity.PrivilegeMode
import com.vortex.cleaner.domain.model.AppSortOption
import com.vortex.cleaner.domain.repository.StorageRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class AppFilterType(val label: String) {
    USER_ONLY("Aplikasi Pengguna"),
    ALL("Semua"),
    SYSTEM_ONLY("Sistem")
}

data class AppsUiState(
    val apps: List<AppStorageEntity> = emptyList(),
    val totalAppsCount: Int = 0,
    val totalAllBytes: Long = 0L,
    val totalApkBytes: Long = 0L,
    val totalDataBytes: Long = 0L,
    val totalCacheBytes: Long = 0L,
    val searchQuery: String = "",
    val filterType: AppFilterType = AppFilterType.USER_ONLY,
    val sortOption: AppSortOption = AppSortOption.TOTAL_DESC,
    val hasUsageStatsPermission: Boolean = false,
    val privilegeMode: PrivilegeMode = PrivilegeMode.STANDARD,
    val scanProgress: ScanProgress = ScanProgress()
)

@HiltViewModel
class AppsViewModel @Inject constructor(
    private val storageRepository: StorageRepository,
    private val taskCoordinator: CleanerTaskCoordinator
) : ViewModel() {

    private val searchQuery = MutableStateFlow("")
    private val filterType = MutableStateFlow(AppFilterType.USER_ONLY)
    private val sortOption = MutableStateFlow(AppSortOption.TOTAL_DESC)
    private val hasUsageStats = MutableStateFlow(storageRepository.hasUsageStatsPermission())

    private val filterControlsFlow = combine(
        searchQuery,
        filterType,
        sortOption,
        hasUsageStats,
        storageRepository.privilegeMode
    ) { q, type, sort, usageOk, mode ->
        FilterControls(q, type, sort, usageOk, mode)
    }

    val uiState: StateFlow<AppsUiState> = combine(
        storageRepository.observeInstalledApps(),
        filterControlsFlow,
        taskCoordinator.progress
    ) { allApps, controls, progress ->
        val filtered = allApps
            .filter { app ->
                when (controls.filterType) {
                    AppFilterType.ALL -> true
                    AppFilterType.USER_ONLY -> !app.isSystemApp
                    AppFilterType.SYSTEM_ONLY -> app.isSystemApp
                }
            }
            .filter { app ->
                val q = controls.query.trim()
                q.isEmpty() ||
                    app.appName.contains(q, ignoreCase = true) ||
                    app.packageName.contains(q, ignoreCase = true)
            }
            .let { list ->
                when (controls.sortOption) {
                    AppSortOption.TOTAL_DESC -> list.sortedByDescending { it.totalBytes }
                    AppSortOption.DATA_DESC -> list.sortedByDescending { it.dataBytes }
                    AppSortOption.CACHE_DESC -> list.sortedByDescending { it.cacheBytes }
                    AppSortOption.APK_DESC -> list.sortedByDescending { it.appBytes }
                    AppSortOption.NAME_ASC -> list.sortedBy { it.appName.lowercase() }
                }
            }

        AppsUiState(
            apps = filtered,
            totalAppsCount = filtered.size,
            totalAllBytes = filtered.sumOf { it.totalBytes },
            totalApkBytes = filtered.sumOf { it.appBytes },
            totalDataBytes = filtered.sumOf { it.dataBytes },
            totalCacheBytes = filtered.sumOf { it.cacheBytes },
            searchQuery = controls.query,
            filterType = controls.filterType,
            sortOption = controls.sortOption,
            hasUsageStatsPermission = controls.hasUsageStats,
            privilegeMode = controls.privilegeMode,
            scanProgress = progress
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = AppsUiState(hasUsageStatsPermission = hasUsageStats.value)
    )

    fun refreshUsagePermission() {
        hasUsageStats.value = storageRepository.hasUsageStatsPermission()
    }

    fun tryGrantUsageAccessViaShell(context: Context, onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            val granted = storageRepository.tryGrantUsageAccessElevated()
            hasUsageStats.value = granted
            onResult(granted)
            if (granted) {
                CleanerForegroundService.startAppScan(context)
            }
        }
    }

    fun updateSearchQuery(query: String) {
        searchQuery.value = query
    }

    fun selectFilterType(type: AppFilterType) {
        filterType.value = type
    }

    fun selectSortOption(option: AppSortOption) {
        sortOption.value = option
    }

    fun startAppScan(context: Context) {
        CleanerForegroundService.startAppScan(context)
    }

    fun cancelScan(context: Context) {
        CleanerForegroundService.cancelScanTask(context)
    }

    private data class FilterControls(
        val query: String,
        val filterType: AppFilterType,
        val sortOption: AppSortOption,
        val hasUsageStats: Boolean,
        val privilegeMode: PrivilegeMode
    )
}
