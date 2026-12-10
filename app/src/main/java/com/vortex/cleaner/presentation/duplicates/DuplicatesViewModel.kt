package com.vortex.cleaner.presentation.duplicates

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vortex.cleaner.core.selection.AutoSelectScope
import com.vortex.cleaner.core.selection.DuplicateSelectionStrategy
import com.vortex.cleaner.core.service.CleanerForegroundService
import com.vortex.cleaner.core.service.CleanerTaskCoordinator
import com.vortex.cleaner.core.storage.MoveFilesConfig
import com.vortex.cleaner.core.storage.StorageVolumeInfo
import com.vortex.cleaner.core.util.ByteFormatter
import com.vortex.cleaner.data.local.entity.FileEntity
import com.vortex.cleaner.data.local.entity.MediaMetadata
import com.vortex.cleaner.data.local.entity.PrivilegeMode
import com.vortex.cleaner.domain.model.DuplicateGroup
import com.vortex.cleaner.domain.repository.StorageRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class DuplicatesUiState(
    val exactDuplicateGroups: List<DuplicateGroup> = emptyList(),
    val similarPhotoGroups: List<DuplicateGroup> = emptyList(),
    val autoDownloadFiles: List<FileEntity> = emptyList(),
    val mediaMetadataMap: Map<String, MediaMetadata> = emptyMap(),
    val activeStrategy: DuplicateSelectionStrategy = DuplicateSelectionStrategy.SMART_AUTO,
    val selectedCount: Int = 0,
    val selectedBytes: Long = 0L,
    val privilegeMode: PrivilegeMode = PrivilegeMode.STANDARD,
    val mountedVolumes: List<StorageVolumeInfo> = emptyList()
)

@HiltViewModel
class DuplicatesViewModel @Inject constructor(
    private val storageRepository: StorageRepository,
    private val taskCoordinator: CleanerTaskCoordinator
) : ViewModel() {

    private val _toastMessage = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val toastMessage = _toastMessage.asSharedFlow()

    private val _activeStrategy = MutableStateFlow(DuplicateSelectionStrategy.SMART_AUTO)
    private val mountedVolumesFlow = MutableStateFlow(storageRepository.getAllMountedVolumes())
    private val mediaMetadataFlow = storageRepository.observeAllMediaMetadata()

    private val groupedDataFlow = combine(
        storageRepository.observeConfirmedExactDuplicates(),
        storageRepository.observeSimilarMediaGroups(),
        storageRepository.observeAutoDownloadPatternFiles(),
        mediaMetadataFlow
    ) { exactFiles, similarFiles, autoFiles, metadataList ->
        val metadataMap = metadataList.associateBy { it.filePath }

        val exactGroups = exactFiles
            .groupBy { it.fullHash.orEmpty() }
            .filterKeys { it.isNotEmpty() }
            .values
            .filter { it.size > 1 }
            .map { groupFiles ->
                val keepPath = storageRepository.pickRecommendedKeepForExactGroup(groupFiles)
                val sorted = groupFiles.sortedByDescending { it.path == keepPath }
                val total = sorted.sumOf { it.fileSize }
                val keptSize = sorted.firstOrNull { it.path == keepPath }?.fileSize ?: sorted.first().fileSize
                DuplicateGroup(
                    groupId = sorted.first().fullHash.orEmpty(),
                    files = sorted,
                    recommendedKeepPath = keepPath,
                    totalBytes = total,
                    reclaimableBytes = (total - keptSize).coerceAtLeast(0L)
                )
            }
            .sortedByDescending { it.reclaimableBytes }

        val similarGroups = similarFiles
            .groupBy { it.similarGroupId.orEmpty() }
            .filterKeys { it.isNotEmpty() }
            .values
            .filter { it.size > 1 }
            .map { groupFiles ->
                val keepPath = storageRepository.pickRecommendedKeepForSimilarGroup(groupFiles, metadataMap)
                val sorted = groupFiles.sortedByDescending { it.path == keepPath }
                val total = sorted.sumOf { it.fileSize }
                val keptSize = sorted.firstOrNull { it.path == keepPath }?.fileSize ?: sorted.first().fileSize
                DuplicateGroup(
                    groupId = sorted.first().similarGroupId.orEmpty(),
                    files = sorted,
                    recommendedKeepPath = keepPath,
                    totalBytes = total,
                    reclaimableBytes = (total - keptSize).coerceAtLeast(0L)
                )
            }
            .sortedByDescending { it.reclaimableBytes }

        GroupedSnapshot(
            exactGroups = exactGroups,
            similarGroups = similarGroups,
            autoDownloadFiles = autoFiles,
            metadataMap = metadataMap
        )
    }

    val uiState: StateFlow<DuplicatesUiState> = combine(
        groupedDataFlow,
        storageRepository.observeMarkedForDeletionFiles(),
        storageRepository.privilegeMode,
        mountedVolumesFlow,
        _activeStrategy
    ) { grouped, markedFiles, mode, volumes, strategy ->
        DuplicatesUiState(
            exactDuplicateGroups = grouped.exactGroups,
            similarPhotoGroups = grouped.similarGroups,
            autoDownloadFiles = grouped.autoDownloadFiles,
            mediaMetadataMap = grouped.metadataMap,
            activeStrategy = strategy,
            selectedCount = markedFiles.size,
            selectedBytes = markedFiles.sumOf { it.fileSize },
            privilegeMode = mode,
            mountedVolumes = volumes
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = DuplicatesUiState()
    )

    fun refreshVolumes() {
        mountedVolumesFlow.value = storageRepository.getAllMountedVolumes()
    }

    fun runSmartAutoSelect(
        tabIndex: Int,
        strategy: DuplicateSelectionStrategy = DuplicateSelectionStrategy.SMART_AUTO
    ) {
        _activeStrategy.value = strategy
        val scope = when (tabIndex) {
            0 -> AutoSelectScope.EXACT_DUPLICATES
            1 -> AutoSelectScope.SIMILAR_PHOTOS
            2 -> AutoSelectScope.AUTO_DOWNLOAD_PATTERNS
            else -> AutoSelectScope.ALL_SMART
        }
        viewModelScope.launch {
            val result = storageRepository.runSmartAutoSelect(scope, strategy)
            if (result.markedCount > 0) {
                _toastMessage.tryEmit(
                    "Pilih ${strategy.shortLabel}: ${result.markedCount} berkas (${ByteFormatter.format(result.markedBytes)}) • ${strategy.keepDescription}"
                )
            } else {
                _toastMessage.tryEmit("Tidak ada berkas yang memenuhi kriteria pilih ${strategy.shortLabel}.")
            }
        }
    }

    fun clearAllSelections() {
        viewModelScope.launch {
            storageRepository.clearAllDeletionMarks()
            _toastMessage.tryEmit("Semua pilihan telah direset")
        }
    }

    fun toggleFileSelection(path: String, marked: Boolean) {
        viewModelScope.launch {
            storageRepository.toggleDeletionMark(path, marked)
        }
    }

    fun toggleWhitelist(path: String, whitelisted: Boolean) {
        viewModelScope.launch {
            storageRepository.toggleWhitelist(path, whitelisted)
        }
    }

    fun executeBulkDelete(context: Context) {
        CleanerForegroundService.startBulkDelete(context)
    }

    fun executeMoveFiles(context: Context, config: MoveFilesConfig) {
        CleanerForegroundService.startMoveFiles(context, taskCoordinator, config)
    }

    fun openFileExternal(context: Context, filePath: String, onError: (String) -> Unit) {
        viewModelScope.launch {
            storageRepository.openFileWithExternalApp(context, filePath)
                .onFailure { err ->
                    onError(err.localizedMessage ?: "Tidak ada aplikasi eksternal untuk membuka file ini.")
                }
        }
    }

    private data class GroupedSnapshot(
        val exactGroups: List<DuplicateGroup>,
        val similarGroups: List<DuplicateGroup>,
        val autoDownloadFiles: List<FileEntity>,
        val metadataMap: Map<String, MediaMetadata>
    )
}
