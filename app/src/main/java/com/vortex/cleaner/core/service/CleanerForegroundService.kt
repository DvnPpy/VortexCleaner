package com.vortex.cleaner.core.service

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.vortex.cleaner.MainActivity
import com.vortex.cleaner.R
import com.vortex.cleaner.VortexCleanerApp
import com.vortex.cleaner.core.scanner.DeepScanConfig
import com.vortex.cleaner.core.scanner.ScanPhase
import com.vortex.cleaner.core.scanner.ScanProgress
import com.vortex.cleaner.core.storage.MoveFilesConfig
import com.vortex.cleaner.core.util.ByteFormatter
import com.vortex.cleaner.domain.repository.StorageRepository
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class CleanerForegroundService : Service() {

    @Inject
    lateinit var storageRepository: StorageRepository

    @Inject
    lateinit var taskCoordinator: CleanerTaskCoordinator

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // Job terpisah agar penghapusan / pemindahan file TETAP bisa dijalankan saat pemindaian berlangsung
    private var scanJob: Job? = null
    private var fileOpJob: Job? = null
    private var cacheTrimJob: Job? = null

    private var lastNotificationUpdateMs: Long = 0L

    companion object {
        const val ACTION_START_FULL_SCAN = "com.vortex.cleaner.action.START_FULL_SCAN"
        const val ACTION_START_APP_SCAN = "com.vortex.cleaner.action.START_APP_SCAN"
        const val ACTION_START_CACHE_TRIM = "com.vortex.cleaner.action.START_CACHE_TRIM"
        const val ACTION_START_BULK_DELETE = "com.vortex.cleaner.action.START_BULK_DELETE"
        const val ACTION_START_MOVE_FILES = "com.vortex.cleaner.action.START_MOVE_FILES"
        const val ACTION_CANCEL = "com.vortex.cleaner.action.CANCEL"
        const val ACTION_CANCEL_SCAN = "com.vortex.cleaner.action.CANCEL_SCAN"
        const val ACTION_CANCEL_FILE_OP = "com.vortex.cleaner.action.CANCEL_FILE_OP"

        private const val NOTIFICATION_ID = 7001
        private const val NOTIFICATION_UPDATE_INTERVAL_MS = 300L

        fun startFullScan(context: Context, coordinator: CleanerTaskCoordinator? = null, config: DeepScanConfig? = null) {
            if (coordinator != null && config != null) {
                coordinator.setPendingScanConfig(config)
            }
            val intent = Intent(context, CleanerForegroundService::class.java).apply {
                action = ACTION_START_FULL_SCAN
            }
            runCatching { ContextCompat.startForegroundService(context, intent) }
        }

        fun startAppScan(context: Context) {
            val intent = Intent(context, CleanerForegroundService::class.java).apply {
                action = ACTION_START_APP_SCAN
            }
            runCatching { ContextCompat.startForegroundService(context, intent) }
        }

        fun startCacheTrim(context: Context) {
            val intent = Intent(context, CleanerForegroundService::class.java).apply {
                action = ACTION_START_CACHE_TRIM
            }
            runCatching { ContextCompat.startForegroundService(context, intent) }
        }

        fun startBulkDelete(context: Context) {
            val intent = Intent(context, CleanerForegroundService::class.java).apply {
                action = ACTION_START_BULK_DELETE
            }
            runCatching { ContextCompat.startForegroundService(context, intent) }
        }

        fun startMoveFiles(context: Context, coordinator: CleanerTaskCoordinator, config: MoveFilesConfig) {
            coordinator.setPendingMoveConfig(config)
            val intent = Intent(context, CleanerForegroundService::class.java).apply {
                action = ACTION_START_MOVE_FILES
            }
            runCatching { ContextCompat.startForegroundService(context, intent) }
        }

        fun cancelActiveTask(context: Context) {
            val intent = Intent(context, CleanerForegroundService::class.java).apply {
                action = ACTION_CANCEL
            }
            runCatching { context.startService(intent) }
        }

        fun cancelScanTask(context: Context) {
            val intent = Intent(context, CleanerForegroundService::class.java).apply {
                action = ACTION_CANCEL_SCAN
            }
            runCatching { context.startService(intent) }
        }

        fun cancelFileOpTask(context: Context) {
            val intent = Intent(context, CleanerForegroundService::class.java).apply {
                action = ACTION_CANCEL_FILE_OP
            }
            runCatching { context.startService(intent) }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CANCEL -> {
                cancelAllTasks()
                return START_NOT_STICKY
            }

            ACTION_CANCEL_SCAN -> {
                scanJob?.cancel()
                scanJob = null
                cacheTrimJob?.cancel()
                cacheTrimJob = null
                taskCoordinator.updateProgress(
                    ScanProgress(phase = ScanPhase.CANCELLED, message = "Pemindaian dibatalkan", isRunning = false)
                )
                stopIfAllIdle()
                return START_NOT_STICKY
            }

            ACTION_CANCEL_FILE_OP -> {
                fileOpJob?.cancel()
                fileOpJob = null
                taskCoordinator.updateFileOpProgress(FileOperationProgress(isRunning = false))
                stopIfAllIdle()
                return START_NOT_STICKY
            }

            ACTION_START_FULL_SCAN -> {
                if (scanJob?.isActive == true) return START_NOT_STICKY
                promoteToForeground(
                    title = "Memindai Penyimpanan...",
                    subtitle = "Memulai pemindaian mendalam sesuai checklist",
                    progressPercent = 0,
                    indeterminate = true
                )
                runFullScanTask(taskCoordinator.getPendingScanConfig())
            }

            ACTION_START_APP_SCAN -> {
                if (scanJob?.isActive == true) return START_NOT_STICKY
                promoteToForeground(
                    title = "Memindai Aplikasi...",
                    subtitle = "Menghitung ukuran APK, data, dan cache aplikasi",
                    progressPercent = 0,
                    indeterminate = true
                )
                runAppScanTask()
            }

            ACTION_START_CACHE_TRIM -> {
                if (cacheTrimJob?.isActive == true) return START_NOT_STICKY
                promoteToForeground(
                    title = "Membersihkan Cache...",
                    subtitle = "Menjalankan pemangkasan cache sistem & aplikasi",
                    progressPercent = 0,
                    indeterminate = true
                )
                runCacheTrimTask()
            }

            ACTION_START_BULK_DELETE -> {
                // Tetap bisa berjalan paralel meskipun scanJob sedang aktif!
                if (fileOpJob?.isActive == true) return START_NOT_STICKY
                promoteToForeground(
                    title = "Menghapus File Terpilih...",
                    subtitle = "Memulai penghapusan permanen",
                    progressPercent = 0,
                    indeterminate = false
                )
                runBulkDeleteTask()
            }

            ACTION_START_MOVE_FILES -> {
                if (fileOpJob?.isActive == true) return START_NOT_STICKY
                promoteToForeground(
                    title = "Memindahkan File & Folder...",
                    subtitle = "Menyalin & memverifikasi item ke folder tujuan",
                    progressPercent = 0,
                    indeterminate = false
                )
                runMoveFilesTask(taskCoordinator.getPendingMoveConfig())
            }

            else -> stopIfAllIdle()
        }
        return START_NOT_STICKY
    }

    private fun runFullScanTask(config: DeepScanConfig) {
        scanJob = serviceScope.launch {
            try {
                val summary = storageRepository.runFullDeepScan(config) { progress ->
                    taskCoordinator.updateProgress(progress)
                    maybeUpdateNotification(
                        title = "VortexCleaner • ${progress.phase.title}",
                        subtitle = buildString {
                            append(progress.message.ifBlank { progress.phase.title })
                            if (progress.processedFiles > 0) append(" • ${progress.processedFiles} file")
                            if (progress.scannedBytes > 0L) append(" (${ByteFormatter.format(progress.scannedBytes)})")
                        },
                        progressPercent = (progress.progressFraction * 100f).toInt().coerceIn(0, 100),
                        indeterminate = progress.isIndeterminate
                    )
                }

                taskCoordinator.updateProgress(
                    ScanProgress(
                        phase = ScanPhase.COMPLETED,
                        message = "Pemindaian selesai: ${summary.totalFilesScanned} file terindeks",
                        processedFiles = summary.totalFilesScanned,
                        totalFiles = summary.totalFilesScanned,
                        scannedBytes = summary.totalScannedBytes,
                        progressFraction = 1f,
                        isRunning = false,
                        isIndeterminate = false
                    )
                )
                taskCoordinator.emitEvent(
                    CleanerTaskEvent.ScanCompleted(
                        totalFiles = summary.totalFilesScanned,
                        duplicateFiles = summary.exactDuplicateFilesCount,
                        similarFiles = summary.similarMediaFilesCount,
                        durationMs = summary.scanDurationMs
                    )
                )
            } catch (_: CancellationException) {
                taskCoordinator.updateProgress(
                    ScanProgress(phase = ScanPhase.CANCELLED, message = "Pemindaian dibatalkan", isRunning = false)
                )
                taskCoordinator.emitEvent(CleanerTaskEvent.TaskCancelled("Pemindaian dibatalkan"))
            } catch (t: Throwable) {
                val err = t.localizedMessage ?: "Gagal memindai penyimpanan"
                taskCoordinator.updateProgress(
                    ScanProgress(phase = ScanPhase.ERROR, message = err, isRunning = false, errorMessage = err)
                )
                taskCoordinator.emitEvent(CleanerTaskEvent.TaskFailed(err))
            } finally {
                scanJob = null
                stopIfAllIdle()
            }
        }
    }

    private fun runAppScanTask() {
        scanJob = serviceScope.launch {
            try {
                val result = storageRepository.scanInstalledApps { progress ->
                    taskCoordinator.updateProgress(progress)
                    maybeUpdateNotification(
                        title = "VortexCleaner • Pindai Aplikasi",
                        subtitle = progress.message,
                        progressPercent = (progress.progressFraction * 100f).toInt().coerceIn(0, 100),
                        indeterminate = progress.isIndeterminate
                    )
                }

                val totalAppUsage = result.totalAppBytes + result.totalDataBytes + result.totalCacheBytes
                taskCoordinator.updateProgress(
                    ScanProgress(
                        phase = ScanPhase.COMPLETED,
                        message = "Pindai aplikasi selesai: ${result.totalApps} aplikasi",
                        processedFiles = result.totalApps,
                        totalFiles = result.totalApps,
                        scannedBytes = totalAppUsage,
                        progressFraction = 1f,
                        isRunning = false
                    )
                )
                taskCoordinator.emitEvent(
                    CleanerTaskEvent.AppScanCompleted(
                        totalApps = result.totalApps,
                        totalBytes = totalAppUsage
                    )
                )
            } catch (_: CancellationException) {
                taskCoordinator.updateProgress(
                    ScanProgress(phase = ScanPhase.CANCELLED, message = "Pindai aplikasi dibatalkan", isRunning = false)
                )
                taskCoordinator.emitEvent(CleanerTaskEvent.TaskCancelled("Pindai aplikasi dibatalkan"))
            } catch (t: Throwable) {
                val err = t.localizedMessage ?: "Gagal memindai aplikasi"
                taskCoordinator.updateProgress(
                    ScanProgress(phase = ScanPhase.ERROR, message = err, isRunning = false, errorMessage = err)
                )
                taskCoordinator.emitEvent(CleanerTaskEvent.TaskFailed(err))
            } finally {
                scanJob = null
                stopIfAllIdle()
            }
        }
    }

    private fun runCacheTrimTask() {
        cacheTrimJob = serviceScope.launch {
            try {
                taskCoordinator.updateProgress(
                    ScanProgress(
                        phase = ScanPhase.CLEANING_CACHE,
                        message = "Membersihkan cache aplikasi & thumbnail...",
                        isRunning = true,
                        isIndeterminate = true
                    )
                )

                val result = storageRepository.executeQuickCacheTrim()
                val detail = if (result.isSuccess) {
                    result.stdout.firstOrNull()?.takeIf { it.isNotBlank() }
                        ?: "Cache berhasil dibersihkan (${result.executedMode.label})"
                } else {
                    result.stderr.firstOrNull()?.takeIf { it.isNotBlank() }
                        ?: "Sebagian cache tidak dapat diakses pada mode ${result.executedMode.label}"
                }

                taskCoordinator.updateProgress(
                    ScanProgress(
                        phase = ScanPhase.COMPLETED,
                        message = detail,
                        progressFraction = 1f,
                        isRunning = false
                    )
                )
                taskCoordinator.emitEvent(
                    CleanerTaskEvent.CacheTrimCompleted(success = result.isSuccess, detailMessage = detail)
                )
            } catch (_: CancellationException) {
                taskCoordinator.updateProgress(
                    ScanProgress(phase = ScanPhase.CANCELLED, message = "Pembersihan cache dibatalkan", isRunning = false)
                )
                taskCoordinator.emitEvent(CleanerTaskEvent.TaskCancelled("Pembersihan cache dibatalkan"))
            } catch (t: Throwable) {
                val err = t.localizedMessage ?: "Gagal membersihkan cache"
                taskCoordinator.updateProgress(
                    ScanProgress(phase = ScanPhase.ERROR, message = err, isRunning = false, errorMessage = err)
                )
                taskCoordinator.emitEvent(CleanerTaskEvent.TaskFailed(err))
            } finally {
                cacheTrimJob = null
                stopIfAllIdle()
            }
        }
    }

    private fun runBulkDeleteTask() {
        fileOpJob = serviceScope.launch {
            try {
                taskCoordinator.updateFileOpProgress(
                    FileOperationProgress(
                        isRunning = true,
                        type = FileOperationType.DELETE,
                        statusMessage = "Menyiapkan penghapusan file & folder..."
                    )
                )

                val selectedFolders = taskCoordinator.getSelectedFoldersSnapshot()
                val result = storageRepository.deleteMarkedFilesAndFolders(selectedFolders) { processed, total, freedBytes, totalBytes, currentItem ->
                    val fraction = if (total > 0) processed.toFloat() / total.toFloat() else 0f
                    taskCoordinator.updateFileOpProgress(
                        FileOperationProgress(
                            isRunning = true,
                            type = FileOperationType.DELETE,
                            processedCount = processed,
                            totalCount = total,
                            processedBytes = freedBytes,
                            totalBytes = totalBytes,
                            currentFileName = currentItem,
                            progressFraction = fraction,
                            statusMessage = "Menghapus $processed/$total item • ${ByteFormatter.format(freedBytes)} dibebaskan"
                        )
                    )
                    maybeUpdateNotification(
                        title = "Menghapus Item ($processed/$total)",
                        subtitle = "$currentItem • ${ByteFormatter.format(freedBytes)} dibebaskan",
                        progressPercent = (fraction * 100f).toInt().coerceIn(0, 100),
                        indeterminate = false
                    )
                }

                taskCoordinator.updateFileOpProgress(FileOperationProgress(isRunning = false))
                taskCoordinator.emitEvent(
                    CleanerTaskEvent.BulkDeleteCompleted(
                        deletedCount = result.deletedCount,
                        failedCount = result.failedCount,
                        freedBytes = result.freedBytes
                    )
                )
            } catch (_: CancellationException) {
                taskCoordinator.updateFileOpProgress(FileOperationProgress(isRunning = false))
                taskCoordinator.emitEvent(CleanerTaskEvent.TaskCancelled("Penghapusan file dibatalkan"))
            } catch (t: Throwable) {
                val err = t.localizedMessage ?: "Gagal menghapus file"
                taskCoordinator.updateFileOpProgress(FileOperationProgress(isRunning = false))
                taskCoordinator.emitEvent(CleanerTaskEvent.TaskFailed(err))
            } finally {
                fileOpJob = null
                stopIfAllIdle()
            }
        }
    }

    private fun runMoveFilesTask(config: MoveFilesConfig) {
        fileOpJob = serviceScope.launch {
            try {
                taskCoordinator.updateFileOpProgress(
                    FileOperationProgress(
                        isRunning = true,
                        type = FileOperationType.MOVE,
                        statusMessage = "Menyiapkan pemindahan file & folder..."
                    )
                )

                val selectedFolders = taskCoordinator.getSelectedFoldersSnapshot()
                val result = storageRepository.moveMarkedFilesAndFolders(selectedFolders, config) { processed, total, movedBytes, totalBytes, currentFile ->
                    val fraction = if (total > 0) processed.toFloat() / total.toFloat() else 0f
                    taskCoordinator.updateFileOpProgress(
                        FileOperationProgress(
                            isRunning = true,
                            type = FileOperationType.MOVE,
                            processedCount = processed,
                            totalCount = total,
                            processedBytes = movedBytes,
                            totalBytes = totalBytes,
                            currentFileName = currentFile,
                            progressFraction = fraction,
                            statusMessage = "Memindahkan $processed/$total item • ${ByteFormatter.format(movedBytes)}"
                        )
                    )
                    maybeUpdateNotification(
                        title = "Memindahkan Item ($processed/$total)",
                        subtitle = "$currentFile • ${ByteFormatter.format(movedBytes)}",
                        progressPercent = (fraction * 100f).toInt().coerceIn(0, 100),
                        indeterminate = false
                    )
                }

                taskCoordinator.updateFileOpProgress(FileOperationProgress(isRunning = false))
                taskCoordinator.emitEvent(
                    CleanerTaskEvent.MoveFilesCompleted(
                        movedCount = result.movedCount,
                        failedCount = result.failedCount,
                        movedBytes = result.movedBytes,
                        failureReason = result.failureReason
                    )
                )
            } catch (_: CancellationException) {
                taskCoordinator.updateFileOpProgress(FileOperationProgress(isRunning = false))
                taskCoordinator.emitEvent(CleanerTaskEvent.TaskCancelled("Pemindahan file dibatalkan"))
            } catch (t: Throwable) {
                val err = t.localizedMessage ?: "Gagal memindahkan file"
                taskCoordinator.updateFileOpProgress(FileOperationProgress(isRunning = false))
                taskCoordinator.emitEvent(CleanerTaskEvent.TaskFailed(err))
            } finally {
                fileOpJob = null
                stopIfAllIdle()
            }
        }
    }

    private fun cancelAllTasks() {
        scanJob?.cancel()
        fileOpJob?.cancel()
        cacheTrimJob?.cancel()
        scanJob = null
        fileOpJob = null
        cacheTrimJob = null
        taskCoordinator.updateProgress(
            ScanProgress(phase = ScanPhase.CANCELLED, message = "Operasi dibatalkan", isRunning = false)
        )
        taskCoordinator.updateFileOpProgress(FileOperationProgress(isRunning = false))
        stopForegroundAndSelf()
    }

    private fun stopIfAllIdle() {
        val anyRunning = scanJob?.isActive == true ||
            fileOpJob?.isActive == true ||
            cacheTrimJob?.isActive == true
        if (!anyRunning) {
            stopForegroundAndSelf()
        }
    }

    private fun promoteToForeground(
        title: String,
        subtitle: String,
        progressPercent: Int,
        indeterminate: Boolean
    ) {
        val notification = buildNotification(title, subtitle, progressPercent, indeterminate)
        val foregroundType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, foregroundType)
    }

    private fun maybeUpdateNotification(
        title: String,
        subtitle: String,
        progressPercent: Int,
        indeterminate: Boolean
    ) {
        val now = System.currentTimeMillis()
        if (now - lastNotificationUpdateMs < NOTIFICATION_UPDATE_INTERVAL_MS) return
        lastNotificationUpdateMs = now

        val notification = buildNotification(title, subtitle, progressPercent, indeterminate)
        val manager = getSystemService(NotificationManager::class.java)
        manager?.notify(NOTIFICATION_ID, notification)
    }

    private fun buildNotification(
        title: String,
        subtitle: String,
        progressPercent: Int,
        indeterminate: Boolean
    ): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            this,
            0,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val cancelIntent = Intent(this, CleanerForegroundService::class.java).apply {
            action = ACTION_CANCEL
        }
        val cancelPendingIntent = PendingIntent.getService(
            this,
            1,
            cancelIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, VortexCleanerApp.CLEANER_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(title)
            .setContentText(subtitle)
            .setStyle(NotificationCompat.BigTextStyle().bigText(subtitle))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setContentIntent(contentPendingIntent)
            .setProgress(100, progressPercent, indeterminate)
            .addAction(0, "Batal", cancelPendingIntent)
            .build()
    }

    private fun stopForegroundAndSelf() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        scanJob?.cancel()
        fileOpJob?.cancel()
        cacheTrimJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }
}
