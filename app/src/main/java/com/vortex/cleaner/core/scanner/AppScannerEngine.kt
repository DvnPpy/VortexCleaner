package com.vortex.cleaner.core.scanner

import android.app.AppOpsManager
import android.app.usage.StorageStatsManager
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import android.os.Process
import android.os.storage.StorageManager
import com.vortex.cleaner.core.di.IoDispatcher
import com.vortex.cleaner.core.shell.ElevatedShellExecutor
import com.vortex.cleaner.data.local.dao.AppStorageDao
import com.vortex.cleaner.data.local.entity.AppStorageEntity
import com.vortex.cleaner.data.local.entity.PrivilegeMode
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

data class AppScanResult(
    val totalApps: Int,
    val totalAppBytes: Long,
    val totalDataBytes: Long,
    val totalCacheBytes: Long,
    val hasExactUsageStats: Boolean
)

@Singleton
class AppScannerEngine @Inject constructor(
    @ApplicationContext private val context: Context,
    private val appStorageDao: AppStorageDao,
    private val elevatedShellExecutor: ElevatedShellExecutor,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher
) {

    fun hasUsageStatsPermission(): Boolean {
        return runCatching {
            val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
            val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                appOps.unsafeCheckOpNoThrow(
                    AppOpsManager.OPSTR_GET_USAGE_STATS,
                    Process.myUid(),
                    context.packageName
                )
            } else {
                @Suppress("DEPRECATION")
                appOps.checkOpNoThrow(
                    AppOpsManager.OPSTR_GET_USAGE_STATS,
                    Process.myUid(),
                    context.packageName
                )
            }
            mode == AppOpsManager.MODE_ALLOWED
        }.getOrDefault(false)
    }

    /**
     * Memindai seluruh aplikasi terpasang dan membaca ukuran APK, Data pengguna, serta Cache.
     * - Jika izin Usage Access belum aktif namun Root/Shizuku tersedia, otomatis coba buka lewat `appops`.
     * - Menggunakan StorageStatsManager untuk data 100% akurat, dengan fallback ukuran APK + Android/data.
     */
    suspend fun scanInstalledApps(
        onProgress: (ScanProgress) -> Unit = {}
    ): AppScanResult = withContext(ioDispatcher) {
        val pm = context.packageManager
        val storageStatsManager: StorageStatsManager? = context.getSystemService(StorageStatsManager::class.java)
        var hasUsageStats = hasUsageStatsPermission()

        // Jika diblokir Setelan Terbatas (Samsung/Android 13+) namun Root/Shizuku aktif, buka otomatis
        val activeMode = elevatedShellExecutor.detectAndRefreshPrivilegeMode()
        if (!hasUsageStats && activeMode != PrivilegeMode.STANDARD) {
            elevatedShellExecutor.grantUsageAccessViaShell(context.packageName)
            hasUsageStats = hasUsageStatsPermission()
        }

        // Fallback ukuran /Android/data & /Android/obb via Shizuku/Root jika Usage Stats tetap belum aktif
        val elevatedExtSizes = if (!hasUsageStats && activeMode != PrivilegeMode.STANDARD) {
            elevatedShellExecutor.getElevatedAppExternalDataSizes()
        } else {
            emptyMap()
        }

        val userHandle = Process.myUserHandle()
        val extRoot = Environment.getExternalStorageDirectory().absolutePath

        val installedApps = pm.getInstalledApplications(PackageManager.GET_META_DATA)
        val total = installedApps.size
        val now = System.currentTimeMillis()
        val results = ArrayList<AppStorageEntity>(total)

        var sumApp = 0L
        var sumData = 0L
        var sumCache = 0L

        installedApps.forEachIndexed { index, appInfo ->
            ensureActive()

            val pkg = appInfo.packageName
            val appName = runCatching { pm.getApplicationLabel(appInfo).toString() }
                .getOrDefault(pkg)
            val versionName = runCatching {
                pm.getPackageInfo(pkg, 0).versionName.orEmpty()
            }.getOrDefault("")
            val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0 &&
                (appInfo.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0

            var appBytes = 0L
            var dataBytes = 0L
            var cacheBytes = 0L
            var exact = false

            if (hasUsageStats && storageStatsManager != null) {
                runCatching {
                    val stats = storageStatsManager.queryStatsForPackage(
                        StorageManager.UUID_DEFAULT,
                        pkg,
                        userHandle
                    )
                    appBytes = stats.appBytes
                    cacheBytes = stats.cacheBytes
                    // Di Android, stats.dataBytes sudah mencakup stats.cacheBytes, jadi pisahkan data murni
                    dataBytes = (stats.dataBytes - stats.cacheBytes).coerceAtLeast(0L)
                    exact = true
                }
            }

            val externalDataBytes = elevatedExtSizes[pkg]
                ?: (calculateDirectorySizeSafe(File("$extRoot/Android/data/$pkg")) +
                    calculateDirectorySizeSafe(File("$extRoot/Android/obb/$pkg")))

            if (!exact) {
                appBytes = calculateApkSize(appInfo)
                dataBytes = externalDataBytes
                cacheBytes = calculateDirectorySizeSafe(File("$extRoot/Android/data/$pkg/cache"))
            }

            val totalBytes = appBytes + dataBytes + cacheBytes
            sumApp += appBytes
            sumData += dataBytes
            sumCache += cacheBytes

            results.add(
                AppStorageEntity(
                    packageName = pkg,
                    appName = appName,
                    versionName = versionName,
                    isSystemApp = isSystem,
                    appBytes = appBytes,
                    dataBytes = dataBytes,
                    cacheBytes = cacheBytes,
                    externalDataBytes = externalDataBytes,
                    totalBytes = totalBytes,
                    hasExactUsageStats = exact,
                    lastScannedAt = now
                )
            )

            if (index % 8 == 0 || index == total - 1) {
                onProgress(
                    ScanProgress(
                        phase = ScanPhase.SCANNING_APPS,
                        message = "Memindai aplikasi (${index + 1}/$total)",
                        processedFiles = index + 1,
                        totalFiles = total,
                        scannedBytes = sumApp + sumData + sumCache,
                        currentPath = appName,
                        progressFraction = (index + 1).toFloat() / total.coerceAtLeast(1),
                        isRunning = true,
                        isIndeterminate = false
                    )
                )
            }
        }

        appStorageDao.replaceAllApps(results)

        AppScanResult(
            totalApps = results.size,
            totalAppBytes = sumApp,
            totalDataBytes = sumData,
            totalCacheBytes = sumCache,
            hasExactUsageStats = hasUsageStats
        )
    }

    private fun calculateApkSize(appInfo: ApplicationInfo): Long {
        var total = 0L
        runCatching {
            if (!appInfo.sourceDir.isNullOrEmpty()) {
                total += File(appInfo.sourceDir).length()
            }
            appInfo.splitSourceDirs?.forEach { split ->
                total += File(split).length()
            }
        }
        return total
    }

    private fun calculateDirectorySizeSafe(dir: File): Long {
        if (!dir.exists() || !dir.isDirectory || !dir.canRead()) return 0L
        var total = 0L
        val visitedCanonicalDirs = HashSet<String>(32)
        runCatching { dir.canonicalPath }.getOrNull()?.let { visitedCanonicalDirs.add(it) }

        val stack = ArrayDeque<File>()
        stack.addLast(dir)
        var visited = 0
        while (stack.isNotEmpty() && visited < 4000) {
            val current = stack.removeLast()
            val children = runCatching { current.listFiles() }.getOrNull() ?: continue
            for (child in children) {
                visited++
                if (child.isDirectory) {
                    val canonical = runCatching { child.canonicalPath }.getOrNull()
                    if (canonical == null || visitedCanonicalDirs.add(canonical)) {
                        stack.addLast(child)
                    }
                } else {
                    total += runCatching { child.length() }.getOrDefault(0L)
                }
            }
        }
        return total
    }
}
