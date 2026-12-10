package com.vortex.cleaner.core.storage

import android.content.Context
import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.documentfile.provider.DocumentFile
import com.vortex.cleaner.core.di.IoDispatcher
import com.vortex.cleaner.core.service.SelectedFolderTarget
import com.vortex.cleaner.core.shell.ElevatedShellExecutor
import com.vortex.cleaner.data.local.dao.FileDao
import com.vortex.cleaner.data.local.dao.WhitelistedFolderDao
import com.vortex.cleaner.data.local.entity.FileEntity
import com.vortex.cleaner.data.local.entity.PrivilegeMode
import com.vortex.cleaner.data.local.entity.StorageLocation
import com.vortex.cleaner.data.local.entity.WhitelistPathMatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

enum class MoveDestinationMode {
    AUTO_MIRROR_STRUCTURE, // Otomatis: mempertahankan struktur & tata letak folder persis seperti asalnya
    MANUAL_FOLDER          // Manual: pindahkan ke folder tujuan pilihan pengguna (Internal atau SD Card)
}

data class MoveFilesConfig(
    val mode: MoveDestinationMode = MoveDestinationMode.AUTO_MIRROR_STRUCTURE,
    val targetStorageLocation: StorageLocation = StorageLocation.EXTERNAL_SD,
    val manualFolderPath: String = "",
    val manualTreeUriString: String? = null,
    val preserveSubfoldersInManual: Boolean = false
)

data class MoveFilesResult(
    val movedCount: Int,
    val failedCount: Int,
    val movedBytes: Long,
    val failureReason: String? = null
)

@Singleton
class FileMoveEngine @Inject constructor(
    @ApplicationContext private val context: Context,
    private val fileDao: FileDao,
    private val whitelistedFolderDao: WhitelistedFolderDao,
    private val storageVolumeHelper: StorageVolumeHelper,
    private val elevatedShellExecutor: ElevatedShellExecutor,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher
) {

    private data class MoveTaskItem(
        val file: FileEntity,
        val sourceFolderRootPath: String? = null,
        val sourceFolderName: String? = null
    )

    /**
     * Memindahkan file terpilih dengan mekanisme aman Copy -> Verifikasi Ukuran -> Hapus Sumber -> Sinkron Room DB.
     */
    suspend fun moveFiles(
        files: List<FileEntity>,
        config: MoveFilesConfig,
        onProgress: (processedCount: Int, totalCount: Int, processedBytes: Long, totalBytes: Long, currentFileName: String) -> Unit
    ): MoveFilesResult = moveFilesAndFolders(
        files = files,
        selectedFolders = emptyList(),
        config = config,
        onProgress = onProgress
    )

    /**
     * Memindahkan gabungan File & Folder terpilih sekaligus dengan perlindungan penuh Whitelist:
     * 1. File & folder biasa di Memori Internal maupun Kartu SD Eksternal.
     * 2. File & folder terproteksi Android 11+ (seperti Telegram `/Android/data/...`) via Shizuku/Root.
     * 3. Mode Otomatis (Auto Mirror) & Mode Tujuan Manual (Internal maupun SD Card, via path/Shell/SAF).
     * 4. Folder/file yang masuk Whitelist tidak ikut dipindahkan dan tetap dipertahankan di lokasi asal.
     */
    suspend fun moveFilesAndFolders(
        files: List<FileEntity>,
        selectedFolders: List<SelectedFolderTarget>,
        config: MoveFilesConfig,
        onProgress: (processedCount: Int, totalCount: Int, processedBytes: Long, totalBytes: Long, currentFileName: String) -> Unit
    ): MoveFilesResult = withContext(ioDispatcher) {
        val whitelistedFolders = whitelistedFolderDao.getAllPathsSnapshot()
        val whitelistedFiles = fileDao.getWhitelistedPaths().toHashSet()
        val activePrivilege = elevatedShellExecutor.detectAndRefreshPrivilegeMode()

        // 1. Saring & deduplikasi folder terpilih (abaikan folder yg dikunci Whitelist)
        val topLevelFolders = deduplicateFolders(
            selectedFolders
                .map { it.copy(path = WhitelistPathMatcher.normalize(it.path)) }
                .distinctBy { it.path }
                .filterNot { WhitelistPathMatcher.isPathProtectedByFolder(it.path, whitelistedFolders) }
        )

        val targetRootPath: String? = when (config.mode) {
            MoveDestinationMode.AUTO_MIRROR_STRUCTURE -> {
                if (config.targetStorageLocation == StorageLocation.INTERNAL) {
                    storageVolumeHelper.getInternalRootPath()
                } else {
                    storageVolumeHelper.getPrimaryExternalSdRoot()
                }
            }
            MoveDestinationMode.MANUAL_FOLDER -> {
                val resolvedFromUri = config.manualTreeUriString
                    ?.let { runCatching { storageVolumeHelper.resolveDocumentTreeUriToPath(Uri.parse(it)) }.getOrNull() }
                config.manualFolderPath.trim().ifEmpty { resolvedFromUri }
            }
        }?.trimEnd('/')

        val treeUri = config.manualTreeUriString?.takeIf { it.isNotBlank() }?.let { Uri.parse(it) }

        if (targetRootPath.isNullOrBlank() && treeUri == null) {
            return@withContext MoveFilesResult(
                movedCount = 0,
                failedCount = files.size + topLevelFolders.size,
                movedBytes = 0L,
                failureReason = if (config.targetStorageLocation == StorageLocation.EXTERNAL_SD) {
                    "Kartu SD Eksternal tidak terdeteksi di perangkat ini."
                } else {
                    "Folder tujuan belum ditentukan."
                }
            )
        }

        // 2. Bangun daftar file yang akan dipindahkan (file mandiri + ekspansi isi folder terpilih)
        val moveItems = ArrayList<MoveTaskItem>()
        val seenPaths = HashSet<String>()
        val emptyFoldersToMove = ArrayList<SelectedFolderTarget>()
        var earlyFailures = 0
        var lastError: String? = null

        // Ekspansi setiap folder terpilih menjadi daftar file non-whitelist
        for (folder in topLevelFolders) {
            ensureActive()
            val normFolder = WhitelistPathMatcher.normalize(folder.path)

            // Cegah pindah folder ke dalam dirinya sendiri!
            if (!targetRootPath.isNullOrBlank()) {
                val normTarget = WhitelistPathMatcher.normalize(targetRootPath)
                if (normTarget == normFolder || normTarget.startsWith("$normFolder/")) {
                    earlyFailures++
                    lastError = "Tidak dapat memindahkan folder \"${folder.name}\" ke dalam dirinya sendiri."
                    continue
                }
            }

            val expanded = collectNonWhitelistedFilesInFolder(
                folder = folder,
                whitelistedFolders = whitelistedFolders,
                whitelistedFiles = whitelistedFiles,
                activePrivilege = activePrivilege
            )

            if (expanded.isEmpty()) {
                val hasProtectedInside = WhitelistPathMatcher.containsProtectedDescendant(
                    folderPath = normFolder,
                    whitelistedFolderPaths = whitelistedFolders,
                    whitelistedFilePaths = whitelistedFiles
                )
                if (!hasProtectedInside) {
                    emptyFoldersToMove.add(folder)
                }
            } else {
                for (entity in expanded) {
                    val normPath = WhitelistPathMatcher.normalize(entity.path)
                    if (seenPaths.add(normPath)) {
                        moveItems.add(
                            MoveTaskItem(
                                file = entity,
                                sourceFolderRootPath = normFolder,
                                sourceFolderName = folder.name
                            )
                        )
                    }
                }
            }
        }

        // Tambahkan file mandiri yang tidak terkunci & belum tercakup oleh folder terpilih
        val safeStandaloneFiles = files.filterNot { file ->
            val norm = WhitelistPathMatcher.normalize(file.path)
            file.isWhitelisted ||
                norm in whitelistedFiles ||
                WhitelistPathMatcher.isPathProtectedByFolder(norm, whitelistedFolders) ||
                topLevelFolders.any { folder -> norm == folder.path || norm.startsWith("${folder.path}/") }
        }
        for (entity in safeStandaloneFiles) {
            val normPath = WhitelistPathMatcher.normalize(entity.path)
            if (seenPaths.add(normPath)) {
                moveItems.add(MoveTaskItem(file = entity))
            }
        }

        val totalCount = moveItems.size + emptyFoldersToMove.size
        if (totalCount == 0) {
            return@withContext MoveFilesResult(
                movedCount = 0,
                failedCount = earlyFailures,
                movedBytes = 0L,
                failureReason = lastError ?: "Tidak ada item yang dapat dipindahkan."
            )
        }

        val totalBytes = moveItems.sumOf { it.file.fileSize }
        var movedCount = 0
        var failedCount = earlyFailures
        var movedBytes = 0L
        val failedFolderRoots = HashSet<String>()
        val moveStageDir = File(context.externalCacheDir ?: context.cacheDir, "vortex_move_stage")

        // 3. Pindahkan setiap file
        moveItems.forEachIndexed { index, item ->
            ensureActive()
            val fileEntity = item.file
            onProgress(index, totalCount, movedBytes, totalBytes, fileEntity.name)

            val sourceFile = File(fileEntity.path)
            val directlyReadable = sourceFile.exists() && sourceFile.isFile && sourceFile.canRead()
            val existsViaElevated = if (!directlyReadable && activePrivilege != PrivilegeMode.STANDARD) {
                elevatedShellExecutor.fileExistsElevated(fileEntity.path)
            } else {
                false
            }

            if (!directlyReadable && !existsViaElevated) {
                failedCount++
                item.sourceFolderRootPath?.let { failedFolderRoots.add(it) }
                lastError = if (
                    (fileEntity.path.contains("/Android/data") || fileEntity.path.contains("/Android/obb")) &&
                    activePrivilege == PrivilegeMode.STANDARD
                ) {
                    "File berada di folder terproteksi Android/data. Aktifkan Shizuku/Root terlebih dahulu."
                } else {
                    "File sumber tidak ditemukan: ${fileEntity.name}"
                }
                return@forEachIndexed
            }

            val relativeDirForDest = computeDestinationRelativeDir(item, config)
            val fileName = fileEntity.name

            var movedSuccess = false
            var finalDestinationPath: String? = null

            // Jalur 1: Filesystem langsung atau Elevated Shell (Shizuku / Root)
            if (!targetRootPath.isNullOrBlank()) {
                val destDir = if (relativeDirForDest.isNotEmpty()) {
                    File(targetRootPath, relativeDirForDest)
                } else {
                    File(targetRootPath)
                }

                val sameParentDir = runCatching {
                    destDir.canonicalPath == sourceFile.parentFile?.canonicalPath
                }.getOrDefault(destDir.absolutePath == sourceFile.parentFile?.absolutePath)

                if (sameParentDir) {
                    failedCount++
                    item.sourceFolderRootPath?.let { failedFolderRoots.add(it) }
                    lastError = "Folder tujuan sama dengan folder asal untuk ${fileEntity.name}"
                    return@forEachIndexed
                }

                val candidateDest = resolveNonCollidingFile(destDir, fileName)

                if (directlyReadable) {
                    val directCopied = copyDirectFile(sourceFile, candidateDest)
                    if (directCopied) {
                        val deletedSource = deleteSourceFile(
                            source = sourceFile,
                            directlyAccessible = true,
                            mode = activePrivilege
                        )
                        if (deletedSource) {
                            movedSuccess = true
                            finalDestinationPath = candidateDest.absolutePath
                        } else {
                            runCatching { candidateDest.delete() }
                            lastError = "Gagal menghapus file sumber setelah menyalin."
                        }
                    }
                }

                // Fallback Shizuku / Root shell (tanpa -p agar kompatibel dengan SD Card FAT32/exFAT)
                if (!movedSuccess && activePrivilege != PrivilegeMode.STANDARD) {
                    val elevatedCopied = copyAndDeleteViaShell(
                        sourcePath = sourceFile.absolutePath,
                        destPath = candidateDest.absolutePath,
                        mode = activePrivilege
                    )
                    if (elevatedCopied) {
                        movedSuccess = true
                        finalDestinationPath = candidateDest.absolutePath
                    }
                }
            }

            // Jalur 2: Fallback SAF DocumentFile (terutama SD Card yang dipilih via Folder Picker)
            if (!movedSuccess && treeUri != null) {
                var tempStagedFile: File? = null
                try {
                    val readableSource: File? = if (directlyReadable) {
                        sourceFile
                    } else if (activePrivilege != PrivilegeMode.STANDARD) {
                        if (!moveStageDir.exists()) moveStageDir.mkdirs()
                        val staged = File(moveStageDir, "${System.nanoTime()}_$fileName")
                        val ok = elevatedShellExecutor.stageProtectedFileToAppCache(fileEntity.path, staged)
                        if (ok) {
                            tempStagedFile = staged
                            staged
                        } else {
                            null
                        }
                    } else {
                        null
                    }

                    if (readableSource != null) {
                        val safResult = copyViaDocumentTree(
                            sourceFile = readableSource,
                            originalFileName = fileName,
                            treeUri = treeUri,
                            relativeDir = relativeDirForDest
                        )
                        if (safResult) {
                            val deletedSource = deleteSourceFile(
                                source = sourceFile,
                                directlyAccessible = directlyReadable,
                                mode = activePrivilege
                            )
                            if (deletedSource) {
                                movedSuccess = true
                                finalDestinationPath = targetRootPath?.let { root ->
                                    val sub = if (relativeDirForDest.isNotEmpty()) "$root/$relativeDirForDest" else root
                                    "$sub/$fileName"
                                }
                            } else {
                                lastError = "File tersalin ke tujuan, tetapi gagal menghapus file sumber."
                            }
                        } else {
                            lastError = "Gagal menyalin ke folder tujuan (pastikan izin folder SD telah diberikan)."
                        }
                    }
                } finally {
                    runCatching { tempStagedFile?.delete() }
                }
            }

            if (movedSuccess) {
                movedCount++
                movedBytes += fileEntity.fileSize

                fileDao.removeDeletedFiles(listOf(fileEntity.path))
                if (!finalDestinationPath.isNullOrBlank()) {
                    val destFile = File(finalDestinationPath)
                    val destLoc = storageVolumeHelper.detectLocationForPath(finalDestinationPath)
                    val destSize = when {
                        destFile.exists() -> destFile.length()
                        activePrivilege != PrivilegeMode.STANDARD ->
                            elevatedShellExecutor.getFileSizeElevated(finalDestinationPath) ?: fileEntity.fileSize
                        else -> fileEntity.fileSize
                    }
                    val updatedEntity = FileEntity.fromFileAttributes(
                        absolutePath = finalDestinationPath,
                        name = destFile.name,
                        sizeBytes = destSize,
                        lastModifiedEpochMs = if (destFile.exists()) destFile.lastModified() else fileEntity.lastModified,
                        isWhitelisted = false,
                        storageLocation = destLoc
                    )
                    fileDao.insertSingleFile(updatedEntity)
                }
            } else {
                failedCount++
                item.sourceFolderRootPath?.let { failedFolderRoots.add(it) }
                if (lastError == null) {
                    lastError = "Tidak memiliki izin tulis ke folder tujuan. Gunakan tombol Pilih Folder SD/Internal atau aktifkan Shizuku/Root."
                }
            }

            onProgress(index + 1, totalCount, movedBytes, totalBytes, fileEntity.name)
        }

        // 4. Pindahkan folder kosong yang dipilih (buat direktori di tujuan & hapus direktori kosong asal)
        emptyFoldersToMove.forEachIndexed { idx, emptyFolder ->
            ensureActive()
            val progressIndex = moveItems.size + idx
            onProgress(progressIndex, totalCount, movedBytes, totalBytes, "Folder: ${emptyFolder.name}")

            val relDir = computeEmptyFolderDestinationRelPath(emptyFolder, config)
            var created = false

            if (!targetRootPath.isNullOrBlank()) {
                val destDir = if (relDir.isNotEmpty()) File(targetRootPath, relDir) else File(targetRootPath, emptyFolder.name)
                val sameDir = runCatching {
                    destDir.canonicalPath == File(emptyFolder.path).canonicalPath
                }.getOrDefault(destDir.absolutePath == emptyFolder.path)
                if (!sameDir) {
                    created = runCatching { destDir.exists() || destDir.mkdirs() }.getOrDefault(false)
                    if (!created && activePrivilege != PrivilegeMode.STANDARD) {
                        val escDst = elevatedShellExecutor.escapeShellArg(destDir.absolutePath)
                        created = elevatedShellExecutor.executeShellCommand("mkdir -p $escDst", activePrivilege).isSuccess
                    }
                } else {
                    lastError = "Folder tujuan sama dengan folder asal untuk ${emptyFolder.name}"
                }
            }

            if (!created && treeUri != null) {
                created = createDirectoryViaDocumentTree(treeUri, relDir.ifEmpty { emptyFolder.name })
            }

            if (created) {
                val removedSource = removeEmptyDirectoryTree(
                    folderPath = emptyFolder.path,
                    whitelistedFolders = whitelistedFolders,
                    whitelistedFiles = whitelistedFiles,
                    activePrivilege = activePrivilege
                )
                if (removedSource) {
                    movedCount++
                } else {
                    failedCount++
                    lastError = "Folder tujuan dibuat, tetapi gagal menghapus folder kosong asal."
                }
            } else {
                failedCount++
                if (lastError == null) {
                    lastError = "Gagal membuat folder tujuan untuk ${emptyFolder.name}"
                }
            }
            onProgress(progressIndex + 1, totalCount, movedBytes, totalBytes, "Folder: ${emptyFolder.name}")
        }

        // 5. Bersihkan folder sumber non-kosong yang seluruh filenya sudah sukses dipindahkan
        for (folder in topLevelFolders) {
            val normFolder = WhitelistPathMatcher.normalize(folder.path)
            if (normFolder in failedFolderRoots) continue
            if (emptyFoldersToMove.any { WhitelistPathMatcher.normalize(it.path) == normFolder }) continue

            removeEmptyDirectoryTree(
                folderPath = normFolder,
                whitelistedFolders = whitelistedFolders,
                whitelistedFiles = whitelistedFiles,
                activePrivilege = activePrivilege
            )
        }

        MoveFilesResult(
            movedCount = movedCount,
            failedCount = failedCount,
            movedBytes = movedBytes,
            failureReason = if (failedCount > 0) lastError else null
        )
    }

    private fun computeDestinationRelativeDir(
        item: MoveTaskItem,
        config: MoveFilesConfig
    ): String {
        val fullRelativePath = storageVolumeHelper.getRelativePathFromVolumeRoot(item.file.path)
        val fullRelativeDir = fullRelativePath.substringBeforeLast('/', "")

        // Untuk file berasal dari folder terpilih: selalu pertahankan nama folder & struktur internalnya!
        val folderRoot = item.sourceFolderRootPath
        val folderName = item.sourceFolderName
        if (folderRoot != null && folderName != null) {
            return when {
                config.mode == MoveDestinationMode.AUTO_MIRROR_STRUCTURE -> fullRelativeDir
                config.preserveSubfoldersInManual && fullRelativeDir.isNotEmpty() -> fullRelativeDir
                else -> {
                    val normFile = WhitelistPathMatcher.normalize(item.file.path)
                    val insideFolderRel = normFile.removePrefix("$folderRoot/")
                    val insideSubDir = insideFolderRel.substringBeforeLast('/', "")
                    if (insideSubDir.isNotEmpty()) "$folderName/$insideSubDir" else folderName
                }
            }
        }

        // Untuk file mandiri
        return when {
            config.mode == MoveDestinationMode.AUTO_MIRROR_STRUCTURE && fullRelativeDir.isNotEmpty() -> fullRelativeDir
            config.mode == MoveDestinationMode.MANUAL_FOLDER && config.preserveSubfoldersInManual && fullRelativeDir.isNotEmpty() -> fullRelativeDir
            else -> ""
        }
    }

    private fun computeEmptyFolderDestinationRelPath(
        folder: SelectedFolderTarget,
        config: MoveFilesConfig
    ): String {
        val fullRel = storageVolumeHelper.getRelativePathFromVolumeRoot(folder.path).trim('/')
        return when {
            config.mode == MoveDestinationMode.AUTO_MIRROR_STRUCTURE && fullRel.isNotEmpty() -> fullRel
            config.mode == MoveDestinationMode.MANUAL_FOLDER && config.preserveSubfoldersInManual && fullRel.isNotEmpty() -> fullRel
            else -> folder.name
        }
    }

    private suspend fun collectNonWhitelistedFilesInFolder(
        folder: SelectedFolderTarget,
        whitelistedFolders: List<String>,
        whitelistedFiles: Set<String>,
        activePrivilege: PrivilegeMode
    ): List<FileEntity> {
        val normFolder = WhitelistPathMatcher.normalize(folder.path)
        val result = ArrayList<FileEntity>()
        val rootDir = File(normFolder)
        val canWalkDirectly = rootDir.exists() && rootDir.isDirectory &&
            runCatching { rootDir.listFiles() != null }.getOrDefault(false)

        if (canWalkDirectly) {
            val visitedCanonical = HashSet<String>(32)
            runCatching { rootDir.canonicalPath }.getOrNull()?.let { visitedCanonical.add(it) }
            val stack = ArrayDeque<File>()
            stack.addLast(rootDir)
            while (stack.isNotEmpty()) {
                val dir = stack.removeLast()
                val dirPath = WhitelistPathMatcher.normalize(dir.absolutePath)
                if (WhitelistPathMatcher.isPathProtectedByFolder(dirPath, whitelistedFolders)) continue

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
                            result.add(
                                FileEntity.fromFileAttributes(
                                    absolutePath = childPath,
                                    name = child.name,
                                    sizeBytes = runCatching { child.length() }.getOrDefault(0L),
                                    lastModifiedEpochMs = runCatching { child.lastModified() }.getOrDefault(0L),
                                    isWhitelisted = false,
                                    storageLocation = folder.storageLocation
                                )
                            )
                        }
                    }
                }
            }
        } else if (activePrivilege != PrivilegeMode.STANDARD) {
            val entries = elevatedShellExecutor.listFilesElevated(normFolder)
            for (entry in entries) {
                val normPath = WhitelistPathMatcher.normalize(entry.absolutePath)
                if (normPath in whitelistedFiles ||
                    WhitelistPathMatcher.isPathProtectedByFolder(normPath, whitelistedFolders)
                ) {
                    continue
                }
                val fileName = normPath.substringAfterLast('/')
                result.add(
                    FileEntity.fromFileAttributes(
                        absolutePath = normPath,
                        name = fileName,
                        sizeBytes = entry.sizeBytes,
                        lastModifiedEpochMs = entry.lastModifiedEpochMs,
                        isWhitelisted = false,
                        storageLocation = folder.storageLocation
                    )
                )
            }
        }

        return result
    }

    private suspend fun removeEmptyDirectoryTree(
        folderPath: String,
        whitelistedFolders: List<String>,
        whitelistedFiles: Set<String>,
        activePrivilege: PrivilegeMode
    ): Boolean {
        val normFolder = WhitelistPathMatcher.normalize(folderPath)
        val hasProtected = WhitelistPathMatcher.containsProtectedDescendant(
            folderPath = normFolder,
            whitelistedFolderPaths = whitelistedFolders,
            whitelistedFilePaths = whitelistedFiles
        )
        val rootDir = File(normFolder)
        val canWalk = rootDir.exists() && rootDir.isDirectory &&
            runCatching { rootDir.listFiles() != null }.getOrDefault(false)

        if (canWalk) {
            val visitedCanonical = HashSet<String>(32)
            runCatching { rootDir.canonicalPath }.getOrNull()?.let { visitedCanonical.add(it) }
            val allDirs = ArrayList<File>()
            val stack = ArrayDeque<File>()
            stack.addLast(rootDir)
            while (stack.isNotEmpty()) {
                val d = stack.removeLast()
                val dp = WhitelistPathMatcher.normalize(d.absolutePath)
                if (WhitelistPathMatcher.isPathProtectedByFolder(dp, whitelistedFolders)) continue
                allDirs.add(d)
                runCatching { d.listFiles() }.getOrNull()?.forEach { child ->
                    if (child.isDirectory) {
                        val canonical = runCatching { child.canonicalPath }.getOrNull()
                        if (canonical == null || visitedCanonical.add(canonical)) {
                            stack.addLast(child)
                        }
                    }
                }
            }
            for (d in allDirs.asReversed()) {
                val dp = WhitelistPathMatcher.normalize(d.absolutePath)
                if (WhitelistPathMatcher.isPathProtectedByFolder(dp, whitelistedFolders)) continue
                if (WhitelistPathMatcher.containsProtectedDescendant(dp, whitelistedFolders, whitelistedFiles)) continue
                val remaining = runCatching { d.listFiles() }.getOrNull()
                if (remaining != null && remaining.isEmpty()) {
                    runCatching { d.delete() }
                }
            }
            if (!rootDir.exists()) return true
            if (hasProtected) return true
        }

        if (!hasProtected && activePrivilege != PrivilegeMode.STANDARD) {
            val esc = elevatedShellExecutor.escapeShellArg(normFolder)
            // Hapus hanya direktori yang sudah kosong (tidak menghapus file yang belum terpindah)
            elevatedShellExecutor.executeShellCommand(
                "find $esc -depth -type d -exec rmdir {} + 2>/dev/null || rmdir $esc 2>/dev/null",
                activePrivilege
            )
            return !elevatedShellExecutor.directoryExistsElevated(normFolder)
        }

        return !rootDir.exists() || hasProtected
    }

    private fun deduplicateFolders(folders: List<SelectedFolderTarget>): List<SelectedFolderTarget> {
        if (folders.size <= 1) return folders
        val sorted = folders.sortedBy { it.path.length }
        val kept = ArrayList<SelectedFolderTarget>()
        for (candidate in sorted) {
            val covered = kept.any { parent ->
                candidate.path == parent.path || candidate.path.startsWith("${parent.path}/")
            }
            if (!covered) kept.add(candidate)
        }
        return kept
    }

    private fun copyDirectFile(source: File, dest: File): Boolean {
        return runCatching {
            val parent = dest.parentFile ?: return@runCatching false
            if (!parent.exists() && !parent.mkdirs()) return@runCatching false

            FileInputStream(source).use { input ->
                FileOutputStream(dest).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var read: Int
                    while (input.read(buffer).also { read = it } != -1) {
                        output.write(buffer, 0, read)
                    }
                    output.flush()
                }
            }

            val verified = dest.exists() && dest.length() == source.length()
            if (verified) {
                runCatching { dest.setLastModified(source.lastModified()) }
            } else {
                runCatching { dest.delete() }
            }
            verified
        }.getOrDefault(false)
    }

    /**
     * Menyalin file via Shizuku/Root TANPA flag `-p` (agar tidak gagal chown/chmod di SD Card FAT32/exFAT),
     * memverifikasi ukuran byte file tujuan persis sama dengan sumber, baru menghapus file sumber.
     */
    private suspend fun copyAndDeleteViaShell(
        sourcePath: String,
        destPath: String,
        mode: PrivilegeMode
    ): Boolean {
        val destParent = destPath.substringBeforeLast('/')
        val escSrc = elevatedShellExecutor.escapeShellArg(sourcePath)
        val escDst = elevatedShellExecutor.escapeShellArg(destPath)
        val escDir = elevatedShellExecutor.escapeShellArg(destParent)

        val copyCmd = "mkdir -p $escDir && (toybox cp -f $escSrc $escDst || cp -f $escSrc $escDst)"
        val copyResult = elevatedShellExecutor.executeShellCommand(copyCmd, mode)
        if (!copyResult.isSuccess) return false

        val srcSize = elevatedShellExecutor.getFileSizeElevated(sourcePath)
        val dstSize = elevatedShellExecutor.getFileSizeElevated(destPath)
        val verified = dstSize != null && (srcSize == null || srcSize == dstSize)

        if (!verified) {
            elevatedShellExecutor.executeShellCommand("toybox rm -f $escDst || rm -f $escDst", mode)
            return false
        }

        val delResult = elevatedShellExecutor.executeShellCommand(
            "toybox rm -f $escSrc || rm -f $escSrc",
            mode
        )
        return delResult.isSuccess || !elevatedShellExecutor.fileExistsElevated(sourcePath)
    }

    private fun copyViaDocumentTree(
        sourceFile: File,
        originalFileName: String,
        treeUri: Uri,
        relativeDir: String
    ): Boolean {
        return runCatching {
            var currentDir = DocumentFile.fromTreeUri(context, treeUri) ?: return@runCatching false
            if (relativeDir.isNotBlank()) {
                for (segment in relativeDir.split('/').filter { it.isNotBlank() }) {
                    val existing = currentDir.findFile(segment)
                    currentDir = if (existing != null && existing.isDirectory) {
                        existing
                    } else {
                        currentDir.createDirectory(segment) ?: return@runCatching false
                    }
                }
            }

            val ext = originalFileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
            val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
            val targetDoc = currentDir.createFile(mime, originalFileName) ?: return@runCatching false

            context.contentResolver.openOutputStream(targetDoc.uri)?.use { out ->
                FileInputStream(sourceFile).use { input ->
                    val buffer = ByteArray(64 * 1024)
                    var read: Int
                    while (input.read(buffer).also { read = it } != -1) {
                        out.write(buffer, 0, read)
                    }
                    out.flush()
                }
            } ?: return@runCatching false

            val expectedSize = sourceFile.length()
            val actualSize = targetDoc.length()
            actualSize == expectedSize || (expectedSize == 0L && targetDoc.exists())
        }.getOrDefault(false)
    }

    private fun createDirectoryViaDocumentTree(treeUri: Uri, relativeDir: String): Boolean {
        return runCatching {
            var currentDir = DocumentFile.fromTreeUri(context, treeUri) ?: return@runCatching false
            for (segment in relativeDir.split('/').filter { it.isNotBlank() }) {
                val existing = currentDir.findFile(segment)
                currentDir = if (existing != null && existing.isDirectory) {
                    existing
                } else {
                    currentDir.createDirectory(segment) ?: return@runCatching false
                }
            }
            true
        }.getOrDefault(false)
    }

    private suspend fun deleteSourceFile(
        source: File,
        directlyAccessible: Boolean,
        mode: PrivilegeMode
    ): Boolean {
        if (directlyAccessible) {
            if (runCatching { source.delete() }.getOrDefault(false)) return true
            if (!source.exists()) return true
        }
        if (mode != PrivilegeMode.STANDARD) {
            val deleted = elevatedShellExecutor.executeDirectDelete(listOf(source.absolutePath))
            if (deleted > 0) return true
            return !elevatedShellExecutor.fileExistsElevated(source.absolutePath)
        }
        return false
    }

    private fun resolveNonCollidingFile(destDir: File, fileName: String): File {
        var candidate = File(destDir, fileName)
        if (!candidate.exists()) return candidate
        val baseName = fileName.substringBeforeLast('.', fileName)
        val ext = fileName.substringAfterLast('.', "")
        var counter = 1
        while (candidate.exists() && counter < 10_000) {
            val renamed = if (ext.isNotEmpty()) "$baseName ($counter).$ext" else "$baseName ($counter)"
            candidate = File(destDir, renamed)
            counter++
        }
        return candidate
    }
}
