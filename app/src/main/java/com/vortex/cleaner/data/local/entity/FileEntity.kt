package com.vortex.cleaner.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class StorageLocation(val badgeLabel: String, val displayName: String) {
    INTERNAL("INTERNAL", "Internal"),
    EXTERNAL_SD("SD", "Eksternal (SD)")
}

enum class FileCategory(val displayName: String) {
    IMAGES("Gambar & Foto"),
    VIDEOS("Video"),
    AUDIO("Audio & Musik"),
    DOCUMENTS("Dokumen"),
    APKS("Installer APK"),
    ARCHIVES("Arsip Kompresi"),
    CACHE("Cache & Temp"),
    LOGS("File Log & Debug"),
    OTHERS("Lainnya");

    companion object {
        private val IMAGE_EXT = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif", "raw", "dng")
        private val VIDEO_EXT = setOf("mp4", "mkv", "avi", "mov", "flv", "wmv", "webm", "3gp", "m4v", "ts")
        private val AUDIO_EXT = setOf("mp3", "wav", "flac", "aac", "ogg", "m4a", "opus", "wma", "amr")
        private val DOC_EXT = setOf("pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "csv", "md", "json", "xml", "epub")
        private val APK_EXT = setOf("apk", "apks", "xapk", "apkm")
        private val ARCHIVE_EXT = setOf("zip", "rar", "7z", "tar", "gz", "bz2", "xz", "iso")
        private val CACHE_EXT = setOf("tmp", "temp", "cache", "bak", "thumbdata", "exo")
        private val LOG_EXT = setOf("log", "dmp", "trace", "err")

        fun fromPathAndExtension(path: String, extension: String): FileCategory {
            val lowerPath = path.lowercase(Locale.ROOT)
            val lowerExt = extension.lowercase(Locale.ROOT)

            if (lowerPath.contains("/cache/") ||
                lowerPath.contains("/code_cache/") ||
                lowerPath.contains("/.thumbnails/") ||
                lowerPath.contains("/.trash/") ||
                lowerExt in CACHE_EXT
            ) {
                return CACHE
            }

            return when (lowerExt) {
                in IMAGE_EXT -> IMAGES
                in VIDEO_EXT -> VIDEOS
                in AUDIO_EXT -> AUDIO
                in DOC_EXT -> DOCUMENTS
                in APK_EXT -> APKS
                in ARCHIVE_EXT -> ARCHIVES
                in LOG_EXT -> LOGS
                else -> OTHERS
            }
        }
    }
}

@Entity(
    tableName = "indexed_files",
    indices = [
        Index(value = ["file_size"]),
        Index(value = ["last_modified"]),
        Index(value = ["category"]),
        Index(value = ["storage_location"]),
        Index(value = ["year", "month"], name = "index_indexed_files_year_and_month"),
        Index(value = ["year_month"], name = "index_indexed_files_year_month_str"),
        Index(value = ["partial_hash"]),
        Index(value = ["full_hash"]),
        Index(value = ["phash"]),
        Index(value = ["is_whitelisted"]),
        Index(value = ["is_auto_download_pattern"])
    ]
)
data class FileEntity(
    @PrimaryKey
    @ColumnInfo(name = "path")
    val path: String,

    @ColumnInfo(name = "parent_path")
    val parentPath: String,

    @ColumnInfo(name = "name")
    val name: String,

    @ColumnInfo(name = "extension")
    val extension: String,

    @ColumnInfo(name = "file_size")
    val fileSize: Long,

    @ColumnInfo(name = "last_modified")
    val lastModified: Long,

    @ColumnInfo(name = "category")
    val category: FileCategory,

    @ColumnInfo(name = "storage_location")
    val storageLocation: StorageLocation = StorageLocation.INTERNAL,

    @ColumnInfo(name = "year")
    val year: Int,

    @ColumnInfo(name = "month")
    val month: Int,

    @ColumnInfo(name = "year_month")
    val yearMonth: String, // Format: "YYYY-MM"

    @ColumnInfo(name = "partial_hash")
    val partialHash: String? = null, // Stage 1: 4KB Chunk MD5 Hash

    @ColumnInfo(name = "full_hash")
    val fullHash: String? = null, // Stage 2: Full MD5 / SHA-256 Hash

    @ColumnInfo(name = "phash")
    val phash: Long? = null, // 64-bit Perceptual Hash untuk deteksi foto serupa

    @ColumnInfo(name = "similar_group_id")
    val similarGroupId: String? = null, // ID Cluster untuk foto dengan Hamming Distance <= 5

    @ColumnInfo(name = "is_auto_download_pattern")
    val isAutoDownloadPattern: Boolean = false, // Deteksi pola (1), _1, _copy, WhatsApp/Telegram

    @ColumnInfo(name = "is_whitelisted")
    val isWhitelisted: Boolean = false,

    @ColumnInfo(name = "is_marked_for_deletion")
    val isMarkedForDeletion: Boolean = false,

    @ColumnInfo(name = "source_package")
    val sourcePackage: String? = null
) {
    companion object {
        private val YEAR_MONTH_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM", Locale.ROOT)

        private val AUTO_DOWNLOAD_REGEX_LIST = listOf(
            Regex(".*\\s*\\([0-9]+\\)\\.[a-zA-Z0-9]+$"),          // Contoh: file (1).jpg, doc(2).pdf
            Regex(".*_[0-9]+\\.[a-zA-Z0-9]+$"),                   // Contoh: IMG_20250101_1.jpg
            Regex(".*(?i)(_copy|-copy|\\scopy)\\.[a-zA-Z0-9]+$"), // Contoh: photo_copy.png
            Regex(".*/WhatsApp/Media/.*/Sent/.*"),                // Salinan media terkirim WhatsApp
            Regex(".*/Android/media/com\\.whatsapp/WhatsApp/Media/.*/Sent/.*"),
            Regex(".*/Telegram/Telegram\\s(Images|Video|Documents|Audio)/.*")
        )

        fun detectAutoDownloadPattern(path: String, fileName: String): Boolean {
            return AUTO_DOWNLOAD_REGEX_LIST.any { regex ->
                regex.matches(path) || regex.matches(fileName)
            }
        }

        fun detectStorageLocation(absolutePath: String): StorageLocation {
            return if (
                absolutePath.startsWith("/storage/emulated/") ||
                absolutePath.startsWith("/sdcard/") ||
                absolutePath.startsWith("/data/media/")
            ) {
                StorageLocation.INTERNAL
            } else if (absolutePath.startsWith("/storage/")) {
                StorageLocation.EXTERNAL_SD
            } else {
                StorageLocation.INTERNAL
            }
        }

        fun fromFileAttributes(
            absolutePath: String,
            name: String,
            sizeBytes: Long,
            lastModifiedEpochMs: Long,
            isWhitelisted: Boolean = false,
            storageLocation: StorageLocation = detectStorageLocation(absolutePath)
        ): FileEntity {
            val validTimestamp = if (lastModifiedEpochMs > 0L) lastModifiedEpochMs else System.currentTimeMillis()
            val zonedDateTime = Instant.ofEpochMilli(validTimestamp).atZone(ZoneId.systemDefault())
            val year = zonedDateTime.year
            val month = zonedDateTime.monthValue
            val yearMonth = zonedDateTime.format(YEAR_MONTH_FORMATTER)

            val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
            val parent = absolutePath.substringBeforeLast('/', "")
            val category = FileCategory.fromPathAndExtension(absolutePath, ext)
            val isAutoPattern = detectAutoDownloadPattern(absolutePath, name)
            val pkg = extractPackageFromPath(absolutePath)

            return FileEntity(
                path = absolutePath,
                parentPath = parent,
                name = name,
                extension = ext,
                fileSize = sizeBytes,
                lastModified = validTimestamp,
                category = category,
                storageLocation = storageLocation,
                year = year,
                month = month,
                yearMonth = yearMonth,
                isAutoDownloadPattern = isAutoPattern,
                isWhitelisted = isWhitelisted,
                sourcePackage = pkg
            )
        }

        private fun extractPackageFromPath(path: String): String? {
            val markers = listOf("/Android/data/", "/Android/obb/", "/Android/media/", "/data/user/0/", "/data/data/")
            for (marker in markers) {
                val idx = path.indexOf(marker)
                if (idx != -1) {
                    val start = idx + marker.length
                    val remainder = path.substring(start)
                    val pkg = remainder.substringBefore('/')
                    if (pkg.contains('.')) return pkg
                }
            }
            return null
        }
    }
}
