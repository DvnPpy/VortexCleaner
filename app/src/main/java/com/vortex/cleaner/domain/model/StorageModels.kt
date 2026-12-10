package com.vortex.cleaner.domain.model

import com.vortex.cleaner.data.local.entity.FileCategory
import com.vortex.cleaner.data.local.entity.FileEntity
import com.vortex.cleaner.data.local.entity.PrivilegeMode
import com.vortex.cleaner.data.local.entity.StorageLocation

data class DeviceStorageInfo(
    val totalBytes: Long = 0L,
    val availableBytes: Long = 0L,
    val usedBytes: Long = 0L
) {
    val usedFraction: Float
        get() = if (totalBytes > 0L) (usedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f

    val usedPercent: Int
        get() = (usedFraction * 100f).toInt().coerceIn(0, 100)
}

enum class StorageScopeFilter(val label: String) {
    MIXED("Campuran"),
    INTERNAL("Internal"),
    EXTERNAL_SD("Eksternal (SD)");

    fun toStorageLocationOrNull(): StorageLocation? = when (this) {
        MIXED -> null
        INTERNAL -> StorageLocation.INTERNAL
        EXTERNAL_SD -> StorageLocation.EXTERNAL_SD
    }
}

enum class FileSortOption(val sqlKey: String, val label: String) {
    SIZE_DESC("SIZE_DESC", "Terbesar"),
    SIZE_ASC("SIZE_ASC", "Terkecil"),
    DATE_DESC("DATE_DESC", "Terbaru"),
    DATE_ASC("DATE_ASC", "Terlama"),
    NAME_ASC("NAME_ASC", "Nama A-Z"),
    NAME_DESC("NAME_DESC", "Nama Z-A")
}

enum class AppSortOption(val label: String) {
    TOTAL_DESC("Total Terbesar"),
    DATA_DESC("Data Terbesar"),
    CACHE_DESC("Cache Terbesar"),
    APK_DESC("Aplikasi Terbesar"),
    NAME_ASC("Nama A-Z")
}

data class ExplorerFilter(
    val category: FileCategory? = null,
    val storageScope: StorageScopeFilter = StorageScopeFilter.MIXED,
    val year: Int? = null,
    val month: Int? = null,
    val minSizeBytes: Long = 0L,
    val searchQuery: String = "",
    val sortOption: FileSortOption = FileSortOption.SIZE_DESC
)

data class DuplicateGroup(
    val groupId: String,
    val files: List<FileEntity>,
    val recommendedKeepPath: String,
    val totalBytes: Long,
    val reclaimableBytes: Long
)

data class DeleteResult(
    val deletedCount: Int,
    val failedCount: Int,
    val freedBytes: Long,
    val executedMode: PrivilegeMode
)
