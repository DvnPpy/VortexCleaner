package com.vortex.cleaner.core.selection

import com.vortex.cleaner.core.di.DefaultDispatcher
import com.vortex.cleaner.data.local.dao.FileDao
import com.vortex.cleaner.data.local.dao.WhitelistedFolderDao
import com.vortex.cleaner.data.local.entity.FileEntity
import com.vortex.cleaner.data.local.entity.MediaMetadata
import com.vortex.cleaner.data.local.entity.WhitelistPathMatcher
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

enum class AutoSelectScope {
    EXACT_DUPLICATES,
    SIMILAR_PHOTOS,
    AUTO_DOWNLOAD_PATTERNS,
    CACHE_AND_LOGS,
    ALL_SMART
}

enum class DuplicateSelectionStrategy(
    val shortLabel: String,
    val keepDescription: String
) {
    SMART_AUTO("Otomatis", "pertahankan salinan terbaik"),
    OLDEST("Terlama", "pertahankan berkas terbaru"),
    NEWEST("Terbaru", "pertahankan berkas terlama"),
    LARGEST("Terbesar", "pertahankan berkas terkecil"),
    SMALLEST("Terkecil", "pertahankan berkas terbesar")
}

data class SmartSelectionResult(
    val markedCount: Int,
    val markedBytes: Long,
    val keptCount: Int
)

@Singleton
class SmartAutoSelectEngine @Inject constructor(
    private val fileDao: FileDao,
    private val whitelistedFolderDao: WhitelistedFolderDao,
    @DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher
) {
    companion object {
        private val DUPLICATE_SUFFIX_REGEX = Regex(".*(\\s*\\([0-9]+\\)|_[0-9]+|(?i)(_copy|-copy|\\scopy))\\.[a-zA-Z0-9]+$")
    }

    /**
     * Menandai file untuk dihapus berdasarkan scope dan strategi pemilihan:
     * - SMART_AUTO: pertahankan 1 salinan terbaik (DCIM/Kamera/resolusi tertinggi).
     * - OLDEST: pilih berkas terlama (pertahankan 1 berkas terbaru di tiap grup).
     * - NEWEST: pilih berkas terbaru (pertahankan 1 berkas terlama di tiap grup).
     * - LARGEST: pilih berkas terbesar (pertahankan 1 berkas terkecil di tiap grup).
     * - SMALLEST: pilih berkas terkecil (pertahankan 1 berkas terbesar di tiap grup).
     *
     * ATURAN MUTLAK: File dengan `isWhitelisted == true` ATAU berada di dalam folder Whitelist tidak akan pernah ditandai.
     */
    suspend fun autoSelect(
        scope: AutoSelectScope,
        strategy: DuplicateSelectionStrategy = DuplicateSelectionStrategy.SMART_AUTO
    ): SmartSelectionResult = withContext(defaultDispatcher) {
        val whitelistedFolders = whitelistedFolderDao.getAllPathsSnapshot()
        fun FileEntity.isProtected(): Boolean =
            isWhitelisted || WhitelistPathMatcher.isPathProtectedByFolder(path, whitelistedFolders)

        val scopePathsToReset = HashSet<String>()
        val pathsToMark = LinkedHashMap<String, Long>()
        var keptCount = 0

        if (scope == AutoSelectScope.EXACT_DUPLICATES || scope == AutoSelectScope.ALL_SMART) {
            val allDuplicates = fileDao.getConfirmedExactDuplicatesSnapshot()
            val groups = allDuplicates.groupBy { it.fullHash.orEmpty() }
                .filterKeys { it.isNotEmpty() }

            groups.values.forEach { rawGroup ->
                val unlocked = rawGroup.filterNot { it.isProtected() }
                unlocked.forEach { scopePathsToReset.add(it.path) }

                val hasWhitelistedCopy = rawGroup.size > unlocked.size
                if (hasWhitelistedCopy) {
                    // Sudah ada salinan yang dikunci Whitelist, maka salinan non-whitelist aman ditandai
                    keptCount += (rawGroup.size - unlocked.size)
                    unlocked.forEach { candidate ->
                        pathsToMark[candidate.path] = candidate.fileSize
                    }
                } else if (unlocked.size > 1) {
                    val toKeep = pickFileToKeepByStrategy(
                        groupFiles = unlocked,
                        strategy = strategy,
                        isSimilarMode = false,
                        metadataMap = emptyMap()
                    )
                    keptCount++
                    unlocked.forEach { candidate ->
                        if (candidate.path != toKeep.path) {
                            pathsToMark[candidate.path] = candidate.fileSize
                        }
                    }
                }
            }
        }

        if (scope == AutoSelectScope.SIMILAR_PHOTOS || scope == AutoSelectScope.ALL_SMART) {
            val allSimilar = fileDao.getSimilarMediaFilesSnapshot()
            val metadataMap = fileDao.getMediaMetadataForPaths(allSimilar.map { it.path })
                .associateBy { it.filePath }

            val groups = allSimilar.groupBy { it.similarGroupId.orEmpty() }
                .filterKeys { it.isNotEmpty() }

            groups.values.forEach { rawGroup ->
                val unlocked = rawGroup.filterNot { it.isProtected() }
                unlocked.forEach { scopePathsToReset.add(it.path) }

                val hasWhitelistedCopy = rawGroup.size > unlocked.size
                if (hasWhitelistedCopy) {
                    keptCount += (rawGroup.size - unlocked.size)
                    unlocked.forEach { candidate ->
                        pathsToMark[candidate.path] = candidate.fileSize
                    }
                } else if (unlocked.size > 1) {
                    val toKeep = pickFileToKeepByStrategy(
                        groupFiles = unlocked,
                        strategy = strategy,
                        isSimilarMode = true,
                        metadataMap = metadataMap
                    )
                    keptCount++
                    unlocked.forEach { candidate ->
                        if (candidate.path != toKeep.path) {
                            pathsToMark[candidate.path] = candidate.fileSize
                        }
                    }
                }
            }
        }

        if (scope == AutoSelectScope.AUTO_DOWNLOAD_PATTERNS || scope == AutoSelectScope.ALL_SMART) {
            val autoDownloadFiles = fileDao.getAutoDownloadFilesSnapshot()
                .filterNot { it.isProtected() }
            autoDownloadFiles.forEach { scopePathsToReset.add(it.path) }

            val selectedAuto = when (strategy) {
                DuplicateSelectionStrategy.SMART_AUTO -> autoDownloadFiles
                DuplicateSelectionStrategy.OLDEST -> pickHalfBy(autoDownloadFiles, compareBy<FileEntity> { it.lastModified }.thenByDescending { it.fileSize })
                DuplicateSelectionStrategy.NEWEST -> pickHalfBy(autoDownloadFiles, compareByDescending<FileEntity> { it.lastModified }.thenByDescending { it.fileSize })
                DuplicateSelectionStrategy.LARGEST -> pickHalfBy(autoDownloadFiles, compareByDescending<FileEntity> { it.fileSize }.thenBy { it.lastModified })
                DuplicateSelectionStrategy.SMALLEST -> pickHalfBy(autoDownloadFiles, compareBy<FileEntity> { it.fileSize }.thenBy { it.lastModified })
            }
            selectedAuto.forEach { file ->
                pathsToMark[file.path] = file.fileSize
            }
        }

        if (scope == AutoSelectScope.CACHE_AND_LOGS || scope == AutoSelectScope.ALL_SMART) {
            val junkFiles = fileDao.getCacheAndLogFilesSnapshot()
                .filterNot { it.isProtected() }
            junkFiles.forEach { file ->
                pathsToMark[file.path] = file.fileSize
            }
        }

        // Reset tanda sebelumnya pada scope ini agar ganti strategi (mis. Terlama -> Terbaru) tidak menumpuk semua berkas!
        if (scopePathsToReset.isNotEmpty()) {
            fileDao.bulkUpdateDeletionMarks(scopePathsToReset.toList(), marked = false)
        }
        if (pathsToMark.isNotEmpty()) {
            fileDao.bulkUpdateDeletionMarks(pathsToMark.keys.toList(), marked = true)
        }

        SmartSelectionResult(
            markedCount = pathsToMark.size,
            markedBytes = pathsToMark.values.sum(),
            keptCount = keptCount
        )
    }

    private fun pickHalfBy(
        files: List<FileEntity>,
        comparator: Comparator<FileEntity>
    ): List<FileEntity> {
        if (files.isEmpty()) return emptyList()
        val takeCount = ((files.size + 1) / 2).coerceAtLeast(1)
        return files.sortedWith(comparator).take(takeCount)
    }

    private fun pickFileToKeepByStrategy(
        groupFiles: List<FileEntity>,
        strategy: DuplicateSelectionStrategy,
        isSimilarMode: Boolean,
        metadataMap: Map<String, MediaMetadata>
    ): FileEntity {
        return when (strategy) {
            DuplicateSelectionStrategy.SMART_AUTO -> {
                if (isSimilarMode) {
                    pickBestSimilarPhotoToKeep(groupFiles, metadataMap)
                } else {
                    pickBestExactDuplicateToKeep(groupFiles)
                }
            }
            // Pilih Terlama -> pertahankan 1 berkas TERBARU
            DuplicateSelectionStrategy.OLDEST -> groupFiles.maxWith(
                compareBy<FileEntity> { it.lastModified }
                    .thenBy { it.fileSize }
                    .thenBy { scoreExactDuplicatePriority(it) }
            )
            // Pilih Terbaru -> pertahankan 1 berkas TERLAMA
            DuplicateSelectionStrategy.NEWEST -> groupFiles.minWith(
                compareBy<FileEntity> { it.lastModified }
                    .thenByDescending { it.fileSize }
                    .thenByDescending { scoreExactDuplicatePriority(it) }
            )
            // Pilih Terbesar -> pertahankan 1 berkas TERKECIL
            DuplicateSelectionStrategy.LARGEST -> groupFiles.minWith(
                compareBy<FileEntity> { it.fileSize }
                    .thenBy { it.lastModified }
                    .thenByDescending { scoreExactDuplicatePriority(it) }
            )
            // Pilih Terkecil -> pertahankan 1 berkas TERBESAR
            DuplicateSelectionStrategy.SMALLEST -> groupFiles.maxWith(
                compareBy<FileEntity> { it.fileSize }
                    .thenByDescending { it.lastModified }
                    .thenBy { scoreExactDuplicatePriority(it) }
            )
        }
    }

    /**
     * Memilih 1 file terbaik untuk DIPERTAHANKAN pada grup duplikat persis:
     * 1. Prioritas berada di folder DCIM/Camera atau DCIM.
     * 2. Nama bersih tanpa pola `(1)`, `_1`, `_copy` dan bukan pola auto-download.
     * 3. Panjang nama file paling pendek.
     * 4. `lastModified` paling awal (salinan asli pertama).
     */
    fun pickBestExactDuplicateToKeep(groupFiles: List<FileEntity>): FileEntity {
        return groupFiles.minWith(
            compareByDescending<FileEntity> { scoreExactDuplicatePriority(it) }
                .thenBy { it.name.length }
                .thenBy { it.lastModified }
                .thenBy { it.path.length }
        )
    }

    private fun scoreExactDuplicatePriority(file: FileEntity): Int {
        var score = 0
        val lowerPath = file.path.lowercase(Locale.ROOT)
        if (lowerPath.contains("/dcim/camera/")) score += 1000
        else if (lowerPath.contains("/dcim/")) score += 500
        else if (lowerPath.contains("/pictures/") && !lowerPath.contains("whatsapp") && !lowerPath.contains("telegram")) score += 200

        if (!file.isAutoDownloadPattern) score += 300
        if (!DUPLICATE_SUFFIX_REGEX.matches(file.name)) score += 200
        if (lowerPath.contains("/sent/")) score -= 400
        return score
    }

    /**
     * Memilih 1 foto terbaik untuk DIPERTAHANKAN pada grup foto serupa (pHash):
     * 1. `isCameraOriginal == true` diprioritaskan.
     * 2. Resolusi (width * height) tertinggi.
     * 3. Ukuran file (`fileSize`) terbesar.
     * 4. `lastModified` paling awal.
     */
    fun pickBestSimilarPhotoToKeep(
        groupFiles: List<FileEntity>,
        metadataMap: Map<String, MediaMetadata>
    ): FileEntity {
        return groupFiles.minWith(
            compareByDescending<FileEntity> { metadataMap[it.path]?.isCameraOriginal == true }
                .thenByDescending {
                    val meta = metadataMap[it.path]
                    if (meta != null) meta.width.toLong() * meta.height.toLong() else 0L
                }
                .thenByDescending { it.fileSize }
                .thenByDescending { if (it.path.lowercase(Locale.ROOT).contains("/dcim/camera/")) 1 else 0 }
                .thenBy { it.lastModified }
        )
    }
}
