package com.vortex.cleaner.core.util

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import com.vortex.cleaner.core.shell.ElevatedShellExecutor
import com.vortex.cleaner.data.local.entity.PrivilegeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

object ExternalFileOpener {

    private const val PREVIEW_STAGE_DIR = "vortex_preview_stage"
    private const val MAX_PREVIEW_CACHE_BYTES = 150L * 1024L * 1024L // 150 MB

    /**
     * Membuka file publik secara langsung via FileProvider.
     */
    fun openFile(context: Context, filePath: String): Result<Unit> {
        return runCatching {
            val file = File(filePath)
            if (!file.exists() || !file.canRead()) {
                throw IllegalStateException("File tidak dapat dibaca langsung. Gunakan mode Shizuku/Root jika berada di Android/data.")
            }
            launchViewerForReadableFile(context, file)
        }
    }

    /**
     * Membuka file dengan dukungan penuh folder terproteksi (seperti Telegram `/Android/data/org.telegram.messenger/...`):
     * - Jika dapat dibaca langsung oleh UID aplikasi -> buka seketika lewat FileProvider.
     * - Jika diblokir Scoped Storage (`/Android/data` atau `/Android/obb`) dan Shizuku/Root aktif ->
     *   salin sementara ke `externalCacheDir/vortex_preview_stage` via Shizuku/Root lalu buka lewat FileProvider,
     *   sehingga pilihan checklist sebelumnya tetap aman dan tidak hilang!
     */
    suspend fun openFileElevated(
        context: Context,
        filePath: String,
        elevatedShellExecutor: ElevatedShellExecutor
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val directFile = File(filePath)
            val fileToOpen: File = if (directFile.exists() && directFile.isFile && directFile.canRead()) {
                directFile
            } else {
                val activeMode = elevatedShellExecutor.detectAndRefreshPrivilegeMode()
                if (activeMode == PrivilegeMode.STANDARD) {
                    if (filePath.contains("/Android/data") || filePath.contains("/Android/obb")) {
                        throw IllegalStateException(
                            "File berada di folder terproteksi Android/data. Aktifkan Shizuku atau Root untuk membukanya."
                        )
                    }
                    throw IllegalStateException("File tidak ditemukan atau sudah dihapus.")
                }

                val existsViaShell = elevatedShellExecutor.fileExistsElevated(filePath)
                if (!existsViaShell) {
                    throw IllegalStateException("File tidak ditemukan atau sudah dihapus.")
                }

                // Gunakan externalCacheDir karena Shizuku (UID 2000) & aplikasi sama-sama punya izin penuh di sini
                val stageRoot = File(context.externalCacheDir ?: context.cacheDir, PREVIEW_STAGE_DIR)
                if (!stageRoot.exists()) stageRoot.mkdirs()
                pruneOldPreviewCache(stageRoot)

                val originalName = filePath.substringAfterLast('/').ifBlank { "preview_file" }
                val safeHash = filePath.hashCode().toUInt().toString(16)
                val stagedFile = File(stageRoot, "${safeHash}_$originalName")

                // Gunakan ulang jika sudah ada dengan ukuran yang sama agar instan
                val remoteSize = elevatedShellExecutor.getFileSizeElevated(filePath)
                val needsCopy = !stagedFile.exists() ||
                    !stagedFile.canRead() ||
                    (remoteSize != null && stagedFile.length() != remoteSize)

                if (needsCopy) {
                    val staged = elevatedShellExecutor.stageProtectedFileToAppCache(filePath, stagedFile)
                    if (!staged) {
                        throw IllegalStateException("Gagal menyiapkan pratinjau file via ${activeMode.name}.")
                    }
                }
                stagedFile
            }

            withContext(Dispatchers.Main) {
                launchViewerForReadableFile(context, fileToOpen)
            }
        }
    }

    private fun launchViewerForReadableFile(context: Context, file: File) {
        val authority = "${context.packageName}.fileprovider"
        val contentUri = FileProvider.getUriForFile(context, authority, file)

        val ext = file.extension.lowercase(Locale.ROOT)
        val mimeType = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "*/*"

        val viewIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(contentUri, mimeType)
            clipData = ClipData.newRawUri(file.name, contentUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        val chooser = Intent.createChooser(viewIntent, "Buka dengan...").apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    private fun pruneOldPreviewCache(stageDir: File) {
        runCatching {
            val files = stageDir.listFiles()?.filter { it.isFile } ?: return
            var totalBytes = files.sumOf { it.length() }
            if (totalBytes <= MAX_PREVIEW_CACHE_BYTES) return
            files.sortedBy { it.lastModified() }.forEach { oldFile ->
                if (totalBytes <= MAX_PREVIEW_CACHE_BYTES / 2) return@forEach
                val len = oldFile.length()
                if (oldFile.delete()) {
                    totalBytes -= len
                }
            }
        }
    }
}
