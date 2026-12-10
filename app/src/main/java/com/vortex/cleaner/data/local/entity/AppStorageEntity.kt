package com.vortex.cleaner.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "app_storage_usage",
    indices = [
        Index(value = ["total_bytes"]),
        Index(value = ["data_bytes"]),
        Index(value = ["cache_bytes"]),
        Index(value = ["is_system_app"])
    ]
)
data class AppStorageEntity(
    @PrimaryKey
    @ColumnInfo(name = "package_name")
    val packageName: String,

    @ColumnInfo(name = "app_name")
    val appName: String,

    @ColumnInfo(name = "version_name")
    val versionName: String,

    @ColumnInfo(name = "is_system_app")
    val isSystemApp: Boolean,

    @ColumnInfo(name = "app_bytes")
    val appBytes: Long, // Ukuran APK / binary aplikasi

    @ColumnInfo(name = "data_bytes")
    val dataBytes: Long, // Ukuran data pengguna (termasuk database & media internal app)

    @ColumnInfo(name = "cache_bytes")
    val cacheBytes: Long, // Ukuran cache aplikasi

    @ColumnInfo(name = "external_data_bytes")
    val externalDataBytes: Long, // Ukuran data di /Android/data/<pkg> & /Android/obb/<pkg>

    @ColumnInfo(name = "total_bytes")
    val totalBytes: Long,

    @ColumnInfo(name = "has_exact_usage_stats")
    val hasExactUsageStats: Boolean,

    @ColumnInfo(name = "last_scanned_at")
    val lastScannedAt: Long
)
