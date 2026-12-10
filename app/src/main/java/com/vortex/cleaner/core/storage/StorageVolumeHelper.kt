package com.vortex.cleaner.core.storage

import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.storage.StorageManager
import android.provider.DocumentsContract
import com.vortex.cleaner.data.local.entity.StorageLocation
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

data class StorageVolumeInfo(
    val location: StorageLocation,
    val rootPath: String,
    val label: String,
    val totalBytes: Long,
    val availableBytes: Long,
    val usedBytes: Long
) {
    val usedFraction: Float
        get() = if (totalBytes > 0L) (usedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f

    val usedPercent: Int
        get() = (usedFraction * 100f).toInt().coerceIn(0, 100)
}

@Singleton
class StorageVolumeHelper @Inject constructor(
    @ApplicationContext private val context: Context
) {

    fun getInternalRootPath(): String {
        return Environment.getExternalStorageDirectory().absolutePath
    }

    /**
     * Mendeteksi semua volume penyimpanan yang terpasang: Internal + SD Card eksternal (jika ada).
     */
    fun getAllMountedVolumes(): List<StorageVolumeInfo> {
        val result = mutableListOf<StorageVolumeInfo>()
        val seenRoots = mutableSetOf<String>()

        // 1. Primary Internal Storage
        val internalRoot = getInternalRootPath()
        seenRoots.add(internalRoot)
        result.add(
            buildVolumeInfo(
                location = StorageLocation.INTERNAL,
                rootPath = internalRoot,
                label = "Memori Internal"
            )
        )

        // 2. Removable External SD Card via StorageManager (API 30+)
        val storageManager = context.getSystemService(StorageManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && storageManager != null) {
            storageManager.storageVolumes.forEach { volume ->
                if (!volume.isPrimary && volume.state == Environment.MEDIA_MOUNTED) {
                    val dir = volume.directory
                    if (dir != null && dir.exists() && seenRoots.add(dir.absolutePath)) {
                        val label = volume.getDescription(context).takeIf { !it.isNullOrBlank() }
                            ?: "Kartu SD (${dir.name})"
                        result.add(
                            buildVolumeInfo(
                                location = StorageLocation.EXTERNAL_SD,
                                rootPath = dir.absolutePath,
                                label = label
                            )
                        )
                    }
                }
            }
        }

        // 3. Fallback External SD detection via getExternalFilesDirs (API 26-29 & OEMs)
        runCatching {
            val appDirs = context.getExternalFilesDirs(null)
            appDirs.drop(1).forEach { appDir ->
                val path = appDir?.absolutePath ?: return@forEach
                val androidIdx = path.indexOf("/Android/")
                if (androidIdx > 0) {
                    val volumeRoot = path.substring(0, androidIdx)
                    val rootFile = File(volumeRoot)
                    if (rootFile.exists() && seenRoots.add(volumeRoot)) {
                        result.add(
                            buildVolumeInfo(
                                location = StorageLocation.EXTERNAL_SD,
                                rootPath = volumeRoot,
                                label = "Kartu SD (${rootFile.name})"
                            )
                        )
                    }
                }
            }
        }

        return result
    }

    fun getExternalSdVolumes(): List<StorageVolumeInfo> {
        return getAllMountedVolumes().filter { it.location == StorageLocation.EXTERNAL_SD }
    }

    fun getPrimaryExternalSdRoot(): String? {
        return getExternalSdVolumes().firstOrNull()?.rootPath
    }

    fun hasExternalSdCard(): Boolean = getExternalSdVolumes().isNotEmpty()

    /**
     * Mendapatkan path relatif file terhadap akar volumenya agar struktur folder dapat dipertahankan persis saat dipindah.
     * Contoh: `/storage/emulated/0/DCIM/Camera/IMG_1.jpg` -> `DCIM/Camera/IMG_1.jpg`
     */
    fun getRelativePathFromVolumeRoot(absolutePath: String): String {
        val volumes = getAllMountedVolumes()
        for (vol in volumes) {
            val prefix = vol.rootPath.trimEnd('/') + "/"
            if (absolutePath.startsWith(prefix)) {
                return absolutePath.removePrefix(prefix)
            }
        }
        return absolutePath
            .removePrefix("/storage/emulated/0/")
            .removePrefix("/sdcard/")
            .trimStart('/')
    }

    fun detectLocationForPath(absolutePath: String): StorageLocation {
        val sdRoots = getExternalSdVolumes().map { it.rootPath.trimEnd('/') }
        if (sdRoots.any { absolutePath == it || absolutePath.startsWith("$it/") }) {
            return StorageLocation.EXTERNAL_SD
        }
        return FileEntityLocationFallback(absolutePath)
    }

    private fun FileEntityLocationFallback(path: String): StorageLocation {
        return if (path.startsWith("/storage/emulated/") || path.startsWith("/sdcard/")) {
            StorageLocation.INTERNAL
        } else if (path.startsWith("/storage/")) {
            StorageLocation.EXTERNAL_SD
        } else {
            StorageLocation.INTERNAL
        }
    }

    /**
     * Mengonversi Tree URI hasil folder picker Android (`OpenDocumentTree`) menjadi path filesystem nyata jika memungkinkan.
     */
    fun resolveDocumentTreeUriToPath(treeUri: Uri): String? {
        return runCatching {
            val docId = DocumentsContract.getTreeDocumentId(treeUri)
            val split = docId.split(":")
            if (split.isEmpty()) return@runCatching null
            val volumeId = split[0]
            val relPath = split.getOrNull(1).orEmpty().trim('/')

            val basePath = if (volumeId.equals("primary", ignoreCase = true)) {
                getInternalRootPath()
            } else {
                "/storage/$volumeId"
            }

            if (relPath.isEmpty()) basePath else "$basePath/$relPath"
        }.getOrNull()
    }

    private fun buildVolumeInfo(
        location: StorageLocation,
        rootPath: String,
        label: String
    ): StorageVolumeInfo {
        return runCatching {
            val statTarget = if (location == StorageLocation.INTERNAL) {
                Environment.getDataDirectory().path
            } else {
                rootPath
            }
            val stat = StatFs(statTarget)
            val total = stat.totalBytes
            val available = stat.availableBytes
            val used = (total - available).coerceAtLeast(0L)
            StorageVolumeInfo(
                location = location,
                rootPath = rootPath,
                label = label,
                totalBytes = total,
                availableBytes = available,
                usedBytes = used
            )
        }.getOrElse {
            StorageVolumeInfo(
                location = location,
                rootPath = rootPath,
                label = label,
                totalBytes = 0L,
                availableBytes = 0L,
                usedBytes = 0L
            )
        }
    }
}
