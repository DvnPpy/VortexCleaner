package com.vortex.cleaner.core.storage

import com.vortex.cleaner.core.di.IoDispatcher
import com.vortex.cleaner.core.shell.ElevatedShellExecutor
import com.vortex.cleaner.data.local.entity.FileEntity
import com.vortex.cleaner.data.local.entity.PrivilegeMode
import com.vortex.cleaner.data.local.entity.StorageLocation
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

data class FolderSizeSnapshot(
    val totalBytes: Long,
    val fileCount: Int,
    val subfolderCount: Int,
    val computedAtMs: Long = System.currentTimeMillis()
)

data class BrowserFolderItem(
    val path: String,
    val name: String,
    val storageLocation: StorageLocation,
    val lastModified: Long,
    val sizeBytes: Long = -1L,
    val fileCount: Int = -1,
    val subfolderCount: Int = 0,
    val isCalculating: Boolean = true,
    val isProtected: Boolean = false,
    val isSelectedForDeletion: Boolean = false,
    val isDirectlyWhitelisted: Boolean = false,
    val isInheritedWhitelisted: Boolean = false,
    val hasProtectedInside: Boolean = false
) {
    val isWhitelisted: Boolean
        get() = isDirectlyWhitelisted || isInheritedWhitelisted
}

data class DirectoryListingResult(
    val currentPath: String,
    val folders: List<BrowserFolderItem>,
    val files: List<FileEntity>,
    val isProtectedDirectory: Boolean = false,
    val isUnreadable: Boolean = false
)

/**
 * Engine penjelajah folder langsung bergaya WizTree:
 * - Membaca daftar folder & file seketika (non-blocking) dari penyimpanan Internal maupun SD Card.
 * - Menghitung ukuran asli tiap subfolder secara asinkron di latar belakang dengan caching & cancellation cepat
 *   sehingga pengguna bebas berpindah ke folder lain sambil melihat animasi loading pada folder yang masih dibaca.
 * - Mendukung fallback otomatis ke ElevatedShellExecutor (Root/Shizuku) untuk folder terproteksi seperti Android/data.
 */
@Singleton
class DirectoryBrowserEngine @Inject constructor(
    private val elevatedShellExecutor: ElevatedShellExecutor,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher
) {

    private val folderSizeCache = ConcurrentHashMap<String, FolderSizeSnapshot>()

    fun getCachedFolderSize(folderPath: String): FolderSizeSnapshot? = folderSizeCache[folderPath]

    fun invalidateAllCache() {
        folderSizeCache.clear()
    }

    fun invalidateCacheForPaths(paths: Collection<String>) {
        if (paths.isEmpty()) {
            folderSizeCache.clear()
            return
        }
        paths.forEach { rawPath ->
            var current: File? = File(rawPath)
            while (current != null) {
                folderSizeCache.remove(current.absolutePath)
                current = current.parentFile
            }
        }
    }

    suspend fun listDirectoryImmediate(
        dirPath: String,
        storageLocation: StorageLocation
    ): DirectoryListingResult = withContext(ioDispatcher) {
        val dir = File(dirPath)
        val isProtected = isAndroidProtectedPath(dirPath)

        val directChildren = runCatching { dir.listFiles() }.getOrNull()

        if (directChildren != null) {
            val folders = ArrayList<BrowserFolderItem>()
            val files = ArrayList<FileEntity>()

            for (child in directChildren) {
                ensureActive()
                val childPath = child.absolutePath
                if (child.isDirectory) {
                    val cached = folderSizeCache[childPath]
                    folders.add(
                        BrowserFolderItem(
                            path = childPath,
                            name = child.name,
                            storageLocation = storageLocation,
                            lastModified = child.lastModified(),
                            sizeBytes = cached?.totalBytes ?: -1L,
                            fileCount = cached?.fileCount ?: -1,
                            subfolderCount = cached?.subfolderCount ?: 0,
                            isCalculating = cached == null,
                            isProtected = isAndroidProtectedPath(childPath)
                        )
                    )
                } else if (child.isFile) {
                    files.add(
                        FileEntity.fromFileAttributes(
                            absolutePath = childPath,
                            name = child.name,
                            sizeBytes = child.length(),
                            lastModifiedEpochMs = child.lastModified(),
                            storageLocation = storageLocation
                        )
                    )
                }
            }

            // Jika folder Android/data atau obb terlihat kosong oleh Java File API namun Root/Shizuku aktif, gunakan shell
            if (isProtected && folders.isEmpty() && files.isEmpty() &&
                elevatedShellExecutor.privilegeMode.value != PrivilegeMode.STANDARD
            ) {
                return@withContext listDirectoryViaShell(dirPath, storageLocation)
            }

            return@withContext DirectoryListingResult(
                currentPath = dirPath,
                folders = folders,
                files = files,
                isProtectedDirectory = isProtected,
                isUnreadable = false
            )
        }

        // Fallback ke Shizuku/Root jika directory tidak dapat dibaca Java File API
        if (elevatedShellExecutor.privilegeMode.value != PrivilegeMode.STANDARD) {
            return@withContext listDirectoryViaShell(dirPath, storageLocation)
        }

        DirectoryListingResult(
            currentPath = dirPath,
            folders = emptyList(),
            files = emptyList(),
            isProtectedDirectory = isProtected,
            isUnreadable = true
        )
    }

    private suspend fun listDirectoryViaShell(
        dirPath: String,
        storageLocation: StorageLocation
    ): DirectoryListingResult {
        val rawEntries = elevatedShellExecutor.listDirectChildrenElevated(dirPath)
        val folders = ArrayList<BrowserFolderItem>()
        val files = ArrayList<FileEntity>()

        for (entry in rawEntries) {
            val name = entry.absolutePath.substringAfterLast('/')
            if (name.isEmpty()) continue
            if (entry.isDirectory) {
                val cached = folderSizeCache[entry.absolutePath]
                folders.add(
                    BrowserFolderItem(
                        path = entry.absolutePath,
                        name = name,
                        storageLocation = storageLocation,
                        lastModified = entry.lastModifiedEpochMs,
                        sizeBytes = cached?.totalBytes ?: -1L,
                        fileCount = cached?.fileCount ?: -1,
                        subfolderCount = cached?.subfolderCount ?: 0,
                        isCalculating = cached == null,
                        isProtected = true
                    )
                )
            } else {
                files.add(
                    FileEntity.fromFileAttributes(
                        absolutePath = entry.absolutePath,
                        name = name,
                        sizeBytes = entry.sizeBytes,
                        lastModifiedEpochMs = entry.lastModifiedEpochMs,
                        storageLocation = storageLocation
                    )
                )
            }
        }

        return DirectoryListingResult(
            currentPath = dirPath,
            folders = folders,
            files = files,
            isProtectedDirectory = isAndroidProtectedPath(dirPath),
            isUnreadable = false
        )
    }

    /**
     * Menghitung ukuran rekursif total (byte), jumlah file, dan jumlah subfolder dari suatu direktori
     * secara iteratif (aman anti StackOverflow, cek cancel tiap 128 item) dan menyimpan hasilnya ke cache.
     */
    suspend fun computeFolderSize(
        folderPath: String,
        isProtected: Boolean = isAndroidProtectedPath(folderPath)
    ): FolderSizeSnapshot = withContext(ioDispatcher) {
        folderSizeCache[folderPath]?.let { return@withContext it }

        val rootDir = File(folderPath)
        val initialChildren = runCatching { rootDir.listFiles() }.getOrNull()

        val snapshot = if (initialChildren != null && !(isProtected && initialChildren.isEmpty() && elevatedShellExecutor.privilegeMode.value != PrivilegeMode.STANDARD)) {
            var totalBytes = 0L
            var fileCount = 0
            var subfolderCount = 0
            var visited = 0

            val visitedCanonicalDirs = HashSet<String>(64)
            runCatching { rootDir.canonicalPath }.getOrNull()?.let { visitedCanonicalDirs.add(it) }

            val stack = ArrayDeque<File>(64)
            for (child in initialChildren) {
                if (child.isDirectory) {
                    val canonical = runCatching { child.canonicalPath }.getOrNull()
                    if (canonical == null || visitedCanonicalDirs.add(canonical)) {
                        subfolderCount++
                        stack.addLast(child)
                    }
                } else if (child.isFile) {
                    fileCount++
                    totalBytes += runCatching { child.length() }.getOrDefault(0L)
                }
            }

            while (stack.isNotEmpty()) {
                visited++
                if (visited and 127 == 0) {
                    ensureActive()
                }
                val current = stack.removeLast()
                val children = runCatching { current.listFiles() }.getOrNull() ?: continue
                for (child in children) {
                    if (child.isDirectory) {
                        val canonical = runCatching { child.canonicalPath }.getOrNull()
                        if (canonical == null || visitedCanonicalDirs.add(canonical)) {
                            subfolderCount++
                            stack.addLast(child)
                        }
                    } else if (child.isFile) {
                        fileCount++
                        totalBytes += runCatching { child.length() }.getOrDefault(0L)
                    }
                }
            }

            FolderSizeSnapshot(
                totalBytes = totalBytes,
                fileCount = fileCount,
                subfolderCount = subfolderCount
            )
        } else if (elevatedShellExecutor.privilegeMode.value != PrivilegeMode.STANDARD) {
            val elevatedBytes = elevatedShellExecutor.computeDirectorySizeElevated(folderPath) ?: 0L
            FolderSizeSnapshot(
                totalBytes = elevatedBytes,
                fileCount = -1,
                subfolderCount = 0
            )
        } else {
            FolderSizeSnapshot(
                totalBytes = 0L,
                fileCount = 0,
                subfolderCount = 0
            )
        }

        folderSizeCache[folderPath] = snapshot
        snapshot
    }

    private fun isAndroidProtectedPath(path: String): Boolean {
        return path.contains("/Android/data") || path.contains("/Android/obb")
    }
}
