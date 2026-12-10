package com.vortex.cleaner.core.service

import com.vortex.cleaner.core.scanner.DeepScanConfig
import com.vortex.cleaner.core.scanner.ScanPhase
import com.vortex.cleaner.core.scanner.ScanProgress
import com.vortex.cleaner.core.storage.MoveFilesConfig
import com.vortex.cleaner.data.local.entity.StorageLocation
import com.vortex.cleaner.data.local.entity.WhitelistPathMatcher
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import javax.inject.Singleton

data class SelectedFolderTarget(
    val path: String,
    val name: String,
    val storageLocation: StorageLocation,
    val estimatedBytes: Long = 0L
)

enum class FileOperationType(val title: String) {
    NONE(""),
    DELETE("Menghapus File & Folder"),
    MOVE("Memindahkan File & Folder")
}

data class FileOperationProgress(
    val isRunning: Boolean = false,
    val type: FileOperationType = FileOperationType.NONE,
    val processedCount: Int = 0,
    val totalCount: Int = 0,
    val processedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val currentFileName: String = "",
    val progressFraction: Float = 0f,
    val statusMessage: String = ""
)

sealed interface CleanerTaskEvent {
    data class ScanCompleted(
        val totalFiles: Int,
        val duplicateFiles: Int,
        val similarFiles: Int,
        val durationMs: Long
    ) : CleanerTaskEvent

    data class AppScanCompleted(
        val totalApps: Int,
        val totalBytes: Long
    ) : CleanerTaskEvent

    data class CacheTrimCompleted(
        val success: Boolean,
        val detailMessage: String
    ) : CleanerTaskEvent

    data class BulkDeleteCompleted(
        val deletedCount: Int,
        val failedCount: Int,
        val freedBytes: Long
    ) : CleanerTaskEvent

    data class MoveFilesCompleted(
        val movedCount: Int,
        val failedCount: Int,
        val movedBytes: Long,
        val failureReason: String? = null
    ) : CleanerTaskEvent

    data class TaskCancelled(val message: String) : CleanerTaskEvent
    data class TaskFailed(val errorMessage: String) : CleanerTaskEvent
}

@Singleton
class CleanerTaskCoordinator @Inject constructor() {

    private val _progress = MutableStateFlow(ScanProgress())
    val progress: StateFlow<ScanProgress> = _progress.asStateFlow()

    // StateFlow terpisah agar proses Hapus / Pindah file tetap berjalan paralel saat Pindai aktif
    private val _fileOpProgress = MutableStateFlow(FileOperationProgress())
    val fileOpProgress: StateFlow<FileOperationProgress> = _fileOpProgress.asStateFlow()

    // Folder terpilih untuk dihapus dari Mode Penjelajah (WizTree)
    private val _selectedFolders = MutableStateFlow<Map<String, SelectedFolderTarget>>(emptyMap())
    val selectedFolders: StateFlow<Map<String, SelectedFolderTarget>> = _selectedFolders.asStateFlow()

    private val _events = MutableSharedFlow<CleanerTaskEvent>(extraBufferCapacity = 16)
    val events: SharedFlow<CleanerTaskEvent> = _events.asSharedFlow()

    private val pendingScanConfig = AtomicReference(DeepScanConfig())
    private val pendingMoveConfig = AtomicReference(MoveFilesConfig())

    fun setPendingScanConfig(config: DeepScanConfig) {
        pendingScanConfig.set(config)
    }

    fun getPendingScanConfig(): DeepScanConfig = pendingScanConfig.get()

    fun setPendingMoveConfig(config: MoveFilesConfig) {
        pendingMoveConfig.set(config)
    }

    fun getPendingMoveConfig(): MoveFilesConfig = pendingMoveConfig.get()

    fun toggleSelectedFolder(target: SelectedFolderTarget, selected: Boolean) {
        val normPath = WhitelistPathMatcher.normalize(target.path)
        _selectedFolders.update { current ->
            val next = LinkedHashMap(current)
            if (selected) {
                next[normPath] = target.copy(path = normPath)
            } else {
                next.remove(normPath)
            }
            next
        }
    }

    fun setFoldersSelected(targets: List<SelectedFolderTarget>, selected: Boolean) {
        if (targets.isEmpty()) return
        _selectedFolders.update { current ->
            val next = LinkedHashMap(current)
            targets.forEach { target ->
                val normPath = WhitelistPathMatcher.normalize(target.path)
                if (selected) {
                    next[normPath] = target.copy(path = normPath)
                } else {
                    next.remove(normPath)
                }
            }
            next
        }
    }

    fun removeSelectedFoldersUnderPrefix(folderPath: String) {
        val norm = WhitelistPathMatcher.normalize(folderPath)
        _selectedFolders.update { current ->
            current.filterKeys { key -> key != norm && !key.startsWith("$norm/") }
        }
    }

    fun getSelectedFoldersSnapshot(): List<SelectedFolderTarget> = _selectedFolders.value.values.toList()

    fun clearSelectedFolders() {
        _selectedFolders.value = emptyMap()
    }

    fun updateProgress(newProgress: ScanProgress) {
        _progress.value = newProgress
    }

    fun updateFileOpProgress(newProgress: FileOperationProgress) {
        _fileOpProgress.value = newProgress
    }

    fun emitEvent(event: CleanerTaskEvent) {
        _events.tryEmit(event)
    }

    fun resetToIdle() {
        _progress.value = ScanProgress(phase = ScanPhase.IDLE, isRunning = false)
    }
}
