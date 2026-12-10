package com.vortex.cleaner.presentation.dashboard

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vortex.cleaner.core.scanner.DeepScanConfig
import com.vortex.cleaner.core.scanner.ScanProgress
import com.vortex.cleaner.core.service.CleanerForegroundService
import com.vortex.cleaner.core.service.CleanerTaskCoordinator
import com.vortex.cleaner.core.storage.StorageVolumeInfo
import com.vortex.cleaner.data.local.entity.CategorySummaryProjection
import com.vortex.cleaner.data.local.entity.PrivilegeMode
import com.vortex.cleaner.data.local.entity.ScanSummary
import com.vortex.cleaner.domain.model.DeviceStorageInfo
import com.vortex.cleaner.domain.repository.StorageRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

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
    val categorySummaries: List<CategorySummaryProjection> = emptyList(),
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
        storageRepository.observeCategorySummaries(),
        storageRepository.observeTotalIndexedBytes(),
        storageRepository.observeTotalIndexedFileCount(),
        storageRepository.observeLatestScanSummary()
    ) { categories, totalBytes, totalFiles, latestSummary ->
        IndexSnapshot(categories, totalBytes, totalFiles, latestSummary)
    }

    val uiState: StateFlow<DashboardUiState> = combine(
        storageBundleFlow,
        privilegeFlow,
        taskCoordinator.progress,
        indexFlow,
        insightsFlow
    ) { (storage, volumes), privilege, progress, index, insights ->
        DashboardUiState(
            storageInfo = storage,
            mountedVolumes = volumes,
            hasExternalSd = volumes.any { it.location.name == "EXTERNAL_SD" },
            privilegeMode = privilege.mode,
            allFilesGranted = privilege.allFilesGranted,
            shizukuBinderReady = privilege.shizukuBinderReady,
            shizukuPermissionGranted = privilege.shizukuGranted,
            scanProgress = progress,
            categorySummaries = index.categories,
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
            allFilesGranted = allFilesGrantedState.value
        )
    )

    init {
        refreshSystemState()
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

    private data class PrivilegeSnapshot(
        val mode: PrivilegeMode,
        val allFilesGranted: Boolean,
        val shizukuBinderReady: Boolean,
        val shizukuGranted: Boolean
    )

    private data class IndexSnapshot(
        val categories: List<CategorySummaryProjection>,
        val totalBytes: Long,
        val totalFiles: Int,
        val latestSummary: ScanSummary?
    )
}
