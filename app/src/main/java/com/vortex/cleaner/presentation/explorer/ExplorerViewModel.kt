package com.vortex.cleaner.presentation.explorer

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vortex.cleaner.core.service.CleanerForegroundService
import com.vortex.cleaner.core.service.CleanerTaskCoordinator
import com.vortex.cleaner.core.service.CleanerTaskEvent
import com.vortex.cleaner.core.service.SelectedFolderTarget
import com.vortex.cleaner.core.storage.BrowserFolderItem
import com.vortex.cleaner.core.storage.DirectoryBrowserEngine
import com.vortex.cleaner.core.storage.MoveFilesConfig
import com.vortex.cleaner.core.storage.StorageVolumeInfo
import com.vortex.cleaner.data.local.entity.FileCategory
import com.vortex.cleaner.data.local.entity.FileEntity
import com.vortex.cleaner.data.local.entity.PrivilegeMode
import com.vortex.cleaner.data.local.entity.StorageLocation
import com.vortex.cleaner.data.local.entity.WhitelistPathMatcher
import com.vortex.cleaner.data.local.entity.YearMonthSummaryProjection
import com.vortex.cleaner.domain.model.ExplorerFilter
import com.vortex.cleaner.domain.model.FileSortOption
import com.vortex.cleaner.domain.model.StorageScopeFilter
import com.vortex.cleaner.domain.repository.StorageRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.File
import javax.inject.Inject

enum class ExplorerViewMode(val label: String) {
    FOLDER_WIZTREE("Folder (WizTree)"),
    INDEX_TIMELINE("Indeks & Bulan")
}

enum class ExplorerSizeThreshold(val label: String, val minBytes: Long) {
    OVER_10_MB(">10 MB", 10L * 1024L * 1024L),
    OVER_50_MB(">50 MB", 50L * 1024L * 1024L),
    OVER_100_MB(">100 MB", 100L * 1024L * 1024L),
    OVER_1_GB(">1 GB", 1024L * 1024L * 1024L)
}

data class BreadcrumbSegment(
    val label: String,
    val path: String
)

data class FolderBrowserState(
    val activeVolumeRoot: String = "",
    val activeVolumeLocation: StorageLocation = StorageLocation.INTERNAL,
    val activeVolumeLabel: String = "Memori Internal",
    val currentPath: String = "",
    val breadcrumbs: List<BreadcrumbSegment> = emptyList(),
    val canNavigateUp: Boolean = false,
    val isInitialLoading: Boolean = false,
    val isUnreadable: Boolean = false,
    val isProtectedDirectory: Boolean = false,
    val isCurrentFolderDirectlyWhitelisted: Boolean = false,
    val isCurrentFolderInheritedWhitelisted: Boolean = false,
    val folders: List<BrowserFolderItem> = emptyList(),
    val files: List<FileEntity> = emptyList(),
    val calculatingFolderCount: Int = 0,
    val knownTotalBytes: Long = 0L,
    val largestEntryBytes: Long = 0L,
    val allFolderEntriesSelected: Boolean = false,
    val selectableFolderEntryCount: Int = 0
) {
    val isCurrentFolderWhitelisted: Boolean
        get() = isCurrentFolderDirectlyWhitelisted || isCurrentFolderInheritedWhitelisted
}

data class ExplorerUiState(
    val viewMode: ExplorerViewMode = ExplorerViewMode.FOLDER_WIZTREE,
    val filter: ExplorerFilter = ExplorerFilter(),
    val files: List<FileEntity> = emptyList(),
    val yearMonthSummaries: List<YearMonthSummaryProjection> = emptyList(),
    val selectedFileCount: Int = 0,
    val selectedFolderCount: Int = 0,
    val selectedCount: Int = 0,
    val selectedFileBytes: Long = 0L,
    val selectedBytes: Long = 0L,
    val allVisibleSelected: Boolean = false,
    val selectableVisibleCount: Int = 0,
    val privilegeMode: PrivilegeMode = PrivilegeMode.STANDARD,
    val mountedVolumes: List<StorageVolumeInfo> = emptyList(),
    val folderBrowser: FolderBrowserState = FolderBrowserState()
)

@HiltViewModel
class ExplorerViewModel @Inject constructor(
    private val storageRepository: StorageRepository,
    private val taskCoordinator: CleanerTaskCoordinator,
    private val directoryBrowserEngine: DirectoryBrowserEngine
) : ViewModel() {

    private val _viewMode = MutableStateFlow(ExplorerViewMode.FOLDER_WIZTREE)
    private val _filter = MutableStateFlow(ExplorerFilter())
    private val mountedVolumesState = MutableStateFlow(storageRepository.getAllMountedVolumes())
    private val _rawBrowser = MutableStateFlow(RawBrowserSnapshot())

    private var directoryLoadJob: Job? = null
    private var folderSizingJob: Job? = null
    private val sizeCalcSemaphore = Semaphore(permits = 4)
    @Volatile
    private var latestWhitelistedFolderPaths: Set<String> = emptySet()

    private val filesFlow = _filter.flatMapLatest { activeFilter ->
        storageRepository.observeFilteredFiles(activeFilter)
    }

    private val yearMonthFlow = _filter
        .map { it.category to it.storageScope.toStorageLocationOrNull() }
        .distinctUntilChanged()
        .flatMapLatest { (category, storageLoc) ->
            storageRepository.observeYearMonthSummaries(category, storageLoc)
        }

    private val envFlow = combine(
        storageRepository.privilegeMode,
        mountedVolumesState
    ) { mode, volumes ->
        mode to volumes
    }

    private val dbSelectionsFlow = combine(
        storageRepository.observeMarkedForDeletionFiles(),
        storageRepository.observeWhitelistedFiles(),
        storageRepository.observeWhitelistedFolders(),
        taskCoordinator.selectedFolders,
        envFlow
    ) { markedFiles, whitelistedFiles, whitelistedFolders, selectedFolders, (mode, volumes) ->
        val wlFolderPaths = whitelistedFolders.mapTo(HashSet(whitelistedFolders.size)) {
            WhitelistPathMatcher.normalize(it.path)
        }
        latestWhitelistedFolderPaths = wlFolderPaths
        val effectiveMarkedFiles = markedFiles.filterNot { file ->
            WhitelistPathMatcher.isPathProtectedByFolder(file.path, wlFolderPaths)
        }
        val effectiveSelectedFolders = selectedFolders.filterKeys { folderPath ->
            !WhitelistPathMatcher.isPathProtectedByFolder(folderPath, wlFolderPaths)
        }
        DbSelectionBundle(
            markedFiles = effectiveMarkedFiles,
            markedPaths = effectiveMarkedFiles.mapTo(HashSet(effectiveMarkedFiles.size)) { it.path },
            whitelistedFilePaths = whitelistedFiles.mapTo(HashSet(whitelistedFiles.size)) { it.path },
            whitelistedFolderPaths = wlFolderPaths,
            selectedFolders = effectiveSelectedFolders,
            privilegeMode = mode,
            volumes = volumes
        )
    }

    private val indexModeFlow = combine(
        _viewMode,
        _filter,
        filesFlow,
        yearMonthFlow
    ) { mode, filter, files, yearMonths ->
        IndexModeBundle(mode, filter, files, yearMonths)
    }

    val uiState: StateFlow<ExplorerUiState> = combine(
        indexModeFlow,
        _rawBrowser,
        dbSelectionsFlow
    ) { indexBundle, rawBrowser, dbBundle ->
        val hydratedIndexFiles = indexBundle.files.map { file ->
            val isFolderWl = WhitelistPathMatcher.isPathProtectedByFolder(
                file.path,
                dbBundle.whitelistedFolderPaths
            )
            if (isFolderWl && (!file.isWhitelisted || file.isMarkedForDeletion)) {
                file.copy(isWhitelisted = true, isMarkedForDeletion = false)
            } else {
                file
            }
        }

        val selectableVisible = hydratedIndexFiles.filterNot { it.isWhitelisted }
        val allVisibleSelected = selectableVisible.isNotEmpty() &&
            selectableVisible.all { it.isMarkedForDeletion }

        val folderBrowserState = buildFolderBrowserState(
            raw = rawBrowser,
            searchQuery = indexBundle.filter.searchQuery,
            sortOption = indexBundle.filter.sortOption,
            markedPaths = dbBundle.markedPaths,
            whitelistedFilePaths = dbBundle.whitelistedFilePaths,
            whitelistedFolderPaths = dbBundle.whitelistedFolderPaths,
            selectedFolders = dbBundle.selectedFolders
        )

        // Deduplikasi folder bersarang saat menghitung total ukuran terpilih agar tidak terhitung ganda
        val topSelectedFolders = deduplicateSelectedFolders(dbBundle.selectedFolders.values)
        val topFolderPaths = topSelectedFolders.map { WhitelistPathMatcher.normalize(it.path) }
        val independentMarkedFiles = dbBundle.markedFiles.filterNot { file ->
            val normFile = WhitelistPathMatcher.normalize(file.path)
            topFolderPaths.any { fp -> normFile.startsWith("$fp/") }
        }
        val selectedFileBytes = dbBundle.markedFiles.sumOf { it.fileSize }
        val selectedCombinedBytes = topSelectedFolders.sumOf { it.estimatedBytes.coerceAtLeast(0L) } +
            independentMarkedFiles.sumOf { it.fileSize }

        val selectedFileCount = dbBundle.markedFiles.size
        val selectedFolderCount = dbBundle.selectedFolders.size

        ExplorerUiState(
            viewMode = indexBundle.viewMode,
            filter = indexBundle.filter,
            files = hydratedIndexFiles,
            yearMonthSummaries = indexBundle.yearMonths,
            selectedFileCount = selectedFileCount,
            selectedFolderCount = selectedFolderCount,
            selectedCount = selectedFileCount + selectedFolderCount,
            selectedFileBytes = selectedFileBytes,
            selectedBytes = selectedCombinedBytes,
            allVisibleSelected = allVisibleSelected,
            selectableVisibleCount = selectableVisible.size,
            privilegeMode = dbBundle.privilegeMode,
            mountedVolumes = dbBundle.volumes,
            folderBrowser = folderBrowserState
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = ExplorerUiState(mountedVolumes = mountedVolumesState.value)
    )

    init {
        val defaultVol = mountedVolumesState.value.firstOrNull()
        if (defaultVol != null) {
            selectVolumeRoot(defaultVol)
        }

        // Refresh otomatis folder & bersihkan cache ukuran setelah operasi Hapus atau Pindah selesai
        viewModelScope.launch {
            taskCoordinator.events.collect { event ->
                when (event) {
                    is CleanerTaskEvent.BulkDeleteCompleted,
                    is CleanerTaskEvent.MoveFilesCompleted -> {
                        directoryBrowserEngine.invalidateAllCache()
                        val currentPath = _rawBrowser.value.currentPath
                        if (currentPath.isNotEmpty()) {
                            openDirectory(currentPath, forceReload = true)
                        }
                    }
                    else -> Unit
                }
            }
        }
    }

    fun selectViewMode(mode: ExplorerViewMode) {
        _viewMode.value = mode
        if (mode == ExplorerViewMode.FOLDER_WIZTREE && _rawBrowser.value.currentPath.isEmpty()) {
            mountedVolumesState.value.firstOrNull()?.let(::selectVolumeRoot)
        }
    }

    fun refreshVolumes() {
        val updated = storageRepository.getAllMountedVolumes()
        mountedVolumesState.value = updated
        if (_rawBrowser.value.currentPath.isEmpty()) {
            updated.firstOrNull()?.let(::selectVolumeRoot)
        }
    }

    fun selectVolumeRoot(volume: StorageVolumeInfo) {
        _rawBrowser.update {
            it.copy(
                activeVolumeRoot = volume.rootPath.trimEnd('/'),
                activeVolumeLocation = volume.location,
                activeVolumeLabel = volume.label
            )
        }
        openDirectory(volume.rootPath.trimEnd('/'), forceReload = true)
    }

    fun openDirectory(targetPath: String, forceReload: Boolean = false) {
        val normalizedTarget = targetPath.trimEnd('/').ifEmpty { "/" }
        val currentRaw = _rawBrowser.value
        if (!forceReload && currentRaw.currentPath == normalizedTarget && !currentRaw.isInitialLoading) {
            return
        }

        // Batalkan kalkulasi folder sebelumnya segera agar pindah folder 100% responsif tanpa delay!
        directoryLoadJob?.cancel()
        folderSizingJob?.cancel()

        val activeVolume = mountedVolumesState.value.firstOrNull { vol ->
            val root = vol.rootPath.trimEnd('/')
            normalizedTarget == root || normalizedTarget.startsWith("$root/")
        } ?: mountedVolumesState.value.firstOrNull()

        val volRoot = activeVolume?.rootPath?.trimEnd('/') ?: currentRaw.activeVolumeRoot
        val volLoc = activeVolume?.location ?: currentRaw.activeVolumeLocation
        val volLabel = activeVolume?.label ?: currentRaw.activeVolumeLabel

        _rawBrowser.update {
            it.copy(
                activeVolumeRoot = volRoot,
                activeVolumeLocation = volLoc,
                activeVolumeLabel = volLabel,
                currentPath = normalizedTarget,
                isInitialLoading = true,
                isUnreadable = false
            )
        }

        directoryLoadJob = viewModelScope.launch {
            val listing = directoryBrowserEngine.listDirectoryImmediate(
                dirPath = normalizedTarget,
                storageLocation = volLoc
            )

            _rawBrowser.update {
                it.copy(
                    currentPath = normalizedTarget,
                    folders = listing.folders,
                    files = listing.files,
                    isInitialLoading = false,
                    isProtectedDirectory = listing.isProtectedDirectory,
                    isUnreadable = listing.isUnreadable
                )
            }

            // Mulai hitung ukuran subfolder secara paralel di latar belakang (non-blocking)
            val foldersToMeasure = listing.folders.filter { it.isCalculating }
            if (foldersToMeasure.isNotEmpty()) {
                startAsyncFolderSizing(normalizedTarget, foldersToMeasure)
            }
        }
    }

    fun refreshCurrentDirectory() {
        val currentPath = _rawBrowser.value.currentPath
        if (currentPath.isEmpty()) return
        directoryBrowserEngine.invalidateCacheForPaths(listOf(currentPath))
        val childPaths = _rawBrowser.value.folders.map { it.path }
        directoryBrowserEngine.invalidateCacheForPaths(childPaths)
        openDirectory(currentPath, forceReload = true)
    }

    fun navigateUpDirectory(): Boolean {
        val raw = _rawBrowser.value
        val root = raw.activeVolumeRoot.trimEnd('/')
        val current = raw.currentPath.trimEnd('/')
        if (current.isEmpty() || current == root || !current.startsWith(root)) {
            return false
        }
        val parent = File(current).parent ?: return false
        val target = if (parent.length < root.length) root else parent
        openDirectory(target)
        return true
    }

    private fun startAsyncFolderSizing(
        expectedParentPath: String,
        foldersToMeasure: List<BrowserFolderItem>
    ) {
        folderSizingJob?.cancel()
        folderSizingJob = viewModelScope.launch {
            foldersToMeasure.forEach { folder ->
                launch {
                    sizeCalcSemaphore.withPermit {
                        try {
                            val snapshot = directoryBrowserEngine.computeFolderSize(
                                folderPath = folder.path,
                                isProtected = folder.isProtected
                            )
                            // Jika folder ini sudah dipilih pengguna saat ukurannya masih dihitung, perbarui estimasi ukurannya
                            val normPath = WhitelistPathMatcher.normalize(folder.path)
                            val existingSelection = taskCoordinator.selectedFolders.value[normPath]
                            if (existingSelection != null && existingSelection.estimatedBytes != snapshot.totalBytes) {
                                taskCoordinator.toggleSelectedFolder(
                                    target = existingSelection.copy(estimatedBytes = snapshot.totalBytes),
                                    selected = true
                                )
                            }

                            _rawBrowser.update { current ->
                                if (current.currentPath != expectedParentPath) return@update current
                                val updatedFolders = current.folders.map { item ->
                                    if (item.path == folder.path) {
                                        item.copy(
                                            sizeBytes = snapshot.totalBytes,
                                            fileCount = snapshot.fileCount,
                                            subfolderCount = snapshot.subfolderCount,
                                            isCalculating = false
                                        )
                                    } else {
                                        item
                                    }
                                }
                                current.copy(folders = updatedFolders)
                            }
                        } catch (ce: CancellationException) {
                            throw ce
                        } catch (_: Throwable) {
                            _rawBrowser.update { current ->
                                if (current.currentPath != expectedParentPath) return@update current
                                current.copy(
                                    folders = current.folders.map { item ->
                                        if (item.path == folder.path) {
                                            item.copy(sizeBytes = 0L, fileCount = 0, isCalculating = false)
                                        } else {
                                            item
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    fun applyPresetFilter(
        category: FileCategory?,
        minSizeBytes: Long = 0L,
        storageScope: StorageScopeFilter? = null
    ) {
        _viewMode.value = ExplorerViewMode.INDEX_TIMELINE
        _filter.update {
            it.copy(
                category = category,
                storageScope = storageScope ?: it.storageScope,
                year = null,
                month = null,
                minSizeBytes = minSizeBytes,
                sortOption = FileSortOption.SIZE_DESC
            )
        }
    }

    fun updateSearchQuery(query: String) {
        _filter.update { it.copy(searchQuery = query) }
    }

    fun selectStorageScope(scope: StorageScopeFilter) {
        _filter.update {
            it.copy(
                storageScope = scope,
                year = null,
                month = null
            )
        }
    }

    fun selectCategory(category: FileCategory?) {
        _filter.update {
            it.copy(
                category = category,
                year = null,
                month = null
            )
        }
    }

    fun selectYearMonth(year: Int?, month: Int?) {
        _filter.update {
            if (it.year == year && it.month == month) {
                it.copy(year = null, month = null)
            } else {
                it.copy(year = year, month = month)
            }
        }
    }

    fun selectMinSizeThreshold(minBytes: Long) {
        _filter.update {
            val nextMin = if (it.minSizeBytes == minBytes) 0L else minBytes
            it.copy(minSizeBytes = nextMin)
        }
    }

    fun selectSortOption(option: FileSortOption) {
        _filter.update { it.copy(sortOption = option) }
    }

    /**
     * Memilih / membatalkan semua file pada filter aktif (Mode Indeks & Bulan).
     */
    fun toggleSelectAllVisible() {
        val currentState = uiState.value
        val selectablePaths = currentState.files
            .filterNot { it.isWhitelisted }
            .map { it.path }
        if (selectablePaths.isEmpty()) return

        val shouldSelect = !currentState.allVisibleSelected
        viewModelScope.launch {
            storageRepository.bulkSetDeletionMarks(selectablePaths, marked = shouldSelect)
        }
    }

    /**
     * Memilih / membatalkan semua folder & file yang TIDAK dikunci di direktori saat ini (Mode Folder WizTree).
     */
    fun toggleSelectAllInCurrentFolder() {
        val browser = uiState.value.folderBrowser
        val selectableFolders = browser.folders.filterNot { it.isWhitelisted }
        val selectableFiles = browser.files.filterNot { it.isWhitelisted }
        if (selectableFolders.isEmpty() && selectableFiles.isEmpty()) return

        val shouldSelect = !browser.allFolderEntriesSelected
        if (selectableFolders.isNotEmpty()) {
            taskCoordinator.setFoldersSelected(
                targets = selectableFolders.map { folder ->
                    SelectedFolderTarget(
                        path = WhitelistPathMatcher.normalize(folder.path),
                        name = folder.name,
                        storageLocation = folder.storageLocation,
                        estimatedBytes = folder.sizeBytes.coerceAtLeast(0L)
                    )
                },
                selected = shouldSelect
            )
        }
        if (selectableFiles.isNotEmpty()) {
            viewModelScope.launch {
                storageRepository.ensureFilesIndexedAndBulkMark(selectableFiles, marked = shouldSelect)
            }
        }
    }

    fun toggleFolderSelection(folder: BrowserFolderItem, selected: Boolean) {
        if (folder.isWhitelisted) return
        taskCoordinator.toggleSelectedFolder(
            target = SelectedFolderTarget(
                path = WhitelistPathMatcher.normalize(folder.path),
                name = folder.name,
                storageLocation = folder.storageLocation,
                estimatedBytes = folder.sizeBytes.coerceAtLeast(0L)
            ),
            selected = selected
        )
    }

    fun toggleFolderWhitelist(
        folder: BrowserFolderItem,
        onMessage: (String) -> Unit
    ) {
        if (folder.isInheritedWhitelisted && !folder.isDirectlyWhitelisted) {
            onMessage("Folder \"${folder.name}\" terkunci otomatis oleh folder induk. Buka kunci dari folder induknya atau di menu Pengaturan.")
            return
        }

        val normPath = WhitelistPathMatcher.normalize(folder.path)
        viewModelScope.launch {
            if (folder.isDirectlyWhitelisted) {
                storageRepository.unlockFolderWhitelist(normPath)
                onMessage("Kunci Whitelist pada folder \"${folder.name}\" dibuka")
            } else {
                taskCoordinator.removeSelectedFoldersUnderPrefix(normPath)
                storageRepository.lockFolderWhitelist(
                    folderPath = normPath,
                    folderName = folder.name,
                    storageLocation = folder.storageLocation
                )
                onMessage("Folder \"${folder.name}\" & seluruh subfolder di dalamnya dikunci (Whitelist)")
            }
        }
    }

    fun toggleCurrentFolderWhitelist(onMessage: (String) -> Unit) {
        val browser = uiState.value.folderBrowser
        if (!browser.canNavigateUp || browser.currentPath.isEmpty()) return

        val folderName = File(browser.currentPath).name.ifEmpty { browser.activeVolumeLabel }
        if (browser.isCurrentFolderInheritedWhitelisted && !browser.isCurrentFolderDirectlyWhitelisted) {
            onMessage("Folder \"$folderName\" terkunci otomatis oleh folder induk. Buka kunci dari folder induknya atau di menu Pengaturan.")
            return
        }

        val normPath = WhitelistPathMatcher.normalize(browser.currentPath)
        viewModelScope.launch {
            if (browser.isCurrentFolderDirectlyWhitelisted) {
                storageRepository.unlockFolderWhitelist(normPath)
                onMessage("Kunci Whitelist pada folder \"$folderName\" dibuka")
            } else {
                taskCoordinator.removeSelectedFoldersUnderPrefix(normPath)
                storageRepository.lockFolderWhitelist(
                    folderPath = normPath,
                    folderName = folderName,
                    storageLocation = browser.activeVolumeLocation
                )
                onMessage("Folder \"$folderName\" & seluruh subfolder di dalamnya dikunci (Whitelist)")
            }
        }
    }

    fun toggleFileSelection(path: String, marked: Boolean) {
        viewModelScope.launch {
            storageRepository.toggleDeletionMark(path, marked)
        }
    }

    fun toggleLiveFileSelection(file: FileEntity, marked: Boolean) {
        if (file.isWhitelisted) return
        viewModelScope.launch {
            storageRepository.ensureFileIndexedAndToggleSelection(file, marked)
        }
    }

    fun toggleWhitelist(path: String, whitelisted: Boolean, onMessage: (String) -> Unit = {}) {
        viewModelScope.launch {
            if (!whitelisted && isFileLockedByParentFolder(path)) {
                onMessage("File ini terkunci otomatis oleh folder Whitelist induk. Buka kunci folder induknya terlebih dahulu.")
                return@launch
            }
            storageRepository.toggleWhitelist(path, whitelisted)
        }
    }

    fun toggleLiveFileWhitelist(file: FileEntity, whitelisted: Boolean, onMessage: (String) -> Unit = {}) {
        viewModelScope.launch {
            if (!whitelisted && isFileLockedByParentFolder(file.path)) {
                onMessage("File ini terkunci otomatis oleh folder Whitelist induk. Buka kunci folder induknya terlebih dahulu.")
                return@launch
            }
            storageRepository.ensureFileIndexedAndToggleWhitelist(file, whitelisted)
        }
    }

    private fun isFileLockedByParentFolder(filePath: String): Boolean {
        return WhitelistPathMatcher.isPathProtectedByFolder(filePath, latestWhitelistedFolderPaths)
    }

    fun clearAllSelections() {
        taskCoordinator.clearSelectedFolders()
        viewModelScope.launch {
            storageRepository.clearAllDeletionMarks()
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
                    onError(err.localizedMessage ?: "Tidak ada aplikasi untuk membuka file ini.")
                }
        }
    }

    private fun deduplicateSelectedFolders(
        folders: Collection<SelectedFolderTarget>
    ): List<SelectedFolderTarget> {
        if (folders.size <= 1) return folders.toList()
        val sorted = folders.sortedBy { WhitelistPathMatcher.normalize(it.path).length }
        val kept = mutableListOf<SelectedFolderTarget>()
        for (candidate in sorted) {
            val normCand = WhitelistPathMatcher.normalize(candidate.path)
            val coveredByParent = kept.any { parent ->
                val normParent = WhitelistPathMatcher.normalize(parent.path)
                normCand == normParent || normCand.startsWith("$normParent/")
            }
            if (!coveredByParent) {
                kept.add(candidate)
            }
        }
        return kept
    }

    private fun buildFolderBrowserState(
        raw: RawBrowserSnapshot,
        searchQuery: String,
        sortOption: FileSortOption,
        markedPaths: Set<String>,
        whitelistedFilePaths: Set<String>,
        whitelistedFolderPaths: Set<String>,
        selectedFolders: Map<String, SelectedFolderTarget>
    ): FolderBrowserState {
        val q = searchQuery.trim()

        val filteredFolders = raw.folders
            .filter { q.isEmpty() || it.name.contains(q, ignoreCase = true) }
            .map { folder ->
                val normPath = WhitelistPathMatcher.normalize(folder.path)
                val isDirectWl = WhitelistPathMatcher.isDirectlyWhitelisted(normPath, whitelistedFolderPaths)
                val isInheritedWl = WhitelistPathMatcher.isInheritedFromAncestor(normPath, whitelistedFolderPaths)
                val isAnyWl = isDirectWl || isInheritedWl
                val hasProtectedInside = !isAnyWl && WhitelistPathMatcher.containsProtectedDescendant(
                    folderPath = normPath,
                    whitelistedFolderPaths = whitelistedFolderPaths,
                    whitelistedFilePaths = whitelistedFilePaths
                )
                folder.copy(
                    isSelectedForDeletion = !isAnyWl && (normPath in selectedFolders),
                    isDirectlyWhitelisted = isDirectWl,
                    isInheritedWhitelisted = isInheritedWl,
                    hasProtectedInside = hasProtectedInside
                )
            }
            .let { list ->
                when (sortOption) {
                    FileSortOption.SIZE_DESC -> list.sortedWith(
                        compareByDescending<BrowserFolderItem> { if (it.isCalculating) -1L else it.sizeBytes }
                            .thenBy { it.name.lowercase() }
                    )
                    FileSortOption.SIZE_ASC -> list.sortedWith(
                        compareBy<BrowserFolderItem> { if (it.isCalculating) Long.MAX_VALUE else it.sizeBytes }
                            .thenBy { it.name.lowercase() }
                    )
                    FileSortOption.DATE_DESC -> list.sortedByDescending { it.lastModified }
                    FileSortOption.DATE_ASC -> list.sortedBy { it.lastModified }
                    FileSortOption.NAME_ASC -> list.sortedBy { it.name.lowercase() }
                    FileSortOption.NAME_DESC -> list.sortedByDescending { it.name.lowercase() }
                }
            }

        val hydratedFiles = raw.files
            .filter { q.isEmpty() || it.name.contains(q, ignoreCase = true) }
            .map { file ->
                val isWl = (file.path in whitelistedFilePaths) ||
                    WhitelistPathMatcher.isPathProtectedByFolder(file.path, whitelistedFolderPaths)
                file.copy(
                    isWhitelisted = isWl,
                    isMarkedForDeletion = !isWl && (file.path in markedPaths)
                )
            }
            .let { list ->
                when (sortOption) {
                    FileSortOption.SIZE_DESC -> list.sortedByDescending { it.fileSize }
                    FileSortOption.SIZE_ASC -> list.sortedBy { it.fileSize }
                    FileSortOption.DATE_DESC -> list.sortedByDescending { it.lastModified }
                    FileSortOption.DATE_ASC -> list.sortedBy { it.lastModified }
                    FileSortOption.NAME_ASC -> list.sortedBy { it.name.lowercase() }
                    FileSortOption.NAME_DESC -> list.sortedByDescending { it.name.lowercase() }
                }
            }

        val knownFolderBytes = filteredFolders.sumOf { it.sizeBytes.coerceAtLeast(0L) }
        val fileBytes = hydratedFiles.sumOf { it.fileSize }
        val knownTotalBytes = knownFolderBytes + fileBytes

        val maxFolder = filteredFolders.maxOfOrNull { it.sizeBytes.coerceAtLeast(0L) } ?: 0L
        val maxFile = hydratedFiles.maxOfOrNull { it.fileSize } ?: 0L
        val largestEntry = maxOf(maxFolder, maxFile)

        val selectableFolders = filteredFolders.filterNot { it.isWhitelisted }
        val selectableFiles = hydratedFiles.filterNot { it.isWhitelisted }
        val totalSelectableEntries = selectableFolders.size + selectableFiles.size
        val allEntriesSelected = totalSelectableEntries > 0 &&
            selectableFolders.all { it.isSelectedForDeletion } &&
            selectableFiles.all { it.isMarkedForDeletion }

        val breadcrumbs = buildBreadcrumbs(
            volumeRoot = raw.activeVolumeRoot,
            volumeLabel = if (raw.activeVolumeLocation == StorageLocation.EXTERNAL_SD) "SD Card" else "Internal",
            currentPath = raw.currentPath
        )

        val canGoUp = raw.currentPath.isNotEmpty() &&
            raw.activeVolumeRoot.isNotEmpty() &&
            raw.currentPath.trimEnd('/') != raw.activeVolumeRoot.trimEnd('/')

        val isCurrentDirectWl = raw.currentPath.isNotEmpty() &&
            WhitelistPathMatcher.isDirectlyWhitelisted(raw.currentPath, whitelistedFolderPaths)
        val isCurrentInheritedWl = raw.currentPath.isNotEmpty() &&
            WhitelistPathMatcher.isInheritedFromAncestor(raw.currentPath, whitelistedFolderPaths)

        return FolderBrowserState(
            activeVolumeRoot = raw.activeVolumeRoot,
            activeVolumeLocation = raw.activeVolumeLocation,
            activeVolumeLabel = raw.activeVolumeLabel,
            currentPath = raw.currentPath,
            breadcrumbs = breadcrumbs,
            canNavigateUp = canGoUp,
            isInitialLoading = raw.isInitialLoading,
            isUnreadable = raw.isUnreadable,
            isProtectedDirectory = raw.isProtectedDirectory,
            isCurrentFolderDirectlyWhitelisted = isCurrentDirectWl,
            isCurrentFolderInheritedWhitelisted = isCurrentInheritedWl,
            folders = filteredFolders,
            files = hydratedFiles,
            calculatingFolderCount = filteredFolders.count { it.isCalculating },
            knownTotalBytes = knownTotalBytes,
            largestEntryBytes = largestEntry,
            allFolderEntriesSelected = allEntriesSelected,
            selectableFolderEntryCount = totalSelectableEntries
        )
    }

    private fun buildBreadcrumbs(
        volumeRoot: String,
        volumeLabel: String,
        currentPath: String
    ): List<BreadcrumbSegment> {
        if (volumeRoot.isEmpty() || currentPath.isEmpty()) return emptyList()
        val cleanRoot = volumeRoot.trimEnd('/')
        val cleanCurrent = currentPath.trimEnd('/')
        val segments = mutableListOf(BreadcrumbSegment(label = volumeLabel, path = cleanRoot))

        if (cleanCurrent.startsWith("$cleanRoot/")) {
            val rel = cleanCurrent.removePrefix("$cleanRoot/")
            var acc = cleanRoot
            rel.split('/').filter { it.isNotEmpty() }.forEach { part ->
                acc = "$acc/$part"
                segments.add(BreadcrumbSegment(label = part, path = acc))
            }
        }
        return segments
    }

    private data class RawBrowserSnapshot(
        val activeVolumeRoot: String = "",
        val activeVolumeLocation: StorageLocation = StorageLocation.INTERNAL,
        val activeVolumeLabel: String = "Memori Internal",
        val currentPath: String = "",
        val folders: List<BrowserFolderItem> = emptyList(),
        val files: List<FileEntity> = emptyList(),
        val isInitialLoading: Boolean = false,
        val isProtectedDirectory: Boolean = false,
        val isUnreadable: Boolean = false
    )

    private data class DbSelectionBundle(
        val markedFiles: List<FileEntity>,
        val markedPaths: Set<String>,
        val whitelistedFilePaths: Set<String>,
        val whitelistedFolderPaths: Set<String>,
        val selectedFolders: Map<String, SelectedFolderTarget>,
        val privilegeMode: PrivilegeMode,
        val volumes: List<StorageVolumeInfo>
    )

    private data class IndexModeBundle(
        val viewMode: ExplorerViewMode,
        val filter: ExplorerFilter,
        val files: List<FileEntity>,
        val yearMonths: List<YearMonthSummaryProjection>
    )
}
