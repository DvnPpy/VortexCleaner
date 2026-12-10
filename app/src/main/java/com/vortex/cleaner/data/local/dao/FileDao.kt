package com.vortex.cleaner.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.vortex.cleaner.data.local.entity.CategorySummaryProjection
import com.vortex.cleaner.data.local.entity.FileCategory
import com.vortex.cleaner.data.local.entity.FileEntity
import com.vortex.cleaner.data.local.entity.FileWithMediaMetadata
import com.vortex.cleaner.data.local.entity.MediaMetadata
import com.vortex.cleaner.data.local.entity.ScanSummary
import com.vortex.cleaner.data.local.entity.YearMonthSummaryProjection
import kotlinx.coroutines.flow.Flow

@Dao
interface FileDao {

    // =========================================================================
    // 1. INSERT & UPSERT OPERATIONS
    // =========================================================================

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFiles(files: List<FileEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMediaMetadataList(metadataList: List<MediaMetadata>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSingleMediaMetadata(metadata: MediaMetadata)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertScanSummary(summary: ScanSummary): Long

    @Transaction
    suspend fun insertFilesInBatches(files: List<FileEntity>, batchSize: Int = 500) {
        files.chunked(batchSize).forEach { batch ->
            insertFiles(batch)
        }
    }

    // =========================================================================
    // 2. GROUPING, AGGREGATION & MULTI-SORTING QUERIES
    // =========================================================================

    @Query("""
        SELECT category, COUNT(path) AS file_count, COALESCE(SUM(file_size), 0) AS total_bytes
        FROM indexed_files
        GROUP BY category
        ORDER BY total_bytes DESC
    """)
    fun observeCategorySummaries(): Flow<List<CategorySummaryProjection>>

    @Query("""
        SELECT category, COUNT(path) AS file_count, COALESCE(SUM(file_size), 0) AS total_bytes
        FROM indexed_files
        WHERE (:storageLocation IS NULL OR storage_location = :storageLocation)
        GROUP BY category
        ORDER BY total_bytes DESC
    """)
    fun observeCategorySummariesByStorage(
        storageLocation: com.vortex.cleaner.data.local.entity.StorageLocation? = null
    ): Flow<List<CategorySummaryProjection>>

    @Query("""
        SELECT category, COUNT(path) AS file_count, COALESCE(SUM(file_size), 0) AS total_bytes
        FROM indexed_files
        GROUP BY category
    """)
    suspend fun getCategorySummariesSnapshot(): List<CategorySummaryProjection>

    @Query("""
        SELECT year, month, year_month, COUNT(path) AS file_count, COALESCE(SUM(file_size), 0) AS total_bytes
        FROM indexed_files
        WHERE (:category IS NULL OR category = :category)
          AND (:storageLocation IS NULL OR storage_location = :storageLocation)
        GROUP BY year, month, year_month
        ORDER BY year DESC, month DESC
    """)
    fun observeYearMonthSummaries(
        category: FileCategory?,
        storageLocation: com.vortex.cleaner.data.local.entity.StorageLocation? = null
    ): Flow<List<YearMonthSummaryProjection>>

    @Query("""
        SELECT * FROM indexed_files
        WHERE (:category IS NULL OR category = :category)
          AND (:storageLocation IS NULL OR storage_location = :storageLocation)
          AND (:year IS NULL OR year = :year)
          AND (:month IS NULL OR month = :month)
          AND (:minSizeBytes <= 0 OR file_size >= :minSizeBytes)
          AND (:searchQuery = '' OR name LIKE '%' || :searchQuery || '%' OR path LIKE '%' || :searchQuery || '%')
        ORDER BY
            CASE WHEN :sortBy = 'SIZE_DESC' THEN file_size END DESC,
            CASE WHEN :sortBy = 'SIZE_ASC' THEN file_size END ASC,
            CASE WHEN :sortBy = 'DATE_DESC' THEN last_modified END DESC,
            CASE WHEN :sortBy = 'DATE_ASC' THEN last_modified END ASC,
            CASE WHEN :sortBy = 'NAME_ASC' THEN name COLLATE NOCASE END ASC,
            CASE WHEN :sortBy = 'NAME_DESC' THEN name COLLATE NOCASE END DESC,
            last_modified DESC
    """)
    fun observeFilteredAndSortedFiles(
        category: FileCategory? = null,
        storageLocation: com.vortex.cleaner.data.local.entity.StorageLocation? = null,
        year: Int? = null,
        month: Int? = null,
        minSizeBytes: Long = 0L,
        searchQuery: String = "",
        sortBy: String = "SIZE_DESC"
    ): Flow<List<FileEntity>>

    @Transaction
    @Query("""
        SELECT * FROM indexed_files
        WHERE category = :category
        ORDER BY year DESC, month DESC, file_size DESC
    """)
    fun observeFilesWithMetadataByCategory(category: FileCategory): Flow<List<FileWithMediaMetadata>>

    @Query("""
        SELECT * FROM indexed_files
        WHERE file_size >= :thresholdBytes AND is_whitelisted = 0
        ORDER BY file_size DESC
        LIMIT :limit
    """)
    fun observeLargestFiles(thresholdBytes: Long = 10L * 1024 * 1024, limit: Int = 500): Flow<List<FileEntity>>

    @Query("""
        SELECT * FROM indexed_files
        WHERE last_modified <= :olderThanEpochMs AND is_whitelisted = 0
        ORDER BY last_modified ASC, file_size DESC
    """)
    fun observeOldFiles(olderThanEpochMs: Long): Flow<List<FileEntity>>

    // =========================================================================
    // 3. TWO-STAGE EXACT DUPLICATE & PHASH SIMILARITY PIPELINE QUERIES
    // =========================================================================

    @Query("""
        SELECT * FROM indexed_files
        WHERE is_whitelisted = 0
          AND file_size > 0
          AND file_size IN (
              SELECT file_size
              FROM indexed_files
              WHERE is_whitelisted = 0 AND file_size > 0
              GROUP BY file_size
              HAVING COUNT(path) > 1
          )
        ORDER BY file_size DESC, last_modified ASC
    """)
    suspend fun getCandidateDuplicatesBySize(): List<FileEntity>

    @Query("""
        SELECT f.* FROM indexed_files f
        INNER JOIN (
            SELECT file_size, partial_hash
            FROM indexed_files
            WHERE is_whitelisted = 0
              AND file_size > 0
              AND partial_hash IS NOT NULL
            GROUP BY file_size, partial_hash
            HAVING COUNT(path) > 1
        ) dup ON f.file_size = dup.file_size AND f.partial_hash = dup.partial_hash
        WHERE f.is_whitelisted = 0
        ORDER BY f.file_size DESC, f.last_modified ASC
    """)
    suspend fun getCandidatesWithMatchingPartialHash(): List<FileEntity>

    @Query("""
        SELECT f.* FROM indexed_files f
        INNER JOIN (
            SELECT file_size, full_hash
            FROM indexed_files
            WHERE is_whitelisted = 0
              AND file_size > 0
              AND full_hash IS NOT NULL
            GROUP BY file_size, full_hash
            HAVING COUNT(path) > 1
        ) exact ON f.file_size = exact.file_size AND f.full_hash = exact.full_hash
        WHERE f.is_whitelisted = 0
        ORDER BY f.file_size DESC, f.full_hash ASC, f.last_modified ASC
    """)
    fun observeConfirmedExactDuplicates(): Flow<List<FileEntity>>

    @Query("""
        SELECT f.* FROM indexed_files f
        INNER JOIN (
            SELECT file_size, full_hash
            FROM indexed_files
            WHERE is_whitelisted = 0
              AND file_size > 0
              AND full_hash IS NOT NULL
            GROUP BY file_size, full_hash
            HAVING COUNT(path) > 1
        ) exact ON f.file_size = exact.file_size AND f.full_hash = exact.full_hash
        WHERE f.is_whitelisted = 0
        ORDER BY f.file_size DESC, f.full_hash ASC, f.last_modified ASC
    """)
    suspend fun getConfirmedExactDuplicatesSnapshot(): List<FileEntity>

    @Query("""
        SELECT * FROM indexed_files
        WHERE category = 'IMAGES'
          AND is_whitelisted = 0
          AND file_size > 4096
          AND phash IS NULL
        ORDER BY last_modified DESC
    """)
    suspend fun getImagesPendingPHash(): List<FileEntity>

    @Query("""
        SELECT * FROM indexed_files
        WHERE category = 'IMAGES'
          AND is_whitelisted = 0
          AND phash IS NOT NULL
          AND phash != 0
        ORDER BY year_month DESC, last_modified DESC
    """)
    suspend fun getImagesWithComputedPHash(): List<FileEntity>

    @Query("""
        SELECT * FROM indexed_files
        WHERE is_whitelisted = 0
          AND similar_group_id IS NOT NULL
        ORDER BY similar_group_id ASC, file_size DESC, last_modified ASC
    """)
    fun observeSimilarMediaGroups(): Flow<List<FileEntity>>

    @Query("""
        SELECT * FROM indexed_files
        WHERE is_whitelisted = 0
          AND is_auto_download_pattern = 1
        ORDER BY file_size DESC, last_modified DESC
    """)
    fun observeAutoDownloadPatternFiles(): Flow<List<FileEntity>>

    // =========================================================================
    // 4. HASH, SELECTION & WHITELIST UPDATES
    // =========================================================================

    @Query("UPDATE indexed_files SET partial_hash = :partialHash WHERE path = :path")
    suspend fun updatePartialHash(path: String, partialHash: String)

    @Query("UPDATE indexed_files SET full_hash = :fullHash WHERE path = :path")
    suspend fun updateFullHash(path: String, fullHash: String)

    @Query("UPDATE indexed_files SET phash = :phash WHERE path = :path")
    suspend fun updatePHash(path: String, phash: Long)

    @Query("UPDATE indexed_files SET similar_group_id = :groupId WHERE path = :path")
    suspend fun updateSimilarGroupId(path: String, groupId: String?)

    @Transaction
    suspend fun bulkUpdateSimilarGroupIds(updates: List<Pair<String, String?>>) {
        for ((path, groupId) in updates) {
            updateSimilarGroupId(path, groupId)
        }
    }

    @Query("UPDATE indexed_files SET is_marked_for_deletion = :marked WHERE path = :path AND is_whitelisted = 0")
    suspend fun updateDeletionMark(path: String, marked: Boolean)

    @Query("UPDATE indexed_files SET is_marked_for_deletion = :marked WHERE path IN (:paths) AND is_whitelisted = 0")
    suspend fun updateDeletionMarksChunk(paths: List<String>, marked: Boolean)

    @Transaction
    suspend fun bulkUpdateDeletionMarks(paths: List<String>, marked: Boolean) {
        paths.chunked(500).forEach { chunk ->
            updateDeletionMarksChunk(chunk, marked)
        }
    }

    @Query("UPDATE indexed_files SET is_marked_for_deletion = 0")
    suspend fun clearAllDeletionMarks()

    @Query("SELECT * FROM indexed_files WHERE is_marked_for_deletion = 1 AND is_whitelisted = 0")
    fun observeMarkedForDeletionFiles(): Flow<List<FileEntity>>

    @Query("SELECT * FROM indexed_files WHERE is_marked_for_deletion = 1 AND is_whitelisted = 0")
    suspend fun getMarkedForDeletionFilesSnapshot(): List<FileEntity>

    @Query("UPDATE indexed_files SET is_whitelisted = :whitelisted, is_marked_for_deletion = 0 WHERE path = :path")
    suspend fun updateWhitelistStatus(path: String, whitelisted: Boolean)

    @Query("UPDATE indexed_files SET is_whitelisted = :whitelisted, is_marked_for_deletion = 0 WHERE path IN (:paths)")
    suspend fun updateWhitelistStatusChunk(paths: List<String>, whitelisted: Boolean)

    @Transaction
    suspend fun bulkUpdateWhitelistStatus(paths: List<String>, whitelisted: Boolean) {
        paths.chunked(500).forEach { chunk ->
            updateWhitelistStatusChunk(chunk, whitelisted)
        }
    }

    @Query("SELECT path FROM indexed_files WHERE is_whitelisted = 1")
    suspend fun getWhitelistedPaths(): List<String>

    @Query("SELECT * FROM indexed_files WHERE is_whitelisted = 1 ORDER BY name COLLATE NOCASE ASC")
    fun observeWhitelistedFiles(): Flow<List<FileEntity>>

    @Query("UPDATE indexed_files SET similar_group_id = NULL")
    suspend fun clearAllSimilarGroupIds()

    @Query("""
        SELECT * FROM indexed_files
        WHERE is_whitelisted = 0
          AND similar_group_id IS NOT NULL
        ORDER BY similar_group_id ASC, file_size DESC, last_modified ASC
    """)
    suspend fun getSimilarMediaFilesSnapshot(): List<FileEntity>

    @Query("""
        SELECT * FROM indexed_files
        WHERE is_whitelisted = 0
          AND is_auto_download_pattern = 1
        ORDER BY file_size DESC, last_modified DESC
    """)
    suspend fun getAutoDownloadFilesSnapshot(): List<FileEntity>

    @Query("""
        SELECT * FROM indexed_files
        WHERE is_whitelisted = 0
          AND category IN ('CACHE', 'LOGS')
        ORDER BY file_size DESC
    """)
    suspend fun getCacheAndLogFilesSnapshot(): List<FileEntity>

    @Query("SELECT * FROM media_metadata WHERE file_path IN (:paths)")
    suspend fun getMediaMetadataByPathsChunk(paths: List<String>): List<MediaMetadata>

    @Transaction
    suspend fun getMediaMetadataForPaths(paths: List<String>): List<MediaMetadata> {
        if (paths.isEmpty()) return emptyList()
        val results = mutableListOf<MediaMetadata>()
        paths.chunked(500).forEach { chunk ->
            results.addAll(getMediaMetadataByPathsChunk(chunk))
        }
        return results
    }

    @Query("SELECT * FROM media_metadata")
    fun observeAllMediaMetadata(): Flow<List<MediaMetadata>>

    // =========================================================================
    // 5. BULK DELETE & SCAN SUMMARY AUDIT QUERIES
    // =========================================================================

    @Query("DELETE FROM indexed_files WHERE path IN (:paths)")
    suspend fun deleteFilesByPathsChunk(paths: List<String>)

    @Transaction
    suspend fun removeDeletedFiles(paths: List<String>) {
        paths.chunked(500).forEach { chunk ->
            deleteFilesByPathsChunk(chunk)
        }
    }

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSingleFile(file: FileEntity)

    @Query("SELECT * FROM indexed_files WHERE path = :path LIMIT 1")
    suspend fun getFileByPath(path: String): FileEntity?

    @Query("""
        UPDATE indexed_files
        SET is_whitelisted = :whitelisted,
            is_marked_for_deletion = CASE WHEN :whitelisted = 1 THEN 0 ELSE is_marked_for_deletion END
        WHERE substr(path, 1, length(:folderPrefix)) = :folderPrefix
    """)
    suspend fun updateWhitelistByFolderPrefix(folderPrefix: String, whitelisted: Boolean)

    @Query("DELETE FROM indexed_files WHERE substr(path, 1, length(:folderPrefix)) = :folderPrefix")
    suspend fun deleteFilesByFolderPrefix(folderPrefix: String)

    @Query("DELETE FROM indexed_files WHERE storage_location = :location")
    suspend fun deleteByStorageLocation(location: com.vortex.cleaner.data.local.entity.StorageLocation)

    @Query("DELETE FROM indexed_files WHERE is_whitelisted = 0")
    suspend fun clearNonWhitelistedIndex()

    @Query("DELETE FROM indexed_files")
    suspend fun clearAllIndex()

    @Query("SELECT COALESCE(SUM(file_size), 0) FROM indexed_files")
    fun observeTotalIndexedBytes(): Flow<Long>

    @Query("SELECT COUNT(path) FROM indexed_files")
    fun observeTotalIndexedFileCount(): Flow<Int>

    @Query("SELECT * FROM scan_summaries ORDER BY scan_timestamp DESC LIMIT 1")
    fun observeLatestScanSummary(): Flow<ScanSummary?>

    @Query("SELECT * FROM scan_summaries ORDER BY scan_timestamp DESC LIMIT 20")
    fun observeScanHistory(): Flow<List<ScanSummary>>

    @Query("""
        DELETE FROM scan_summaries
        WHERE scan_id NOT IN (
            SELECT scan_id FROM scan_summaries
            ORDER BY scan_timestamp DESC
            LIMIT :maxKeep
        )
    """)
    suspend fun pruneOldScanSummaries(maxKeep: Int = 20)

    @Query("""
        UPDATE scan_summaries
        SET deleted_files_count = deleted_files_count + :deletedCount,
            freed_bytes = freed_bytes + :freedBytes
        WHERE scan_id = (SELECT scan_id FROM scan_summaries ORDER BY scan_timestamp DESC LIMIT 1)
    """)
    suspend fun recordDeletionToLatestSummary(deletedCount: Int, freedBytes: Long)
}