package com.vortex.cleaner.core.scanner

import android.media.MediaMetadataRetriever
import android.webkit.MimeTypeMap
import androidx.exifinterface.media.ExifInterface
import com.vortex.cleaner.core.di.IoDispatcher
import com.vortex.cleaner.core.shell.ElevatedShellExecutor
import com.vortex.cleaner.core.storage.StorageVolumeHelper
import com.vortex.cleaner.data.local.dao.FileDao
import com.vortex.cleaner.data.local.dao.WhitelistedFolderDao
import com.vortex.cleaner.data.local.entity.FileCategory
import com.vortex.cleaner.data.local.entity.FileEntity
import com.vortex.cleaner.data.local.entity.MediaMetadata
import com.vortex.cleaner.data.local.entity.PrivilegeMode
import com.vortex.cleaner.data.local.entity.StorageLocation
import com.vortex.cleaner.data.local.entity.WhitelistPathMatcher
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

enum class StorageScanScope(val label: String) {
    MIXED("Campuran (Internal + SD)"),
    INTERNAL("Internal Saja"),
    EXTERNAL_SD("Eksternal (SD) Saja")
}

data class DeepScanConfig(
    val storageScope: StorageScanScope = StorageScanScope.MIXED,
    val scanFiles: Boolean = true,
    val scanProtectedDirs: Boolean = true,
    val extractMediaMetadata: Boolean = true,
    val detectExactDuplicates: Boolean = true,
    val detectSimilarPhotos: Boolean = true,
    val scanInstalledApps: Boolean = true
)

enum class ScanPhase(val title: String) {
    IDLE("Siap"),
    INDEXING_STORAGE("Memindai Penyimpanan"),
    INDEXING_PROTECTED("Memindai Direktori Terproteksi"),
    EXTRACTING_METADATA("Mengekstrak Metadata Media"),
    HASHING_PARTIAL("Deteksi Duplikat (Tahap 1: Hash 4KB)"),
    HASHING_FULL("Deteksi Duplikat (Tahap 2: Hash Penuh)"),
    COMPUTING_PHASH("Menganalisis Kemiripan Foto (pHash)"),
    CLUSTERING_SIMILAR("Mengelompokkan Foto Serupa"),
    SCANNING_APPS("Memindai Penggunaan Aplikasi"),
    SAVING_SUMMARY("Menyimpan Ringkasan"),
    CLEANING_CACHE("Membersihkan Cache Sistem & Aplikasi"),
    DELETING_FILES("Menghapus File Terpilih"),
    MOVING_FILES("Memindahkan File Terpilih"),
    COMPLETED("Selesai"),
    CANCELLED("Dibatalkan"),
    ERROR("Terjadi Kesalahan")
}

data class ScanProgress(
    val phase: ScanPhase = ScanPhase.IDLE,
    val message: String = "",
    val processedFiles: Int = 0,
    val totalFiles: Int = 0,
    val scannedBytes: Long = 0L,
    val currentPath: String = "",
    val progressFraction: Float = 0f,
    val isRunning: Boolean = false,
    val isIndeterminate: Boolean = false,
    val errorMessage: String? = null
)

data class ScanIndexResult(
    val totalFiles: Int,
    val totalBytes: Long,
    val privilegeMode: PrivilegeMode,
    val durationMs: Long
)

@Singleton
class FileScannerEngine @Inject constructor(
    private val fileDao: FileDao,
    private val whitelistedFolderDao: WhitelistedFolderDao,
    private val elevatedShellExecutor: ElevatedShellExecutor,
    private val storageVolumeHelper: StorageVolumeHelper,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher
) {
    companion object {
        private const val WALK_CONCURRENCY = 8
        private const val METADATA_CONCURRENCY = 6
        private const val METADATA_BATCH_SIZE = 200
        private const val PROGRESS_EMIT_INTERVAL_MS = 180L
        private const val MAX_METADATA_FILES = 6000
    }

    // Melacak file & folder yang dihapus pengguna secara paralel SAAT scan masih berjalan agar tidak di-insert ulang
    private val concurrentlyDeletedPaths = ConcurrentHashMap.newKeySet<String>()
    private val concurrentlyDeletedFolderPrefixes = ConcurrentHashMap.newKeySet<String>()

    fun notifyFilesDeletedDuringScan(paths: Collection<String>) {
        concurrentlyDeletedPaths.addAll(paths)
    }

    fun notifyFolderDeletedDuringScan(folderPath: String) {
        val norm = WhitelistPathMatcher.normalize(folderPath)
        concurrentlyDeletedFolderPrefixes.add("$norm/")
    }

    private fun isConcurrentlyDeleted(path: String): Boolean {
        if (path in concurrentlyDeletedPaths) return true
        return concurrentlyDeletedFolderPrefixes.any { prefix -> path.startsWith(prefix) }
    }

    suspend fun scanStorage(
        config: DeepScanConfig = DeepScanConfig(),
        onProgress: (ScanProgress) -> Unit = {}
    ): ScanIndexResult = withContext(ioDispatcher) {
        val startMs = System.currentTimeMillis()
        concurrentlyDeletedPaths.clear()
        concurrentlyDeletedFolderPrefixes.clear()

        val activeMode = elevatedShellExecutor.detectAndRefreshPrivilegeMode()
        val whitelistedPaths = fileDao.getWhitelistedPaths().toHashSet()
        val whitelistedFolderPaths = whitelistedFolderDao.getAllPathsSnapshot()

        val mountedVolumes = storageVolumeHelper.getAllMountedVolumes()
        val targetVolumes = when (config.storageScope) {
            StorageScanScope.INTERNAL -> mountedVolumes.filter { it.location == StorageLocation.INTERNAL }
            StorageScanScope.EXTERNAL_SD -> mountedVolumes.filter { it.location == StorageLocation.EXTERNAL_SD }
            StorageScanScope.MIXED -> mountedVolumes
        }

        if (targetVolumes.isEmpty()) {
            return@withContext ScanIndexResult(0, 0L, activeMode, System.currentTimeMillis() - startMs)
        }

        val indexedMap = ConcurrentHashMap<String, FileEntity>(4096)
        val fileCounter = AtomicInteger(0)
        val byteCounter = AtomicLong(0L)
        val lastEmitMs = AtomicLong(0L)

        fun emitThrottled(phase: ScanPhase, currentPath: String, force: Boolean = false) {
            val now = System.currentTimeMillis()
            val prev = lastEmitMs.get()
            if (force || (now - prev >= PROGRESS_EMIT_INTERVAL_MS && lastEmitMs.compareAndSet(prev, now))) {
                onProgress(
                    ScanProgress(
                        phase = phase,
                        message = "${phase.title} (${config.storageScope.label})",
                        processedFiles = fileCounter.get(),
                        totalFiles = 0,
                        scannedBytes = byteCounter.get(),
                        currentPath = currentPath,
                        progressFraction = 0f,
                        isRunning = true,
                        isIndeterminate = true
                    )
                )
            }
        }

        val walkSemaphore = Semaphore(WALK_CONCURRENCY)
        val visitedCanonicalDirs = ConcurrentHashMap.newKeySet<String>()
        val skipProtectedInStandardWalk = config.scanProtectedDirs && activeMode != PrivilegeMode.STANDARD

        for (volume in targetVolumes) {
            ensureActive()
            val rootDir = File(volume.rootPath)
            if (!rootDir.exists() || !rootDir.isDirectory) continue
            runCatching { rootDir.canonicalPath }.getOrNull()?.let { visitedCanonicalDirs.add(it) }

            val protectedDataPath = "${volume.rootPath}/Android/data"
            val protectedObbPath = "${volume.rootPath}/Android/obb"

            emitThrottled(ScanPhase.INDEXING_STORAGE, volume.rootPath, force = true)

            val topChildren = runCatching { rootDir.listFiles()?.toList() }.getOrNull().orEmpty()
            coroutineScope {
                topChildren.filter { it.isFile }.forEach { file ->
                    ensureActive()
                    addStandardFile(file, volume.location, whitelistedPaths, whitelistedFolderPaths, indexedMap, fileCounter, byteCounter)
                }

                topChildren.filter { it.isDirectory }.map { dir ->
                    async(ioDispatcher) {
                        walkSemaphore.withPermit {
                            walkDirectoryIterative(
                                startDir = dir,
                                location = volume.location,
                                skipPaths = if (skipProtectedInStandardWalk) {
                                    setOf(protectedDataPath, protectedObbPath)
                                } else {
                                    emptySet()
                                },
                                visitedCanonicalDirs = visitedCanonicalDirs,
                                whitelistedPaths = whitelistedPaths,
                                whitelistedFolderPaths = whitelistedFolderPaths,
                                indexedMap = indexedMap,
                                fileCounter = fileCounter,
                                byteCounter = byteCounter,
                                onDirectoryVisited = { path ->
                                    emitThrottled(ScanPhase.INDEXING_STORAGE, path)
                                }
                            )
                        }
                    }
                }.awaitAll()
            }

            // Elevated scan untuk /Android/data dan /Android/obb bila diaktifkan & Root/Shizuku tersedia
            if (config.scanProtectedDirs && activeMode != PrivilegeMode.STANDARD) {
                emitThrottled(ScanPhase.INDEXING_PROTECTED, protectedDataPath, force = true)
                for (target in listOf(protectedDataPath, protectedObbPath)) {
                    ensureActive()
                    val rawEntries = elevatedShellExecutor.listFilesElevated(target)
                    for (entry in rawEntries) {
                        ensureActive()
                        if (entry.isDirectory || isConcurrentlyDeleted(entry.absolutePath)) continue
                        val name = entry.absolutePath.substringAfterLast('/')
                        if (name.isEmpty()) continue
                        val protectedByWhitelist = whitelistedPaths.contains(entry.absolutePath) ||
                            WhitelistPathMatcher.isPathProtectedByFolder(entry.absolutePath, whitelistedFolderPaths)
                        val entity = FileEntity.fromFileAttributes(
                            absolutePath = entry.absolutePath,
                            name = name,
                            sizeBytes = entry.sizeBytes,
                            lastModifiedEpochMs = entry.lastModifiedEpochMs,
                            isWhitelisted = protectedByWhitelist,
                            storageLocation = volume.location
                        )
                        val previous = indexedMap.put(entity.path, entity)
                        if (previous == null) {
                            fileCounter.incrementAndGet()
                            byteCounter.addAndGet(entity.fileSize)
                        }
                        emitThrottled(ScanPhase.INDEXING_PROTECTED, entity.path)
                    }
                }
            }
        }

        ensureActive()

        // Pastikan file/folder yang dihapus pengguna secara paralel selama scan tidak ikut disimpan
        val allEntities = indexedMap.values.filterNot { isConcurrentlyDeleted(it.path) }

        // Hapus indeks hanya pada scope memori yang dipindai agar data memori lain tetap aman
        when (config.storageScope) {
            StorageScanScope.MIXED -> fileDao.clearAllIndex()
            StorageScanScope.INTERNAL -> fileDao.deleteByStorageLocation(StorageLocation.INTERNAL)
            StorageScanScope.EXTERNAL_SD -> fileDao.deleteByStorageLocation(StorageLocation.EXTERNAL_SD)
        }
        fileDao.insertFilesInBatches(allEntities, batchSize = 500)

        // Ekstrak MediaMetadata hanya jika dicentang di checklist
        if (config.extractMediaMetadata) {
            val mediaCandidates = allEntities
                .filter {
                    it.category == FileCategory.IMAGES ||
                        it.category == FileCategory.VIDEOS ||
                        it.category == FileCategory.AUDIO
                }
                .sortedByDescending { it.lastModified }
                .take(MAX_METADATA_FILES)

            if (mediaCandidates.isNotEmpty()) {
                extractAndSaveMediaMetadata(
                    candidates = mediaCandidates,
                    totalIndexedBytes = byteCounter.get(),
                    onProgress = onProgress
                )
            }
        }

        ScanIndexResult(
            totalFiles = allEntities.size,
            totalBytes = allEntities.sumOf { it.fileSize },
            privilegeMode = activeMode,
            durationMs = System.currentTimeMillis() - startMs
        )
    }

    private suspend fun walkDirectoryIterative(
        startDir: File,
        location: StorageLocation,
        skipPaths: Set<String>,
        visitedCanonicalDirs: MutableSet<String>,
        whitelistedPaths: Set<String>,
        whitelistedFolderPaths: List<String>,
        indexedMap: ConcurrentHashMap<String, FileEntity>,
        fileCounter: AtomicInteger,
        byteCounter: AtomicLong,
        onDirectoryVisited: (String) -> Unit
    ) = coroutineScope {
        val startCanonical = runCatching { startDir.canonicalPath }.getOrNull()
        if (startCanonical != null && !visitedCanonicalDirs.add(startCanonical)) return@coroutineScope

        val stack = ArrayDeque<File>()
        stack.addLast(startDir)

        while (stack.isNotEmpty()) {
            ensureActive()
            val currentDir = stack.removeLast()
            val currentPath = currentDir.absolutePath
            if (currentPath in skipPaths) continue

            onDirectoryVisited(currentPath)

            val children = runCatching { currentDir.listFiles() }.getOrNull() ?: continue
            for (child in children) {
                ensureActive()
                if (child.isDirectory) {
                    val childPath = child.absolutePath
                    if (childPath !in skipPaths && !isSymlinkLoop(child)) {
                        val childCanonical = runCatching { child.canonicalPath }.getOrNull()
                        if (childCanonical == null || visitedCanonicalDirs.add(childCanonical)) {
                            stack.addLast(child)
                        }
                    }
                } else if (child.isFile) {
                    addStandardFile(child, location, whitelistedPaths, whitelistedFolderPaths, indexedMap, fileCounter, byteCounter)
                }
            }
        }
    }

    private fun isSymlinkLoop(file: File): Boolean {
        return runCatching {
            val canonical = file.canonicalPath
            val absolute = file.absolutePath
            canonical != absolute && absolute.startsWith("$canonical/")
        }.getOrDefault(false)
    }

    private fun addStandardFile(
        file: File,
        location: StorageLocation,
        whitelistedPaths: Set<String>,
        whitelistedFolderPaths: List<String>,
        indexedMap: ConcurrentHashMap<String, FileEntity>,
        fileCounter: AtomicInteger,
        byteCounter: AtomicLong
    ) {
        val path = file.absolutePath
        if (isConcurrentlyDeleted(path)) return
        val size = runCatching { file.length() }.getOrDefault(0L)
        val lastModified = runCatching { file.lastModified() }.getOrDefault(0L)
        val protectedByWhitelist = whitelistedPaths.contains(path) ||
            WhitelistPathMatcher.isPathProtectedByFolder(path, whitelistedFolderPaths)
        val entity = FileEntity.fromFileAttributes(
            absolutePath = path,
            name = file.name,
            sizeBytes = size,
            lastModifiedEpochMs = lastModified,
            isWhitelisted = protectedByWhitelist,
            storageLocation = location
        )
        val prev = indexedMap.put(path, entity)
        if (prev == null) {
            fileCounter.incrementAndGet()
            byteCounter.addAndGet(size)
        }
    }

    private suspend fun extractAndSaveMediaMetadata(
        candidates: List<FileEntity>,
        totalIndexedBytes: Long,
        onProgress: (ScanProgress) -> Unit
    ) = coroutineScope {
        val total = candidates.size
        val processed = AtomicInteger(0)
        val lastEmitMs = AtomicLong(0L)
        val metadataSemaphore = Semaphore(METADATA_CONCURRENCY)

        candidates.chunked(METADATA_BATCH_SIZE).forEach { chunk ->
            ensureActive()
            val extractedBatch = chunk.map { fileEntity ->
                async(ioDispatcher) {
                    metadataSemaphore.withPermit {
                        ensureActive()
                        if (isConcurrentlyDeleted(fileEntity.path)) return@withPermit null
                        val meta = extractSingleMediaMetadata(fileEntity)
                        val done = processed.incrementAndGet()
                        val now = System.currentTimeMillis()
                        val prev = lastEmitMs.get()
                        if (done == total || (now - prev >= PROGRESS_EMIT_INTERVAL_MS && lastEmitMs.compareAndSet(prev, now))) {
                            onProgress(
                                ScanProgress(
                                    phase = ScanPhase.EXTRACTING_METADATA,
                                    message = "Mengekstrak metadata media ($done/$total)",
                                    processedFiles = done,
                                    totalFiles = total,
                                    scannedBytes = totalIndexedBytes,
                                    currentPath = fileEntity.path,
                                    progressFraction = done.toFloat() / total.coerceAtLeast(1),
                                    isRunning = true,
                                    isIndeterminate = false
                                )
                            )
                        }
                        meta
                    }
                }
            }.awaitAll().filterNotNull().filterNot { isConcurrentlyDeleted(it.filePath) }

            if (extractedBatch.isNotEmpty()) {
                // Lindungi dari SQLiteConstraintException (FK) bila pengguna menghapus file tepat saat metadata sedang disimpan
                runCatching {
                    fileDao.insertMediaMetadataList(extractedBatch)
                }.onFailure {
                    for (meta in extractedBatch) {
                        if (!isConcurrentlyDeleted(meta.filePath)) {
                            runCatching { fileDao.insertSingleMediaMetadata(meta) }
                        }
                    }
                }
            }
        }
    }

    private fun extractSingleMediaMetadata(fileEntity: FileEntity): MediaMetadata? {
        val file = File(fileEntity.path)
        if (!file.exists() || !file.canRead()) return null

        val mimeType = MimeTypeMap.getSingleton()
            .getMimeTypeFromExtension(fileEntity.extension.lowercase(Locale.ROOT))
            ?: when (fileEntity.category) {
                FileCategory.IMAGES -> "image/*"
                FileCategory.VIDEOS -> "video/*"
                FileCategory.AUDIO -> "audio/*"
                else -> "application/octet-stream"
            }

        val bucketName = file.parentFile?.name

        return when (fileEntity.category) {
            FileCategory.IMAGES -> extractImageExif(fileEntity, mimeType, bucketName)
            FileCategory.VIDEOS, FileCategory.AUDIO -> extractAvMetadata(fileEntity, mimeType, bucketName)
            else -> null
        }
    }

    private fun extractImageExif(
        fileEntity: FileEntity,
        mimeType: String,
        bucketName: String?
    ): MediaMetadata? {
        return runCatching {
            val exif = ExifInterface(fileEntity.path)
            val width = exif.getAttributeInt(ExifInterface.TAG_IMAGE_WIDTH, 0)
            val height = exif.getAttributeInt(ExifInterface.TAG_IMAGE_LENGTH, 0)
            val orientation = exif.getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
            val model = exif.getAttribute(ExifInterface.TAG_MODEL)?.trim()?.takeIf { it.isNotEmpty() }
            val make = exif.getAttribute(ExifInterface.TAG_MAKE)?.trim()?.takeIf { it.isNotEmpty() }
            val cameraLabel = listOfNotNull(make, model).joinToString(" ").ifBlank { null }

            val lowerPath = fileEntity.path.lowercase(Locale.ROOT)
            val isCameraOriginal = (lowerPath.contains("/dcim/camera") || cameraLabel != null) &&
                !fileEntity.isAutoDownloadPattern

            MediaMetadata(
                filePath = fileEntity.path,
                mimeType = mimeType,
                width = width,
                height = height,
                exifOrientation = orientation,
                cameraModel = cameraLabel,
                bucketDisplayName = bucketName,
                isCameraOriginal = isCameraOriginal
            )
        }.getOrNull()
    }

    private fun extractAvMetadata(
        fileEntity: FileEntity,
        fallbackMimeType: String,
        bucketName: String?
    ): MediaMetadata? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(fileEntity.path)
            val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
            val width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                ?.toIntOrNull() ?: 0
            val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                ?.toIntOrNull() ?: 0
            val bitrate = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)
                ?.toLongOrNull() ?: 0L
            val mime = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE)
                ?: fallbackMimeType

            val isCameraOriginal = fileEntity.path.lowercase(Locale.ROOT).contains("/dcim/camera") &&
                !fileEntity.isAutoDownloadPattern

            MediaMetadata(
                filePath = fileEntity.path,
                mimeType = mime,
                width = width,
                height = height,
                durationMs = duration,
                bitrate = bitrate,
                bucketDisplayName = bucketName,
                isCameraOriginal = isCameraOriginal
            )
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }
}
