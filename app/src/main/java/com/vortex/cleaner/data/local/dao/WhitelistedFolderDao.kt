package com.vortex.cleaner.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.vortex.cleaner.data.local.entity.WhitelistedFolderEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface WhitelistedFolderDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(folder: WhitelistedFolderEntity)

    @Query("DELETE FROM whitelisted_folders WHERE path = :path")
    suspend fun deleteByPath(path: String)

    @Query("SELECT * FROM whitelisted_folders ORDER BY name COLLATE NOCASE ASC")
    fun observeAll(): Flow<List<WhitelistedFolderEntity>>

    @Query("SELECT path FROM whitelisted_folders")
    suspend fun getAllPathsSnapshot(): List<String>
}
