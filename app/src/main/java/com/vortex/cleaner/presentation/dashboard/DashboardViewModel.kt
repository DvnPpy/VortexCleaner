package com.vortex.cleaner.presentation.dashboard

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vortex.cleaner.core.scanner.DeepScanConfig
import com.vortex.cleaner.core.scanner.ScanProgress
import com.vortex.cleaner.core.scanner.StorageScanScope
import com.vortex.cleaner.core.service.CleanerForegroundService
import com.vortex.cleaner.core.service.CleanerTaskCoordinator
import com.vortex.cleaner.core.storage.StorageVolumeInfo
import com.vortex.cleaner.data.local.entity.CategorySummaryProjection
import com.vortex.cleaner.data.local.entity.PrivilegeMode
import com.vortex.cleaner.data.local.entity.ScanSummary
import com.vortex.cleaner.data.local.entity.StorageLocation
import com.vortex.cleaner.domain.model.DeviceStorageInfo
import com.vortex.cleaner.domain.repository.StorageRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class DashboardCategoryScopeMode(val shortLabel: String) {
    FOLLOW_LAST_SCAN("Pindai Terakhir"),
    MIXED("Campuran"),
    INTERNAL("Internal"),
    EXTERNAL_SD("SD Card")
}

data class QuickInsightsStats(
    val exactDuplicateCount: Int = 0,
    val exactDuplicateReclaimableBytes: Long = 0L,
    val similarPhotoCount: Int = 0,
    val similarPhotoReclaimableBytes: Long = 0L,
    val largeFilesCount: Int = 0,
    val largeFilesBytes: Long = 0L,
    val autoDownloadCount: Int = 0,
    val autoDownloadBytes: Long = 0L
)

data class DashboardUiState(
    val storageInfo: DeviceStorageInfo = DeviceStorageInfo(),
    val mountedVolumes: List<StorageVolumeInfo> = emptyList(),
    val hasExternalSd: Boolean = false,
    val privilegeMode: PrivilegeMode = PrivilegeMode.STANDARD,
    val allFilesGranted: Boolean = false,
    val shizukuBinderReady: Boolean = false,
    val shizukuPermissionGranted: Boolean = false,
    val scanProgress: ScanProgress = ScanProgress(),
    val categoryScopeMode: DashboardCategoryScopeMode = DashboardCategoryScopeMode.FOLLOW_LAST_SCAN,
    val lastScanScope: StorageScanScope = StorageScanScope.MIXED,
    val effectiveCategoryScope: StorageScanScope = StorageScanScope.MIXED,
    val categorySummaries: List<CategorySummaryProjection> = emptyList(),
    val categorySectionTotalBytes: Long = 0L,
    val totalIndexedBytes: Long = 0L,
    val totalIndexedFiles: Int = 0,
    val insights: QuickInsightsStats = QuickInsightsStats(),
    val latestScanSummary: ScanSummary? = null
)

@HiltViewModel
class DashboardViewModel @Inject constructor(
    private val storageRepository: StorageRepository,
    private val taskCoordinator: CleanerTaskCoordinator
) : ViewModel() {

    private val storageInfoState = MutableStateFlow(storageRepository.getDeviceStorageInfo())
    private val mountedVolumesState = MutableStateFlow(storageRepository.getAllMountedVolumes())
    private val allFilesGrantedState = MutableStateFlow(storageRepository.isAllFilesAccessGranted())
    private val categoryScopeModeState = MutableStateFlow(DashboardCategoryScopeMode.FOLLOW_LAST_SCAN)

    private val effectiveScopeFlow = combine(
        categoryScopeModeState,
        storageRepository.lastScanScope
    ) { mode, lastScope ->
        val resolved = when (mode) {
            DashboardCategoryScopeMode.FOLLOW_LAST_SCAN -> lastScope
            DashboardCategoryScopeMode.MIXED -> StorageScanScope.MIXED
            DashboardCategoryScopeMode.INTERNAL -> StorageScanScope.INTERNAL
            DashboardCategoryScopeMode.EXTERNAL_SD -> StorageScanScope.EXTERNAL_SD
        }
        ScopeResolution(mode = mode, lastScanScope = lastScope, effectiveScope = resolved)
    }.distinctUntilChanged()

    private val scopedCategorySummariesFlow = effectiveScopeFlow.flatMapLatest { scopeInfo ->
        val locationFilter: StorageLocation? = when (scopeInfo.effectiveScope) {
            StorageScanScope.MIXED -> null
            StorageScanScope.INTERNAL -> StorageLocation.INTERNAL
            StorageScanScope.EXTERNAL_SD -> StorageLocation.EXTERNAL_SD
        }
        storageRepository.observeCategorySummariesByStorage(locationFilter)
    }

    private val insightsFlow = combine(
        storageRepository.observeConfirmedExactDuplicates(),
        storageRepository.observeSimilarMediaGroups(),
        storageRepository.observeLargestFiles(),
        storageRepository.observeAutoDownloadPatternFiles()
    ) { duplicates, similar, largeFiles, autoDownloads ->
        val dupReclaimable = duplicates
            .groupBy { it.fullHash.orEmpty() }
            .filterKeys { it.isNotEmpty() }
            .values
            .sumOf { group ->
                if (group.size > 1) group.sumOf { it.fileSize } - group.first().fileSize else 0L
            }

        val simReclaimable = similar
            .groupBy { it.similarGroupId.orEmpty() }
            .filterKeys { it.isNotEmpty() }
            .values
            .sumOf { group ->
                if (group.size > 1) {
                    val largest = group.maxOfOrNull { it.fileSize } ?: 0L
                    (group.sumOf { it.fileSize } - largest).coerceAtLeast(0L)
                } else 0L
            }

        QuickInsightsStats(
            exactDuplicateCount = duplicates.size,
            exactDuplicateReclaimableBytes = dupReclaimable,
            similarPhotoCount = similar.size,
            similarPhotoReclaimableBytes = simReclaimable,
            largeFilesCount = largeFiles.size,
            largeFilesBytes = largeFiles.sumOf { it.fileSize },
            autoDownloadCount = autoDownloads.size,
            autoDownloadBytes = autoDownloads.sumOf { it.fileSize }
        )
    }

    private val storageBundleFlow = combine(
        storageInfoState,
        mountedVolumesState
    ) { info, volumes ->
        info to volumes
    }

    private val privilegeFlow = combine(
        storageRepository.privilegeMode,
        allFilesGrantedState,
        storageRepository.shizukuBinderReady,
        storageRepository.shizukuPermissionGranted
    ) { mode, allFiles, binderReady, shizukuGranted ->
        PrivilegeSnapshot(mode, allFiles, binderReady, shizukuGranted)
    }

    private val indexFlow = combine(
        effectiveScopeFlow,
        scopedCategorySummariesFlow,
        storageRepository.observeTotalIndexedBytes(),
        storageRepository.observeTotalIndexedFileCount(),
        storageRepository.observeLatestScanSummary()
    ) { scopeInfo, categories, totalBytes, totalFiles, latestSummary ->
        IndexSnapshot(
            scopeInfo = scopeInfo,
            categories = categories,
            totalBytes = totalBytes,
            totalFiles = totalFiles,
            latestSummary = latestSummary
        )
    }

    val uiState: StateFlow<DashboardUiState> = combine(
        storageBundleFlow,
        privilegeFlow,
        taskCoordinator.progress,
        indexFlow,
        insightsFlow
    ) { (storage, volumes), privilege, progress, index, insights ->
        val categoryBytes = index.categories.sumOf { it.totalBytes }
        DashboardUiState(
            storageInfo = storage,
            mountedVolumes = volumes,
            hasExternalSd = volumes.any { it.location == StorageLocation.EXTERNAL_SD },
            privilegeMode = privilege.mode,
            allFilesGranted = privilege.allFilesGranted,
            shizukuBinderReady = privilege.shizukuBinderReady,
            shizukuPermissionGranted = privilege.shizukuGranted,
            scanProgress = progress,
            categoryScopeMode = index.scopeInfo.mode,
            lastScanScope = index.scopeInfo.lastScanScope,
            effectiveCategoryScope = index.scopeInfo.effectiveScope,
            categorySummaries = index.categories,
            categorySectionTotalBytes = categoryBytes,
            totalIndexedBytes = index.totalBytes,
            totalIndexedFiles = index.totalFiles,
            insights = insights,
            latestScanSummary = index.latestSummary
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = DashboardUiState(
            storageInfo = storageInfoState.value,
            mountedVolumes = mountedVolumesState.value,
            hasExternalSd = storageRepository.hasExternalSdCard(),
            allFilesGranted = allFilesGrantedState.value,
            lastScanScope = storageRepository.lastScanScope.value,
            effectiveCategoryScope = storageRepository.lastScanScope.value
        )
    )

    init {
        refreshSystemState()
    }

    fun selectCategoryScopeMode(mode: DashboardCategoryScopeMode) {
        categoryScopeModeState.value = mode
    }

    fun refreshSystemState() {
        storageInfoState.value = storageRepository.getDeviceStorageInfo()
        mountedVolumesState.value = storageRepository.getAllMountedVolumes()
        allFilesGrantedState.value = storageRepository.isAllFilesAccessGranted()
        viewModelScope.launch {
            storageRepository.refreshPrivilegeMode()
        }
    }

    fun requestShizukuPermission(): Boolean {
        return storageRepository.requestShizukuPermission()
    }

    fun startDeepScanWithConfig(context: Context, config: DeepScanConfig) {
        CleanerForegroundService.startFullScan(context, taskCoordinator, config)
    }

    fun startQuickCacheTrim(context: Context) {
        CleanerForegroundService.startCacheTrim(context)
    }

    fun cancelScanTask(context: Context) {
        CleanerForegroundService.cancelScanTask(context)
    }

    private data class ScopeResolution(
        val mode: DashboardCategoryScopeMode,
        val lastScanScope: StorageScanScope,
        val effectiveScope: StorageScanScope
    )

    private data class PrivilegeSnapshot(
        val mode: PrivilegeMode,
        val allFilesGranted: Boolean,
        val shizukuBinderReady: Boolean,
        val shizukuGranted: Boolean
    )

    private data class IndexSnapshot(
        val scopeInfo: ScopeResolution,
        val categories: List<CategorySummaryProjection>,
        val totalBytes: Long,
        val totalFiles: Int,
        val latestSummary: ScanSummary?
    )
}
