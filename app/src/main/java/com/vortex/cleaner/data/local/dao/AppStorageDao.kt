package com.vortex.cleaner.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.vortex.cleaner.data.local.entity.AppStorageEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface AppStorageDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertApps(apps: List<AppStorageEntity>)

    @Query("DELETE FROM app_storage_usage")
    suspend fun clearAllApps()

    @Transaction
    suspend fun replaceAllApps(apps: List<AppStorageEntity>) {
        clearAllApps()
        apps.chunked(200).forEach { batch ->
            insertApps(batch)
        }
    }

    @Query("SELECT * FROM app_storage_usage ORDER BY total_bytes DESC")
    fun observeAllApps(): Flow<List<AppStorageEntity>>

    @Query("SELECT COUNT(package_name) FROM app_storage_usage")
    fun observeAppCount(): Flow<Int>

    @Query("SELECT COALESCE(SUM(total_bytes), 0) FROM app_storage_usage")
    fun observeTotalAppsBytes(): Flow<Long>
}
