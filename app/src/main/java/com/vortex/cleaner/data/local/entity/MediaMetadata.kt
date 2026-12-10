package com.vortex.cleaner.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation

@Entity(
    tableName = "media_metadata",
    foreignKeys = [
        ForeignKey(
            entity = FileEntity::class,
            parentColumns = ["path"],
            childColumns = ["file_path"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["file_path"], unique = true),
        Index(value = ["width", "height"]),
        Index(value = ["duration_ms"]),
        Index(value = ["is_camera_original"])
    ]
)
data class MediaMetadata(
    @PrimaryKey
    @ColumnInfo(name = "file_path")
    val filePath: String,

    @ColumnInfo(name = "mime_type")
    val mimeType: String,

    @ColumnInfo(name = "width")
    val width: Int = 0,

    @ColumnInfo(name = "height")
    val height: Int = 0,

    @ColumnInfo(name = "duration_ms")
    val durationMs: Long = 0L,

    @ColumnInfo(name = "bitrate")
    val bitrate: Long = 0L,

    @ColumnInfo(name = "exif_orientation")
    val exifOrientation: Int = 0,

    @ColumnInfo(name = "camera_model")
    val cameraModel: String? = null,

    @ColumnInfo(name = "bucket_display_name")
    val bucketDisplayName: String? = null,

    @ColumnInfo(name = "is_camera_original")
    val isCameraOriginal: Boolean = false
) {
    val resolutionLabel: String
        get() = if (width > 0 && height > 0) "${width}x${height}" else "Unknown"

    val megapixels: Float
        get() = if (width > 0 && height > 0) (width.toLong() * height.toLong()) / 1_000_000f else 0f
}

/**
 * POJO Relasional untuk mengambil FileEntity beserta MediaMetadata secara utuh dalam satu query.
 */
data class FileWithMediaMetadata(
    @Embedded
    val file: FileEntity,

    @Relation(
        parentColumn = "path",
        entityColumn = "file_path"
    )
    val metadata: MediaMetadata?
)