package com.vortex.cleaner.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

enum class PrivilegeMode(val label: String) {
    ROOT("Root (UID 0 / libsu)"),
    SHIZUKU("Shizuku / Sui (ADB UID 2000)"),
    STANDARD("Standard Scoped / All Files Access")
}

@Entity(tableName = "scan_summaries")
data class ScanSummary(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "scan_id")
    val scanId: Long = 0L,

    @ColumnInfo(name = "scan_timestamp")
    val scanTimestamp: Long,

    @ColumnInfo(name = "scan_duration_ms")
    val scanDurationMs: Long,

    @ColumnInfo(name = "privilege_mode")
    val privilegeMode: PrivilegeMode,

    @ColumnInfo(name = "total_files_scanned")
    val totalFilesScanned: Int,

    @ColumnInfo(name = "total_scanned_bytes")
    val totalScannedBytes: Long,

    @ColumnInfo(name = "exact_duplicate_files_count")
    val exactDuplicateFilesCount: Int,

    @ColumnInfo(name = "exact_duplicate_reclaimable_bytes")
    val exactDuplicateReclaimableBytes: Long,

    @ColumnInfo(name = "similar_media_files_count")
    val similarMediaFilesCount: Int,

    @ColumnInfo(name = "similar_media_reclaimable_bytes")
    val similarMediaReclaimableBytes: Long,

    @ColumnInfo(name = "cache_and_junk_bytes")
    val cacheAndJunkBytes: Long,

    @ColumnInfo(name = "auto_download_duplicate_bytes")
    val autoDownloadDuplicateBytes: Long,

    @ColumnInfo(name = "category_size_breakdown")
    val categorySizeBreakdown: Map<FileCategory, Long>,

    @ColumnInfo(name = "deleted_files_count")
    val deletedFilesCount: Int = 0,

    @ColumnInfo(name = "freed_bytes")
    val freedBytes: Long = 0L
)

/**
 * Projection model untuk query agregasi kapasitas per Kategori File.
 */
data class CategorySummaryProjection(
    @ColumnInfo(name = "category")
    val category: FileCategory,

    @ColumnInfo(name = "file_count")
    val fileCount: Int,

    @ColumnInfo(name = "total_bytes")
    val totalBytes: Long
)

/**
 * Projection model untuk query agregasi hierarkis per Tahun & Bulan.
 */
data class YearMonthSummaryProjection(
    @ColumnInfo(name = "year")
    val year: Int,

    @ColumnInfo(name = "month")
    val month: Int,

    @ColumnInfo(name = "year_month")
    val yearMonth: String,

    @ColumnInfo(name = "file_count")
    val fileCount: Int,

    @ColumnInfo(name = "total_bytes")
    val totalBytes: Long
)