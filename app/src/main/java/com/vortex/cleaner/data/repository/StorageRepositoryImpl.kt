package com.vortex.cleaner.data.repository

import android.content.Context
import android.os.Environment
import android.os.StatFs
import com.vortex.cleaner.core.di.IoDispatcher
import com.vortex.cleaner.core.hash.DuplicateHashEngine
import com.vortex.cleaner.core.hash.PerceptualHashEngine
import com.vortex.cleaner.core.scanner.AppScanResult
import com.vortex.cleaner.core.scanner.AppScannerEngine
import com.vortex.cleaner.core.scanner.DeepScanConfig
import com.vortex.cleaner.core.scanner.FileScannerEngine
import com.vortex.cleaner.core.scanner.ScanPhase
import com.vortex.cleaner.core.scanner.ScanProgress
import com.vortex.cleaner.core.scanner.StorageScanScope
import com.vortex.cleaner.core.selection.AutoSelectScope
import com.vortex.cleaner.core.selection.DuplicateSelectionStrategy
import com.vortex.cleaner.core.selection.SmartAutoSelectEngine
import com.vortex.cleaner.core.selection.SmartSelectionResult
import com.vortex.cleaner.core.service.CleanerTaskCoordinator
import com.vortex.cleaner.core.service.SelectedFolderTarget
import com.vortex.cleaner.core.shell.ElevatedShellExecutor
import com.vortex.cleaner.core.shell.ShellExecutionResult
import com.vortex.cleaner.core.storage.DirectoryBrowserEngine
import com.vortex.cleaner.core.storage.FileMoveEngine
import com.vortex.cleaner.core.storage.MoveFilesConfig
import com.vortex.cleaner.core.storage.MoveFilesResult
import com.vortex.cleaner.core.storage.StorageVolumeHelper
import com.vortex.cleaner.core.storage.StorageVolumeInfo
import com.vortex.cleaner.data.local.dao.AppStorageDao
import com.vortex.cleaner.data.local.dao.FileDao
import com.vortex.cleaner.data.local.dao.WhitelistedFolderDao
import com.vortex.cleaner.data.local.entity.AppStorageEntity
import com.vortex.cleaner.data.local.entity.CategorySummaryProjection
import com.vortex.cleaner.data.local.entity.FileCategory
import com.vortex.cleaner.data.local.entity.FileEntity
import com.vortex.cleaner.data.local.entity.MediaMetadata
import com.vortex.cleaner.data.local.entity.PrivilegeMode
import com.vortex.cleaner.data.local.entity.ScanSummary
import com.vortex.cleaner.data.local.entity.StorageLocation
import com.vortex.cleaner.data.local.entity.WhitelistPathMatcher
import com.vortex.cleaner.data.local.entity.WhitelistedFolderEntity
import com.vortex.cleaner.data.local.entity.YearMonthSummaryProjection
import com.vortex.cleaner.domain.model.DeleteResult
import com.vortex.cleaner.domain.model.DeviceStorageInfo
import com.vortex.cleaner.domain.model.ExplorerFilter
import com.vortex.cleaner.domain.repository.StorageRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class StorageRepositoryImpl @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val fileDao: FileDao,
    private val appStorageDao: AppStorageDao,
    private val whitelistedFolderDao: WhitelistedFolderDao,
    private val taskCoordinator: CleanerTaskCoordinator,
    private val elevatedShellExecutor: ElevatedShellExecutor,
    private val storageVolumeHelper: StorageVolumeHelper,
    private val directoryBrowserEngine: DirectoryBrowserEngine,
    private val fileScannerEngine: FileScannerEngine,
    private val appScannerEngine: AppScannerEngine,
    private val fileMoveEngine: FileMoveEngine,
    private val duplicateHashEngine: DuplicateHashEngine,
    private val perceptualHashEngine: PerceptualHashEngine,
    private val smartAutoSelectEngine: SmartAutoSelectEngine,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher
) : StorageRepository {

    companion object {
        private const val PREFS_NAME = "vortex_cleaner_prefs"
        private const val KEY_LAST_SCAN_SCOPE = "last_scan_scope"
        private const val MAX_SCAN_HISTORY_ITEMS = 20
    }

    private val prefs by lazy {
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    private val _lastScanScope = MutableStateFlow(loadSavedLastScanScope())
    override val lastScanScope: StateFlow<StorageScanScope> = _lastScanScope.asStateFlow()

    override val privilegeMode: StateFlow<PrivilegeMode> = elevatedShellExecutor.privilegeMode
    override val shizukuBinderReady: StateFlow<Boolean> = elevatedShellExecutor.shizukuBinderReady
    override val shizukuPermissionGranted: StateFlow<Boolean> = elevatedShellExecutor.shizukuPermissionGranted

    private fun loadSavedLastScanScope(): StorageScanScope {
        val raw = runCatching { prefs.getString(KEY_LAST_SCAN_SCOPE, null) }.getOrNull()
        return raw?.let { name -> runCatching { StorageScanScope.valueOf(name) }.getOrNull() }
            ?: StorageScanScope.MIXED
    }

    private fun saveLastScanScope(scope: StorageScanScope) {
        _lastScanScope.value = scope
        runCatching { prefs.edit().putString(KEY_LAST_SCAN_SCOPE, scope.name).apply() }
    }

    override fun getDeviceStorageInfo(): DeviceStorageInfo {
        return runCatching {
            val path = Environment.getDataDirectory().path
            val stat = StatFs(path)
            val total = stat.totalBytes
            val available = stat.availableBytes
            val used = (total - available).coerceAtLeast(0L)
            DeviceStorageInfo(
                totalBytes = total,
                availableBytes = available,
                usedBytes = used
            )
        }.getOrElse {
            DeviceStorageInfo()
        }
    }

    override fun getAllMountedVolumes(): List<StorageVolumeInfo> =
        storageVolumeHelper.getAllMountedVolumes()

    override fun hasExternalSdCard(): Boolean = storageVolumeHelper.hasExternalSdCard()

    override fun isAllFilesAccessGranted(): Boolean = elevatedShellExecutor.isAllFilesAccessGranted()

    override fun hasUsageStatsPermission(): Boolean = appScannerEngine.hasUsageStatsPermission()

    override suspend fun tryGrantUsageAccessElevated(): Boolean {
        elevatedShellExecutor.grantUsageAccessViaShell()
        return appScannerEngine.hasUsageStatsPermission()
    }

    override fun isRootAvailableCached(): Boolean = elevatedShellExecutor.isRootAvailableCached()

    override fun isShizukuBinderAlive(): Boolean = elevatedShellExecutor.isShizukuBinderAlive()

    override fun requestShizukuPermission(): Boolean = elevatedShellExecutor.requestShizukuPermission()

    override suspend fun refreshPrivilegeMode(): PrivilegeMode =
        elevatedShellExecutor.detectAndRefreshPrivilegeMode()

    override suspend fun runFullDeepScan(
        config: DeepScanConfig,
        onProgress: (ScanProgress) -> Unit
    ): ScanSummary = withContext(ioDispatcher) {
        val totalStartMs = System.currentTimeMillis()
        val activeMode = elevatedShellExecutor.detectAndRefreshPrivilegeMode()
        saveLastScanScope(config.storageScope)

        // Step 1: Index storage & (opsional) metadata media
        var totalFiles = 0
        var totalBytes = 0L
        if (config.scanFiles) {
            val indexResult = fileScannerEngine.scanStorage(config, onProgress)
            totalFiles = indexResult.totalFiles
            totalBytes = indexResult.totalBytes
            ensureActive()
        }

        // Step 2: Deteksi Duplikat Persis (opsional via checklist)
        var dupFilesCount = 0
        var dupReclaimable = 0L
        if (config.detectExactDuplicates) {
            val dupResult = duplicateHashEngine.detectExactDuplicates(
                totalScannedBytes = totalBytes,
                onProgress = onProgress
            )
            dupFilesCount = dupResult.exactDuplicateFilesCount
            dupReclaimable = dupResult.reclaimableBytes
            ensureActive()
        }

        // Step 3: Deteksi Foto Serupa 2D DCT pHash (opsional via checklist)
        var simFilesCount = 0
        var simReclaimable = 0L
        if (config.detectSimilarPhotos) {
            val simResult = perceptualHashEngine.detectSimilarPhotos(
                totalScannedBytes = totalBytes,
                onProgress = onProgress
            )
            simFilesCount = simResult.similarFilesCount
            simReclaimable = simResult.reclaimableBytes
            ensureActive()
        }

        // Step 4: Pindai Penggunaan Aplikasi (opsional via checklist)
        if (config.scanInstalledApps) {
            appScannerEngine.scanInstalledApps(onProgress)
            ensureActive()
        }

        // Step 5: Simpan Ringkasan ke Database
        onProgress(
            ScanProgress(
                phase = ScanPhase.SAVING_SUMMARY,
                message = "Menyimpan ringkasan pemindaian...",
                processedFiles = totalFiles,
                totalFiles = totalFiles,
                scannedBytes = totalBytes,
                progressFraction = 0.98f,
                isRunning = true,
                isIndeterminate = false
            )
        )

        val categoryBreakdown = fileDao.getCategorySummariesSnapshot()
            .associate { it.category to it.totalBytes }
        val cacheAndJunkBytes = (categoryBreakdown[FileCategory.CACHE] ?: 0L) +
            (categoryBreakdown[FileCategory.LOGS] ?: 0L)
        val autoDownloadBytes = fileDao.getAutoDownloadFilesSnapshot().sumOf { it.fileSize }

        val finalTotalBytes = if (totalBytes > 0L) totalBytes else categoryBreakdown.values.sum()
        val summary = ScanSummary(
            scanTimestamp = System.currentTimeMillis(),
            scanDurationMs = System.currentTimeMillis() - totalStartMs,
            privilegeMode = activeMode,
            totalFilesScanned = totalFiles,
            totalScannedBytes = finalTotalBytes,
            exactDuplicateFilesCount = dupFilesCount,
            exactDuplicateReclaimableBytes = dupReclaimable,
            similarMediaFilesCount = simFilesCount,
            similarMediaReclaimableBytes = simReclaimable,
            cacheAndJunkBytes = cacheAndJunkBytes,
            autoDownloadDuplicateBytes = autoDownloadBytes,
            categorySizeBreakdown = categoryBreakdown
        )

        val insertedId = fileDao.insertScanSummary(summary)
        fileDao.pruneOldScanSummaries(MAX_SCAN_HISTORY_ITEMS)
        summary.copy(scanId = insertedId)
    }

    override suspend fun scanInstalledApps(onProgress: (ScanProgress) -> Unit): AppScanResult {
        return appScannerEngine.scanInstalledApps(onProgress)
    }

    override suspend fun executeQuickCacheTrim(): ShellExecutionResult {
        return elevatedShellExecutor.executeSystemAndAppCacheTrim()
    }

    override suspend fun deleteMarkedFiles(
        onProgress: (processedCount: Int, totalCount: Int, freedBytes: Long, totalBytes: Long, currentFileName: String) -> Unit
    ): DeleteResult = withContext(ioDispatcher) {
        val markedFiles = fileDao.getMarkedForDeletionFilesSnapshot()
        deleteSpecificFiles(markedFiles, onProgress)
    }

    override suspend fun deleteMarkedFilesAndFolders(
        selectedFolders: List<SelectedFolderTarget>,
        onProgress: (processedCount: Int, totalCount: Int, freedBytes: Long, totalBytes: Long, currentItemName: String) -> Unit
    ): DeleteResult = withContext(ioDispatcher) {
        val activeMode = elevatedShellExecutor.detectAndRefreshPrivilegeMode()
        val whitelistedFolderPaths = whitelistedFolderDao.getAllPathsSnapshot()
        val whitelistedFilePaths = fileDao.getWhitelistedPaths().toHashSet()

        // 1. Saring folder terpilih: tolak folder yang terkunci/berada dalam folder terkunci & deduplikasi subfolder bertingkat
        val safeFoldersSorted = selectedFolders
            .map { it.copy(path = WhitelistPathMatcher.normalize(it.path)) }
            .distinctBy { it.path }
            .filterNot { WhitelistPathMatcher.isPathProtectedByFolder(it.path, whitelistedFolderPaths) }
            .sortedBy { it.path.length }

        val topLevelFolders = mutableListOf<SelectedFolderTarget>()
        for (folder in safeFoldersSorted) {
            val coveredByParent = topLevelFolders.any { parent ->
                folder.path == parent.path || folder.path.startsWith("${parent.path}/")
            }
            if (!coveredByParent) {
                topLevelFolders.add(folder)
            }
        }

        // 2. Saring file terpilih: tolak file terkunci, file di dalam folder terkunci, & file yg sudah tercakup oleh folder terpilih
        val markedFiles = fileDao.getMarkedForDeletionFilesSnapshot()
            .filterNot { file ->
                file.isWhitelisted ||
                    WhitelistPathMatcher.isPathProtectedByFolder(file.path, whitelistedFolderPaths) ||
                    topLevelFolders.any { folder ->
                        val normFile = WhitelistPathMatcher.normalize(file.path)
                        normFile == folder.path || normFile.startsWith("${folder.path}/")
                    }
            }

        val totalUnits = markedFiles.size + topLevelFolders.size
        if (totalUnits == 0) {
            taskCoordinator.clearSelectedFolders()
            return@withContext DeleteResult(0, 0, 0L, activeMode)
        }

        val estimatedTotalBytes = markedFiles.sumOf { it.fileSize } +
            topLevelFolders.sumOf { it.estimatedBytes.coerceAtLeast(0L) }

        var processedUnits = 0
        var deletedCount = 0
        var failedCount = 0
        var freedBytes = 0L

        val firstLabel = topLevelFolders.firstOrNull()?.let { "Folder: ${it.name}" }
            ?: markedFiles.first().name
        onProgress(0, totalUnits, 0L, estimatedTotalBytes, firstLabel)

        // 3. Hapus file individual terlebih dahulu
        val chunkSize = if (activeMode == PrivilegeMode.STANDARD) 1 else 6
        markedFiles.chunked(chunkSize).forEach { chunk ->
            ensureActive()
            val sizeByPath = chunk.associate { it.path to it.fileSize }
            val batchResult = elevatedShellExecutor.executeDirectDeleteDetailed(chunk.map { it.path })

            val deletedPaths = batchResult.deletedPaths
            val batchFreed = deletedPaths.sumOf { sizeByPath[it] ?: 0L }

            if (deletedPaths.isNotEmpty()) {
                fileScannerEngine.notifyFilesDeletedDuringScan(deletedPaths)
                fileDao.removeDeletedFiles(deletedPaths)
            }

            processedUnits += chunk.size
            deletedCount += deletedPaths.size
            failedCount += batchResult.failedPaths.size
            freedBytes += batchFreed

            onProgress(
                processedUnits.coerceAtMost(totalUnits),
                totalUnits,
                freedBytes,
                maxOf(estimatedTotalBytes, freedBytes),
                chunk.last().name
            )
        }

        // 4. Hapus folder terpilih dengan perlindungan mutlak bagi subfolder/file Whitelist di dalamnya
        for (folder in topLevelFolders) {
            ensureActive()
            onProgress(
                processedUnits.coerceAtMost(totalUnits),
                totalUnits,
                freedBytes,
                maxOf(estimatedTotalBytes, freedBytes),
                "Folder: ${folder.name}"
            )

            val hasProtectedInside = WhitelistPathMatcher.containsProtectedDescendant(
                folderPath = folder.path,
                whitelistedFolderPaths = whitelistedFolderPaths,
                whitelistedFilePaths = whitelistedFilePaths
            )

            if (!hasProtectedInside) {
                // Tidak ada item Whitelist di dalam folder -> hapus utuh seketika
                val folderSize = if (folder.estimatedBytes > 0L) {
                    folder.estimatedBytes
                } else {
                    runCatching { directoryBrowserEngine.computeFolderSize(folder.path).totalBytes }.getOrDefault(0L)
                }

                val batchResult = elevatedShellExecutor.executeDirectDeleteDetailed(listOf(folder.path))
                if (batchResult.deletedPaths.isNotEmpty()) {
                    fileScannerEngine.notifyFolderDeletedDuringScan(folder.path)
                    fileDao.deleteFilesByFolderPrefix("${folder.path}/")
                    fileDao.removeDeletedFiles(listOf(folder.path))
                    deletedCount++
                    freedBytes += folderSize
                } else {
                    failedCount++
                }
            } else {
                // Ada subfolder/file Whitelist di dalam folder ini -> hapus selektif agar yg dikunci 100% aman!
                val partialResult = deleteFolderPreservingWhitelist(
                    folderPath = folder.path,
                    whitelistedFolders = whitelistedFolderPaths,
                    whitelistedFiles = whitelistedFilePaths,
                    activeMode = activeMode
                )
                deletedCount += partialResult.first
                freedBytes += partialResult.second
                if (partialResult.first == 0 && partialResult.third > 0) {
                    failedCount += partialResult.third
                }
            }

            taskCoordinator.removeSelectedFoldersUnderPrefix(folder.path)
            processedUnits++
            onProgress(
                processedUnits.coerceAtMost(totalUnits),
                totalUnits,
                freedBytes,
                maxOf(estimatedTotalBytes, freedBytes),
                "Folder: ${folder.name}"
            )
        }

        directoryBrowserEngine.invalidateAllCache()

        if (deletedCount > 0) {
            fileDao.recordDeletionToLatestSummary(
                deletedCount = deletedCount,
                freedBytes = freedBytes
            )
        }

        DeleteResult(
            deletedCount = deletedCount,
            failedCount = failedCount,
            freedBytes = freedBytes,
            executedMode = activeMode
        )
    }

    /**
     * Menghapus isi folder secara selektif sambil menjaga 100% utuh semua subfolder & file yang masuk Whitelist.
     * Return: Triple(deletedItemsCount, freedBytes, failedCount)
     */
    private suspend fun deleteFolderPreservingWhitelist(
        folderPath: String,
        whitelistedFolders: List<String>,
        whitelistedFiles: Set<String>,
        activeMode: PrivilegeMode
    ): Triple<Int, Long, Int> {
        var deletedItems = 0
        var freedBytes = 0L
        var failedItems = 0
        val deletedFilePaths = mutableListOf<String>()

        val rootDir = File(folderPath)
        val canWalkDirectly = rootDir.exists() && rootDir.isDirectory && runCatching { rootDir.listFiles() != null }.getOrDefault(false)

        if (canWalkDirectly) {
            val visitedCanonical = HashSet<String>(32)
            runCatching { rootDir.canonicalPath }.getOrNull()?.let { visitedCanonical.add(it) }
            val allDirsBottomUp = mutableListOf<File>()
            val stack = ArrayDeque<File>()
            stack.addLast(rootDir)

            while (stack.isNotEmpty()) {
                val dir = stack.removeLast()
                val dirPath = WhitelistPathMatcher.normalize(dir.absolutePath)
                if (WhitelistPathMatcher.isPathProtectedByFolder(dirPath, whitelistedFolders)) {
                    continue
                }
                allDirsBottomUp.add(dir)

                val children = runCatching { dir.listFiles() }.getOrNull() ?: continue
                for (child in children) {
                    val childPath = WhitelistPathMatcher.normalize(child.absolutePath)
                    if (child.isDirectory) {
                        if (!WhitelistPathMatcher.isPathProtectedByFolder(childPath, whitelistedFolders)) {
                            val canonical = runCatching { child.canonicalPath }.getOrNull()
                            if (canonical == null || visitedCanonical.add(canonical)) {
                                stack.addLast(child)
                            }
                        }
                    } else if (child.isFile) {
                        if (childPath !in whitelistedFiles &&
                            !WhitelistPathMatcher.isPathProtectedByFolder(childPath, whitelistedFolders)
                        ) {
                            val size = runCatching { child.length() }.getOrDefault(0L)
                            val ok = runCatching { child.delete() }.getOrDefault(false) ||
                                (activeMode != PrivilegeMode.STANDARD && elevatedShellExecutor.executeDirectDelete(listOf(childPath)) > 0)
                            if (ok) {
                                deletedItems++
                                freedBytes += size
                                deletedFilePaths.add(childPath)
                            } else {
                                failedItems++
                            }
                        }
                    }
                }
            }

            // Hapus subfolder kosong non-whitelist dari paling dalam ke luar
            for (dir in allDirsBottomUp.asReversed()) {
                val dirPath = WhitelistPathMatcher.normalize(dir.absolutePath)
                if (WhitelistPathMatcher.isPathProtectedByFolder(dirPath, whitelistedFolders)) continue
                if (WhitelistPathMatcher.containsProtectedDescendant(dirPath, whitelistedFolders, whitelistedFiles)) continue
                val remaining = runCatching { dir.listFiles() }.getOrNull()
                if (remaining != null && remaining.isEmpty()) {
                    runCatching { dir.delete() }
                }
            }
        } else if (activeMode != PrivilegeMode.STANDARD) {
            // Fallback Shizuku/Root untuk folder di /Android/data yang memiliki subfolder whitelist
            val entries = elevatedShellExecutor.listFilesElevated(folderPath)
            val safeEntries = entries.filterNot { entry ->
                val norm = WhitelistPathMatcher.normalize(entry.absolutePath)
                norm in whitelistedFiles || WhitelistPathMatcher.isPathProtectedByFolder(norm, whitelistedFolders)
            }
            val sizeMap = safeEntries.associate { it.absolutePath to it.sizeBytes }
            val result = elevatedShellExecutor.executeDirectDeleteDetailed(safeEntries.map { it.absolutePath })
            deletedItems += result.deletedPaths.size
            failedItems += result.failedPaths.size
            freedBytes += result.deletedPaths.sumOf { sizeMap[it] ?: 0L }
            deletedFilePaths.addAll(result.deletedPaths)
        }

        if (deletedFilePaths.isNotEmpty()) {
            fileScannerEngine.notifyFilesDeletedDuringScan(deletedFilePaths)
            fileDao.removeDeletedFiles(deletedFilePaths)
        }

        return Triple(deletedItems, freedBytes, failedItems)
    }

    override suspend fun deleteSpecificFiles(
        files: List<FileEntity>,
        onProgress: (processedCount: Int, totalCount: Int, freedBytes: Long, totalBytes: Long, currentFileName: String) -> Unit
    ): DeleteResult = withContext(ioDispatcher) {
        val whitelistedFolderPaths = whitelistedFolderDao.getAllPathsSnapshot()
        val safeFiles = files.filterNot {
            it.isWhitelisted || WhitelistPathMatcher.isPathProtectedByFolder(it.path, whitelistedFolderPaths)
        }
        if (safeFiles.isEmpty()) {
            return@withContext DeleteResult(
                deletedCount = 0,
                failedCount = 0,
                freedBytes = 0L,
                executedMode = privilegeMode.value
            )
        }

        val activeMode = elevatedShellExecutor.detectAndRefreshPrivilegeMode()
        val totalCount = safeFiles.size
        val totalBytes = safeFiles.sumOf { it.fileSize }
        val chunkSize = if (activeMode == PrivilegeMode.STANDARD) 1 else 6

        var processedCount = 0
        var deletedCount = 0
        var failedCount = 0
        var freedBytes = 0L

        onProgress(0, totalCount, 0L, totalBytes, safeFiles.first().name)

        safeFiles.chunked(chunkSize).forEach { chunk ->
            ensureActive()
            val sizeByPath = chunk.associate { it.path to it.fileSize }
            val batchResult = elevatedShellExecutor.executeDirectDeleteDetailed(
                chunk.map { it.path }
            )

            val deletedPaths = batchResult.deletedPaths
            val batchFreed = deletedPaths.sumOf { sizeByPath[it] ?: 0L }

            if (deletedPaths.isNotEmpty()) {
                // Beri tahu scanner agar file yang baru dihapus saat scan tidak di-insert ulang
                fileScannerEngine.notifyFilesDeletedDuringScan(deletedPaths)
                fileDao.removeDeletedFiles(deletedPaths)
            }

            processedCount += chunk.size
            deletedCount += deletedPaths.size
            failedCount += batchResult.failedPaths.size
            freedBytes += batchFreed

            onProgress(
                processedCount.coerceAtMost(totalCount),
                totalCount,
                freedBytes,
                totalBytes,
                chunk.last().name
            )
        }

        if (deletedCount > 0) {
            fileDao.recordDeletionToLatestSummary(
                deletedCount = deletedCount,
                freedBytes = freedBytes
            )
        }

        DeleteResult(
            deletedCount = deletedCount,
            failedCount = failedCount,
            freedBytes = freedBytes,
            executedMode = activeMode
        )
    }

    override suspend fun moveMarkedFiles(
        config: MoveFilesConfig,
        onProgress: (processedCount: Int, totalCount: Int, movedBytes: Long, totalBytes: Long, currentFileName: String) -> Unit
    ): MoveFilesResult = moveMarkedFilesAndFolders(
        selectedFolders = emptyList(),
        config = config,
        onProgress = onProgress
    )

    override suspend fun moveMarkedFilesAndFolders(
        selectedFolders: List<SelectedFolderTarget>,
        config: MoveFilesConfig,
        onProgress: (processedCount: Int, totalCount: Int, movedBytes: Long, totalBytes: Long, currentFileName: String) -> Unit
    ): MoveFilesResult = withContext(ioDispatcher) {
        val markedFiles = fileDao.getMarkedForDeletionFilesSnapshot()
        val result = fileMoveEngine.moveFilesAndFolders(
            files = markedFiles,
            selectedFolders = selectedFolders,
            config = config,
            onProgress = onProgress
        )
        if (result.movedCount > 0) {
            selectedFolders.forEach { folder ->
                taskCoordinator.removeSelectedFoldersUnderPrefix(folder.path)
            }
            directoryBrowserEngine.invalidateAllCache()
        }
        result
    }

    override suspend fun openFileWithExternalApp(
        context: android.content.Context,
        filePath: String
    ): Result<Unit> {
        return com.vortex.cleaner.core.util.ExternalFileOpener.openFileElevated(
            context = context,
            filePath = filePath,
            elevatedShellExecutor = elevatedShellExecutor
        )
    }

    override suspend fun runSmartAutoSelect(
        scope: AutoSelectScope,
        strategy: DuplicateSelectionStrategy
    ): SmartSelectionResult {
        return smartAutoSelectEngine.autoSelect(scope, strategy)
    }

    override suspend fun toggleDeletionMark(path: String, marked: Boolean) {
        fileDao.updateDeletionMark(path, marked)
    }

    override suspend fun ensureFileIndexedAndToggleSelection(file: FileEntity, marked: Boolean) {
        if (file.isWhitelisted) return
        val existing = fileDao.getFileByPath(file.path)
        if (existing == null) {
            fileDao.insertSingleFile(file.copy(isMarkedForDeletion = marked, isWhitelisted = false))
        } else if (!existing.isWhitelisted) {
            fileDao.updateDeletionMark(file.path, marked)
        }
    }

    override suspend fun ensureFilesIndexedAndBulkMark(files: List<FileEntity>, marked: Boolean) {
        if (files.isEmpty()) return
        val whitelistedSet = fileDao.getWhitelistedPaths().toHashSet()
        val toInsert = ArrayList<FileEntity>()
        val existingPaths = ArrayList<String>()
        for (file in files) {
            if (file.path in whitelistedSet) continue
            val existing = fileDao.getFileByPath(file.path)
            if (existing == null) {
                toInsert.add(file.copy(isMarkedForDeletion = marked, isWhitelisted = false))
            } else if (!existing.isWhitelisted) {
                existingPaths.add(file.path)
            }
        }
        if (toInsert.isNotEmpty()) {
            fileDao.insertFilesInBatches(toInsert)
        }
        if (existingPaths.isNotEmpty()) {
            fileDao.bulkUpdateDeletionMarks(existingPaths, marked)
        }
    }

    override suspend fun ensureFileIndexedAndToggleWhitelist(file: FileEntity, whitelisted: Boolean) {
        val existing = fileDao.getFileByPath(file.path)
        if (existing == null) {
            fileDao.insertSingleFile(file.copy(isWhitelisted = whitelisted, isMarkedForDeletion = false))
        } else {
            fileDao.updateWhitelistStatus(file.path, whitelisted)
        }
    }

    override suspend fun bulkSetDeletionMarks(paths: List<String>, marked: Boolean) {
        fileDao.bulkUpdateDeletionMarks(paths, marked)
    }

    override suspend fun clearAllDeletionMarks() {
        fileDao.clearAllDeletionMarks()
    }

    override suspend fun toggleWhitelist(path: String, whitelisted: Boolean) {
        fileDao.updateWhitelistStatus(path, whitelisted)
    }

    override suspend fun lockFolderWhitelist(
        folderPath: String,
        folderName: String,
        storageLocation: StorageLocation
    ) = withContext(ioDispatcher) {
        val normPath = WhitelistPathMatcher.normalize(folderPath)
        whitelistedFolderDao.insert(
            WhitelistedFolderEntity(
                path = normPath,
                name = folderName.ifBlank { normPath.substringAfterLast('/') },
                storageLocation = storageLocation,
                lockedAt = System.currentTimeMillis()
            )
        )
        // Otomatis lindungi seluruh subfolder & file di dalam folder ini serta hapus dari antrean hapus
        fileDao.updateWhitelistByFolderPrefix("$normPath/", whitelisted = true)
        taskCoordinator.removeSelectedFoldersUnderPrefix(normPath)
    }

    override suspend fun unlockFolderWhitelist(folderPath: String) = withContext(ioDispatcher) {
        val normPath = WhitelistPathMatcher.normalize(folderPath)
        whitelistedFolderDao.deleteByPath(normPath)
        fileDao.updateWhitelistByFolderPrefix("$normPath/", whitelisted = false)

        // Terapkan ulang kunci folder Whitelist lain yang masih aktif (mis. subfolder yg dikunci terpisah atau folder induk)
        val remainingLockedFolders = whitelistedFolderDao.getAllPathsSnapshot()
        for (lockedFolder in remainingLockedFolders) {
            val normLocked = WhitelistPathMatcher.normalize(lockedFolder)
            fileDao.updateWhitelistByFolderPrefix("$normLocked/", whitelisted = true)
        }
    }

    override fun observeWhitelistedFolders(): Flow<List<WhitelistedFolderEntity>> =
        whitelistedFolderDao.observeAll()

    override fun observeCategorySummaries(): Flow<List<CategorySummaryProjection>> =
        fileDao.observeCategorySummaries()

    override fun observeCategorySummariesByStorage(
        storageLocation: StorageLocation?
    ): Flow<List<CategorySummaryProjection>> =
        fileDao.observeCategorySummariesByStorage(storageLocation)

    override fun observeYearMonthSummaries(
        category: FileCategory?,
        storageLocation: StorageLocation?
    ): Flow<List<YearMonthSummaryProjection>> =
        fileDao.observeYearMonthSummaries(category, storageLocation)

    override fun observeFilteredFiles(filter: ExplorerFilter): Flow<List<FileEntity>> =
        fileDao.observeFilteredAndSortedFiles(
            category = filter.category,
            storageLocation = filter.storageScope.toStorageLocationOrNull(),
            year = filter.year,
            month = filter.month,
            minSizeBytes = filter.minSizeBytes,
            searchQuery = filter.searchQuery.trim(),
            sortBy = filter.sortOption.sqlKey
        )

    override fun observeLargestFiles(thresholdBytes: Long, limit: Int): Flow<List<FileEntity>> =
        fileDao.observeLargestFiles(thresholdBytes, limit)

    override fun observeConfirmedExactDuplicates(): Flow<List<FileEntity>> =
        fileDao.observeConfirmedExactDuplicates()

    override fun observeSimilarMediaGroups(): Flow<List<FileEntity>> =
        fileDao.observeSimilarMediaGroups()

    override fun observeAutoDownloadPatternFiles(): Flow<List<FileEntity>> =
        fileDao.observeAutoDownloadPatternFiles()

    override fun observeMarkedForDeletionFiles(): Flow<List<FileEntity>> =
        fileDao.observeMarkedForDeletionFiles()

    override fun observeWhitelistedFiles(): Flow<List<FileEntity>> =
        fileDao.observeWhitelistedFiles()

    override fun observeAllMediaMetadata(): Flow<List<MediaMetadata>> =
        fileDao.observeAllMediaMetadata()

    override fun observeTotalIndexedBytes(): Flow<Long> =
        fileDao.observeTotalIndexedBytes()

    override fun observeTotalIndexedFileCount(): Flow<Int> =
        fileDao.observeTotalIndexedFileCount()

    override fun observeLatestScanSummary(): Flow<ScanSummary?> =
        fileDao.observeLatestScanSummary()

    override fun observeScanHistory(): Flow<List<ScanSummary>> =
        fileDao.observeScanHistory()

    override fun observeInstalledApps(): Flow<List<AppStorageEntity>> =
        appStorageDao.observeAllApps()

    override fun pickRecommendedKeepForExactGroup(files: List<FileEntity>): String {
        return smartAutoSelectEngine.pickBestExactDuplicateToKeep(files).path
    }

    override fun pickRecommendedKeepForSimilarGroup(
        files: List<FileEntity>,
        metadataMap: Map<String, MediaMetadata>
    ): String {
        return smartAutoSelectEngine.pickBestSimilarPhotoToKeep(files, metadataMap).path
    }
}
