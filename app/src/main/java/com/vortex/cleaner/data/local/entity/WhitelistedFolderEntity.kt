package com.vortex.cleaner.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "whitelisted_folders")
data class WhitelistedFolderEntity(
    @PrimaryKey
    @ColumnInfo(name = "path")
    val path: String,

    @ColumnInfo(name = "name")
    val name: String,

    @ColumnInfo(name = "storage_location")
    val storageLocation: StorageLocation = StorageLocation.INTERNAL,

    @ColumnInfo(name = "locked_at")
    val lockedAt: Long = System.currentTimeMillis()
)

object WhitelistPathMatcher {

    fun normalize(path: String): String {
        val trimmed = path.trim().trimEnd('/')
        return trimmed.ifEmpty { "/" }
    }

    /**
     * Mengembalikan true jika `targetPath` adalah folder yang dikunci itu sendiri
     * ATAU berada di dalam subfolder/file dari folder yang dikunci.
     */
    fun isPathProtectedByFolder(
        targetPath: String,
        whitelistedFolderPaths: Collection<String>
    ): Boolean {
        if (whitelistedFolderPaths.isEmpty()) return false
        val normTarget = normalize(targetPath)
        for (rawFolder in whitelistedFolderPaths) {
            val normFolder = normalize(rawFolder)
            if (normTarget == normFolder || normTarget.startsWith("$normFolder/")) {
                return true
            }
        }
        return false
    }

    /**
     * Mengembalikan true jika `folderPath` terkunci secara langsung di daftar Whitelist.
     */
    fun isDirectlyWhitelisted(
        folderPath: String,
        whitelistedFolderPaths: Collection<String>
    ): Boolean {
        if (whitelistedFolderPaths.isEmpty()) return false
        val normFolder = normalize(folderPath)
        return whitelistedFolderPaths.any { normalize(it) == normFolder }
    }

    /**
     * Mengembalikan true jika `folderPath` terkunci secara otomatis karena salah satu folder induknya dikunci.
     */
    fun isInheritedFromAncestor(
        folderPath: String,
        whitelistedFolderPaths: Collection<String>
    ): Boolean {
        if (whitelistedFolderPaths.isEmpty()) return false
        val normFolder = normalize(folderPath)
        return whitelistedFolderPaths.any { rawAncestor ->
            val normAncestor = normalize(rawAncestor)
            normFolder.startsWith("$normAncestor/")
        }
    }

    /**
     * Mengembalikan true jika di dalam `folderPath` terdapat subfolder atau file yang dikunci (Whitelist),
     * sehingga penghapusan folder ini HARUS dilakukan secara selektif (tidak boleh `rm -rf` langsung).
     */
    fun containsProtectedDescendant(
        folderPath: String,
        whitelistedFolderPaths: Collection<String>,
        whitelistedFilePaths: Collection<String>
    ): Boolean {
        val prefix = normalize(folderPath) + "/"
        if (whitelistedFolderPaths.any { normalize(it).startsWith(prefix) }) {
            return true
        }
        if (whitelistedFilePaths.any { normalize(it).startsWith(prefix) }) {
            return true
        }
        return false
    }
}
