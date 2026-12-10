package com.vortex.cleaner.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.vortex.cleaner.data.local.dao.AppStorageDao
import com.vortex.cleaner.data.local.dao.FileDao
import com.vortex.cleaner.data.local.dao.WhitelistedFolderDao
import com.vortex.cleaner.data.local.entity.AppStorageEntity
import com.vortex.cleaner.data.local.entity.FileCategory
import com.vortex.cleaner.data.local.entity.FileEntity
import com.vortex.cleaner.data.local.entity.MediaMetadata
import com.vortex.cleaner.data.local.entity.PrivilegeMode
import com.vortex.cleaner.data.local.entity.ScanSummary
import com.vortex.cleaner.data.local.entity.StorageLocation
import com.vortex.cleaner.data.local.entity.WhitelistedFolderEntity
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import org.json.JSONArray
import org.json.JSONObject
import javax.inject.Singleton

class CleanerTypeConverters {

    @TypeConverter
    fun fromFileCategory(category: FileCategory): String = category.name

    @TypeConverter
    fun toFileCategory(value: String): FileCategory {
        return runCatching { FileCategory.valueOf(value) }.getOrDefault(FileCategory.OTHERS)
    }

    @TypeConverter
    fun fromStorageLocation(location: StorageLocation): String = location.name

    @TypeConverter
    fun toStorageLocation(value: String): StorageLocation {
        return runCatching { StorageLocation.valueOf(value) }.getOrDefault(StorageLocation.INTERNAL)
    }

    @TypeConverter
    fun fromPrivilegeMode(mode: PrivilegeMode): String = mode.name

    @TypeConverter
    fun toPrivilegeMode(value: String): PrivilegeMode {
        return runCatching { PrivilegeMode.valueOf(value) }.getOrDefault(PrivilegeMode.STANDARD)
    }

    @TypeConverter
    fun fromCategorySizeMap(map: Map<FileCategory, Long>?): String {
        if (map.isNullOrEmpty()) return "{}"
        val jsonObject = JSONObject()
        map.forEach { (category, bytes) ->
            jsonObject.put(category.name, bytes)
        }
        return jsonObject.toString()
    }

    @TypeConverter
    fun toCategorySizeMap(jsonString: String?): Map<FileCategory, Long> {
        if (jsonString.isNullOrBlank()) return emptyMap()
        val result = mutableMapOf<FileCategory, Long>()
        return runCatching {
            val jsonObject = JSONObject(jsonString)
            val keys = jsonObject.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val category = runCatching { FileCategory.valueOf(key) }.getOrNull()
                if (category != null) {
                    result[category] = jsonObject.optLong(key, 0L)
                }
            }
            result
        }.getOrDefault(emptyMap())
    }

    @TypeConverter
    fun fromStringList(list: List<String>?): String {
        if (list.isNullOrEmpty()) return "[]"
        val jsonArray = JSONArray()
        list.forEach { jsonArray.put(it) }
        return jsonArray.toString()
    }

    @TypeConverter
    fun toStringList(jsonString: String?): List<String> {
        if (jsonString.isNullOrBlank()) return emptyList()
        return runCatching {
            val jsonArray = JSONArray(jsonString)
            List(jsonArray.length()) { index -> jsonArray.optString(index) }
        }.getOrDefault(emptyList())
    }
}

@Database(
    entities = [
        FileEntity::class,
        MediaMetadata::class,
        ScanSummary::class,
        AppStorageEntity::class,
        WhitelistedFolderEntity::class
    ],
    version = 3,
    exportSchema = true
)
@TypeConverters(CleanerTypeConverters::class)
abstract class CleanerDatabase : RoomDatabase() {

    abstract fun fileDao(): FileDao
    abstract fun appStorageDao(): AppStorageDao
    abstract fun whitelistedFolderDao(): WhitelistedFolderDao

    companion object {
        const val DATABASE_NAME = "vortex_cleaner_index.db"

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `whitelisted_folders` (
                        `path` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `storage_location` TEXT NOT NULL,
                        `locked_at` INTEGER NOT NULL,
                        PRIMARY KEY(`path`)
                    )
                    """.trimIndent()
                )
            }
        }
    }
}

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideCleanerDatabase(
        @ApplicationContext context: Context
    ): CleanerDatabase {
        return Room.databaseBuilder(
            context,
            CleanerDatabase::class.java,
            CleanerDatabase.DATABASE_NAME
        )
            .setJournalMode(RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING)
            .addMigrations(CleanerDatabase.MIGRATION_2_3)
            .fallbackToDestructiveMigration()
            .build()
    }

    @Provides
    @Singleton
    fun provideFileDao(database: CleanerDatabase): FileDao {
        return database.fileDao()
    }

    @Provides
    @Singleton
    fun provideAppStorageDao(database: CleanerDatabase): AppStorageDao {
        return database.appStorageDao()
    }

    @Provides
    @Singleton
    fun provideWhitelistedFolderDao(database: CleanerDatabase): WhitelistedFolderDao {
        return database.whitelistedFolderDao()
    }
}
