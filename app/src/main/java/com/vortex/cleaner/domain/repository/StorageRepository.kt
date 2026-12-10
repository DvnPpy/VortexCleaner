package com.vortex.cleaner.domain.repository

import com.vortex.cleaner.core.scanner.AppScanResult
import com.vortex.cleaner.core.scanner.DeepScanConfig
import com.vortex.cleaner.core.scanner.ScanProgress
import com.vortex.cleaner.core.selection.AutoSelectScope
import com.vortex.cleaner.core.selection.DuplicateSelectionStrategy
import com.vortex.cleaner.core.selection.SmartSelectionResult
import com.vortex.cleaner.core.shell.ShellExecutionResult
import com.vortex.cleaner.core.storage.MoveFilesConfig
import com.vortex.cleaner.core.storage.MoveFilesResult
import com.vortex.cleaner.core.storage.StorageVolumeInfo
import com.vortex.cleaner.data.local.entity.AppStorageEntity
import com.vortex.cleaner.data.local.entity.CategorySummaryProjection
import com.vortex.cleaner.data.local.entity.FileCategory
import com.vortex.cleaner.data.local.entity.FileEntity
import com.vortex.cleaner.data.local.entity.MediaMetadata
import com.vortex.cleaner.data.local.entity.PrivilegeMode
import com.vortex.cleaner.data.local.entity.ScanSummary
import com.vortex.cleaner.data.local.entity.StorageLocation
import com.vortex.cleaner.core.service.SelectedFolderTarget
import com.vortex.cleaner.data.local.entity.WhitelistedFolderEntity
import com.vortex.cleaner.data.local.entity.YearMonthSummaryProjection
import com.vortex.cleaner.domain.model.DeleteResult
import com.vortex.cleaner.domain.model.DeviceStorageInfo
import com.vortex.cleaner.domain.model.ExplorerFilter
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

import com.vortex.cleaner.core.scanner.StorageScanScope

interface StorageRepository {

    val privilegeMode: StateFlow<PrivilegeMode>
    val shizukuBinderReady: StateFlow<Boolean>
    val shizukuPermissionGranted: StateFlow<Boolean>
    val lastScanScope: StateFlow<StorageScanScope>

    fun getDeviceStorageInfo(): DeviceStorageInfo
    fun getAllMountedVolumes(): List<StorageVolumeInfo>
    fun hasExternalSdCard(): Boolean

    fun isAllFilesAccessGranted(): Boolean
    fun hasUsageStatsPermission(): Boolean
    suspend fun tryGrantUsageAccessElevated(): Boolean
    fun isRootAvailableCached(): Boolean
    fun isShizukuBinderAlive(): Boolean
    fun requestShizukuPermission(): Boolean
    suspend fun refreshPrivilegeMode(): PrivilegeMode

    suspend fun runFullDeepScan(
        config: DeepScanConfig = DeepScanConfig(),
        onProgress: (ScanProgress) -> Unit = {}
    ): ScanSummary

    suspend fun scanInstalledApps(onProgress: (ScanProgress) -> Unit = {}): AppScanResult

    suspend fun executeQuickCacheTrim(): ShellExecutionResult

    suspend fun deleteMarkedFiles(
        onProgress: (processedCount: Int, totalCount: Int, freedBytes: Long, totalBytes: Long, currentFileName: String) -> Unit = { _, _, _, _, _ -> }
    ): DeleteResult

    suspend fun deleteMarkedFilesAndFolders(
        selectedFolders: List<SelectedFolderTarget>,
        onProgress: (processedCount: Int, totalCount: Int, freedBytes: Long, totalBytes: Long, currentItemName: String) -> Unit = { _, _, _, _, _ -> }
    ): DeleteResult

    suspend fun deleteSpecificFiles(
        files: List<FileEntity>,
        onProgress: (processedCount: Int, totalCount: Int, freedBytes: Long, totalBytes: Long, currentFileName: String) -> Unit = { _, _, _, _, _ -> }
    ): DeleteResult

    suspend fun moveMarkedFiles(
        config: MoveFilesConfig,
        onProgress: (processedCount: Int, totalCount: Int, movedBytes: Long, totalBytes: Long, currentFileName: String) -> Unit = { _, _, _, _, _ -> }
    ): MoveFilesResult

    suspend fun moveMarkedFilesAndFolders(
        selectedFolders: List<SelectedFolderTarget>,
        config: MoveFilesConfig,
        onProgress: (processedCount: Int, totalCount: Int, movedBytes: Long, totalBytes: Long, currentFileName: String) -> Unit = { _, _, _, _, _ -> }
    ): MoveFilesResult

    suspend fun openFileWithExternalApp(
        context: android.content.Context,
        filePath: String
    ): Result<Unit>

    suspend fun runSmartAutoSelect(
        scope: AutoSelectScope,
        strategy: DuplicateSelectionStrategy = DuplicateSelectionStrategy.SMART_AUTO
    ): SmartSelectionResult

    suspend fun toggleDeletionMark(path: String, marked: Boolean)
    suspend fun ensureFileIndexedAndToggleSelection(file: FileEntity, marked: Boolean)
    suspend fun ensureFilesIndexedAndBulkMark(files: List<FileEntity>, marked: Boolean)
    suspend fun ensureFileIndexedAndToggleWhitelist(file: FileEntity, whitelisted: Boolean)
    suspend fun bulkSetDeletionMarks(paths: List<String>, marked: Boolean)
    suspend fun clearAllDeletionMarks()
    suspend fun toggleWhitelist(path: String, whitelisted: Boolean)

    suspend fun lockFolderWhitelist(folderPath: String, folderName: String, storageLocation: StorageLocation)
    suspend fun unlockFolderWhitelist(folderPath: String)
    fun observeWhitelistedFolders(): Flow<List<WhitelistedFolderEntity>>

    fun observeCategorySummaries(): Flow<List<CategorySummaryProjection>>
    fun observeCategorySummariesByStorage(
        storageLocation: StorageLocation? = null
    ): Flow<List<CategorySummaryProjection>>
    fun observeYearMonthSummaries(
        category: FileCategory?,
        storageLocation: StorageLocation? = null
    ): Flow<List<YearMonthSummaryProjection>>
    fun observeFilteredFiles(filter: ExplorerFilter): Flow<List<FileEntity>>
    fun observeLargestFiles(thresholdBytes: Long = 10L * 1024L * 1024L, limit: Int = 500): Flow<List<FileEntity>>
    fun observeConfirmedExactDuplicates(): Flow<List<FileEntity>>
    fun observeSimilarMediaGroups(): Flow<List<FileEntity>>
    fun observeAutoDownloadPatternFiles(): Flow<List<FileEntity>>
    fun observeMarkedForDeletionFiles(): Flow<List<FileEntity>>
    fun observeWhitelistedFiles(): Flow<List<FileEntity>>
    fun observeAllMediaMetadata(): Flow<List<MediaMetadata>>
    fun observeTotalIndexedBytes(): Flow<Long>
    fun observeTotalIndexedFileCount(): Flow<Int>
    fun observeLatestScanSummary(): Flow<ScanSummary?>
    fun observeScanHistory(): Flow<List<ScanSummary>>
    fun observeInstalledApps(): Flow<List<AppStorageEntity>>

    fun pickRecommendedKeepForExactGroup(files: List<FileEntity>): String
    fun pickRecommendedKeepForSimilarGroup(
        files: List<FileEntity>,
        metadataMap: Map<String, MediaMetadata>
    ): String
}
