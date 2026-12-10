package com.vortex.cleaner.core.shell

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import androidx.core.content.ContextCompat
import com.topjohnwu.superuser.Shell
import com.topjohnwu.superuser.io.SuFile
import com.vortex.cleaner.core.di.IoDispatcher
import com.vortex.cleaner.data.local.entity.PrivilegeMode
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.lang.reflect.Method
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

data class ShellExecutionResult(
    val exitCode: Int,
    val stdout: List<String>,
    val stderr: List<String>,
    val executedMode: PrivilegeMode
) {
    val isSuccess: Boolean get() = exitCode == 0
}

data class RawShellFileEntry(
    val absolutePath: String,
    val sizeBytes: Long,
    val lastModifiedEpochMs: Long,
    val isDirectory: Boolean
)

data class DeleteBatchResult(
    val deletedPaths: List<String>,
    val failedPaths: List<String>,
    val executedMode: PrivilegeMode
)

@Singleton
class ElevatedShellExecutor @Inject constructor(
    @ApplicationContext private val context: Context,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher
) {
    companion object {
        private const val SHIZUKU_PERMISSION_REQUEST_CODE = 9001
        private const val SHELL_CHUNK_SIZE = 80 // Menjaga batas ARG_MAX pada Linux shell
    }

    private val _privilegeMode = MutableStateFlow(PrivilegeMode.STANDARD)
    val privilegeMode: StateFlow<PrivilegeMode> = _privilegeMode.asStateFlow()

    private val _shizukuBinderReady = MutableStateFlow(false)
    val shizukuBinderReady: StateFlow<Boolean> = _shizukuBinderReady.asStateFlow()

    private val _shizukuPermissionGranted = MutableStateFlow(false)
    val shizukuPermissionGranted: StateFlow<Boolean> = _shizukuPermissionGranted.asStateFlow()

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
        _shizukuBinderReady.value = true
        _shizukuPermissionGranted.value = checkShizukuPermissionInternal()
        refreshPrivilegeModeSync()
    }

    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        _shizukuBinderReady.value = false
        _shizukuPermissionGranted.value = false
        refreshPrivilegeModeSync()
    }

    private val permissionResultListener =
        Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
            if (requestCode == SHIZUKU_PERMISSION_REQUEST_CODE) {
                _shizukuPermissionGranted.value = (grantResult == PackageManager.PERMISSION_GRANTED)
                refreshPrivilegeModeSync()
            }
        }

    // Method reflektif untuk Shizuku.newProcess agar kompatibel penuh dengan Shizuku API 13.1.5+
    private val shizukuNewProcessMethod: Method? by lazy {
        runCatching {
            Shizuku::class.java.getDeclaredMethod(
                "newProcess",
                Array<String>::class.java,
                Array<String>::class.java,
                String::class.java
            ).apply {
                isAccessible = true
            }
        }.getOrNull()
    }

    init {
        registerShizukuListeners()
    }

    fun registerShizukuListeners() {
        runCatching {
            Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
            Shizuku.addBinderDeadListener(binderDeadListener)
            Shizuku.addRequestPermissionResultListener(permissionResultListener)
        }
    }

    fun unregisterShizukuListeners() {
        runCatching {
            Shizuku.removeBinderReceivedListener(binderReceivedListener)
            Shizuku.removeBinderDeadListener(binderDeadListener)
            Shizuku.removeRequestPermissionResultListener(permissionResultListener)
        }
    }

    fun isAllFilesAccessGranted(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.READ_EXTERNAL_STORAGE
            ) == PackageManager.PERMISSION_GRANTED
        }
    }

    fun isRootAvailableCached(): Boolean {
        return runCatching { Shell.isAppGrantedRoot() == true }.getOrDefault(false)
    }

    fun isShizukuBinderAlive(): Boolean {
        return runCatching { Shizuku.pingBinder() }.getOrDefault(false)
    }

    fun isShizukuAvailable(): Boolean {
        return runCatching {
            Shizuku.pingBinder() && checkShizukuPermissionInternal()
        }.getOrDefault(false)
    }

    private fun checkShizukuPermissionInternal(): Boolean {
        return runCatching {
            if (!Shizuku.pingBinder()) return false
            if (Shizuku.isPreV11()) return false
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
    }

    fun requestShizukuPermission(): Boolean {
        return runCatching {
            if (!Shizuku.pingBinder()) {
                _shizukuBinderReady.value = false
                return false
            }
            _shizukuBinderReady.value = true
            if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
                _shizukuPermissionGranted.value = true
                refreshPrivilegeModeSync()
                return true
            }
            if (Shizuku.shouldShowRequestPermissionRationale()) {
                return false
            }
            Shizuku.requestPermission(SHIZUKU_PERMISSION_REQUEST_CODE)
            true
        }.getOrDefault(false)
    }

    suspend fun detectAndRefreshPrivilegeMode(): PrivilegeMode = withContext(ioDispatcher) {
        val hasRoot = runCatching {
            val shell = Shell.getShell()
            shell.isRoot
        }.getOrDefault(false)

        val binderAlive = isShizukuBinderAlive()
        _shizukuBinderReady.value = binderAlive
        val shizukuGranted = binderAlive && checkShizukuPermissionInternal()
        _shizukuPermissionGranted.value = shizukuGranted

        val mode = when {
            hasRoot -> PrivilegeMode.ROOT
            shizukuGranted -> PrivilegeMode.SHIZUKU
            else -> PrivilegeMode.STANDARD
        }
        _privilegeMode.value = mode
        mode
    }

    private fun refreshPrivilegeModeSync() {
        val hasRoot = isRootAvailableCached()
        _privilegeMode.value = when {
            hasRoot -> PrivilegeMode.ROOT
            isShizukuAvailable() -> PrivilegeMode.SHIZUKU
            else -> PrivilegeMode.STANDARD
        }
    }

    /**
     * Penghapusan massal berkecepatan tinggi menggunakan `toybox rm -rf` pada mode Root/Shizuku,
     * dan otomatis fallback ke Standard File.deleteRecursively() jika berada di mode Standard.
     */
    suspend fun executeDirectDelete(targetPaths: List<String>): Int {
        return executeDirectDeleteDetailed(targetPaths).deletedPaths.size
    }

    suspend fun executeDirectDeleteDetailed(targetPaths: List<String>): DeleteBatchResult =
        withContext(ioDispatcher) {
            val activeMode = detectAndRefreshPrivilegeMode()
            if (targetPaths.isEmpty()) {
                return@withContext DeleteBatchResult(emptyList(), emptyList(), activeMode)
            }

            val deletedPaths = mutableListOf<String>()
            val failedPaths = mutableListOf<String>()

            val sanitizedPaths = targetPaths
                .map { it.trim() }
                .distinct()
                .filter { path ->
                    if (path.isNotEmpty() && isSafeDeletionTarget(path)) {
                        true
                    } else {
                        if (path.isNotEmpty()) failedPaths.add(path)
                        false
                    }
                }

            if (sanitizedPaths.isEmpty()) {
                return@withContext DeleteBatchResult(deletedPaths, failedPaths, activeMode)
            }

            when (activeMode) {
                PrivilegeMode.ROOT, PrivilegeMode.SHIZUKU -> {
                    sanitizedPaths.chunked(SHELL_CHUNK_SIZE).forEach { chunk ->
                        val escapedArgs = chunk.joinToString(" ") { escapeShellArg(it) }
                        val command = "toybox rm -rf $escapedArgs 2>/dev/null || rm -rf $escapedArgs"
                        val result = executeShellCommand(command, activeMode)
                        if (result.isSuccess) {
                            deletedPaths.addAll(chunk)
                        } else {
                            // Fallback granular per file jika batch gagal
                            chunk.forEach { singlePath ->
                                val singleCmd =
                                    "toybox rm -rf ${escapeShellArg(singlePath)} 2>/dev/null || rm -rf ${escapeShellArg(singlePath)}"
                                val singleSuccess = executeShellCommand(singleCmd, activeMode).isSuccess ||
                                    runCatching { File(singlePath).deleteRecursively() }.getOrDefault(false)
                                if (singleSuccess) {
                                    deletedPaths.add(singlePath)
                                } else {
                                    failedPaths.add(singlePath)
                                }
                            }
                        }
                    }
                }

                PrivilegeMode.STANDARD -> {
                    sanitizedPaths.forEach { path ->
                        val deleted = runCatching {
                            val file = File(path)
                            if (!file.exists()) true else file.deleteRecursively()
                        }.getOrDefault(false)
                        if (deleted) {
                            deletedPaths.add(path)
                        } else {
                            failedPaths.add(path)
                        }
                    }
                }
            }

            DeleteBatchResult(
                deletedPaths = deletedPaths,
                failedPaths = failedPaths,
                executedMode = activeMode
            )
        }

    /**
     * Membersihkan seluruh cache aplikasi menggunakan `pm trim-caches` dan penyapuan langsung
     * direktori cache `/storage/emulated/0/Android/data/ * /cache` serta `/data/user/0/ * /cache` (khusus Root).
     */
    suspend fun executeSystemAndAppCacheTrim(): ShellExecutionResult = withContext(ioDispatcher) {
        val activeMode = detectAndRefreshPrivilegeMode()
        when (activeMode) {
            PrivilegeMode.ROOT -> {
                val commands = listOf(
                    "pm trim-caches 999999999999",
                    "find /data/media/0/Android/data/*/cache -mindepth 1 -maxdepth 2 -exec toybox rm -rf {} + 2>/dev/null",
                    "find /data/user/0/*/cache -mindepth 1 -maxdepth 2 -exec toybox rm -rf {} + 2>/dev/null",
                    "find /data/user/0/*/code_cache -mindepth 1 -maxdepth 2 -exec toybox rm -rf {} + 2>/dev/null"
                )
                executeShellCommand(commands.joinToString(" ; "), PrivilegeMode.ROOT)
            }

            PrivilegeMode.SHIZUKU -> {
                val commands = listOf(
                    "pm trim-caches 999999999999",
                    "find /storage/emulated/0/Android/data/*/cache -mindepth 1 -maxdepth 2 -exec toybox rm -rf {} + 2>/dev/null"
                )
                executeShellCommand(commands.joinToString(" ; "), PrivilegeMode.SHIZUKU)
            }

            PrivilegeMode.STANDARD -> {
                val extRoot = Environment.getExternalStorageDirectory().absolutePath
                val publicCacheDirs = listOf(
                    "$extRoot/DCIM/.thumbnails",
                    "$extRoot/Pictures/.thumbnails",
                    "$extRoot/Movies/.thumbnails",
                    "$extRoot/Download/.thumbnails"
                )
                var cleared = 0
                publicCacheDirs.forEach { dirPath ->
                    val dir = File(dirPath)
                    if (dir.exists() && dir.isDirectory) {
                        dir.listFiles()?.forEach { child ->
                            if (runCatching { child.deleteRecursively() }.getOrDefault(false)) {
                                cleared++
                            }
                        }
                    }
                }
                ShellExecutionResult(
                    exitCode = 0,
                    stdout = listOf("Pembersihan cache standar selesai: $cleared item dihapus"),
                    stderr = emptyList(),
                    executedMode = PrivilegeMode.STANDARD
                )
            }
        }
    }

    /**
     * Membuka kunci Setelan Terbatas (Android 13+/Samsung One UI) & langsung memberikan izin
     * `GET_USAGE_STATS` melalui Shizuku (UID 2000) atau Root (UID 0).
     */
    suspend fun grantUsageAccessViaShell(packageName: String = context.packageName): Boolean =
        withContext(ioDispatcher) {
            val activeMode = detectAndRefreshPrivilegeMode()
            if (activeMode == PrivilegeMode.STANDARD) return@withContext false

            val safePkg = escapeShellArg(packageName)
            val command = buildString {
                append("appops set --uid $safePkg ACCESS_RESTRICTED_SETTINGS allow 2>/dev/null ; ")
                append("appops set $safePkg ACCESS_RESTRICTED_SETTINGS allow 2>/dev/null ; ")
                append("appops set --uid $safePkg GET_USAGE_STATS allow 2>/dev/null ; ")
                append("appops set $safePkg GET_USAGE_STATS allow 2>/dev/null ; ")
                append("cmd appops set $safePkg GET_USAGE_STATS allow 2>/dev/null")
            }
            val result = executeShellCommand(command, activeMode)
            result.exitCode == 0 || result.stderr.isEmpty()
        }

    /**
     * Membaca ukuran direktori `/Android/data/<pkg>` & `/Android/obb/<pkg>` secara cepat via `du -sk`
     * pada mode Root / Shizuku sebagai fallback bila izin Usage Stats belum diberikan.
     */
    suspend fun getElevatedAppExternalDataSizes(): Map<String, Long> = withContext(ioDispatcher) {
        val activeMode = detectAndRefreshPrivilegeMode()
        if (activeMode == PrivilegeMode.STANDARD) return@withContext emptyMap()

        val extRoot = Environment.getExternalStorageDirectory().absolutePath
        val dataDir = escapeShellArg("$extRoot/Android/data")
        val obbDir = escapeShellArg("$extRoot/Android/obb")
        val command =
            "toybox du -sk $dataDir/* $obbDir/* 2>/dev/null || du -sk $dataDir/* $obbDir/* 2>/dev/null"
        val result = executeShellCommand(command, activeMode)
        if (result.stdout.isEmpty()) return@withContext emptyMap()

        val totals = HashMap<String, Long>(result.stdout.size)
        for (line in result.stdout) {
            val trimmed = line.trim()
            if (trimmed.isEmpty()) continue
            val parts = trimmed.split('\t', ' ', limit = 2).filter { it.isNotBlank() }
            if (parts.size < 2) continue
            val kb = parts[0].toLongOrNull() ?: continue
            val dirPath = parts[1].trim().trimEnd('/')
            val pkg = dirPath.substringAfterLast('/')
            if (pkg.isNotEmpty() && pkg.contains('.')) {
                totals[pkg] = (totals[pkg] ?: 0L) + (kb * 1024L)
            }
        }
        totals
    }

    /**
     * Memindai direktori terproteksi (seperti `/storage/emulated/0/Android/data` atau `/Android/obb`)
     * menggunakan `toybox find` + `stat` melalui Shizuku/Root dan mem-parsing outputnya menjadi `RawShellFileEntry`.
     */
    suspend fun listFilesElevated(rootDirectoryPath: String): List<RawShellFileEntry> =
        withContext(ioDispatcher) {
            val activeMode = detectAndRefreshPrivilegeMode()
            if (activeMode == PrivilegeMode.STANDARD) return@withContext emptyList()

            val escapedRoot = escapeShellArg(rootDirectoryPath)
            // Menggunakan toybox find + stat dengan delimiter '|' agar aman terhadap nama file berspasi
            val command =
                "toybox find $escapedRoot -type f -exec toybox stat -c \"%s|%Y|%n\" {} + 2>/dev/null"
            val result = executeShellCommand(command, activeMode)

            if (result.stdout.isEmpty()) return@withContext emptyList()

            val entries = ArrayList<RawShellFileEntry>(result.stdout.size)
            for (line in result.stdout) {
                if (line.isBlank()) continue
                val firstPipe = line.indexOf('|')
                if (firstPipe <= 0) continue
                val secondPipe = line.indexOf('|', firstPipe + 1)
                if (secondPipe <= firstPipe) continue

                val sizeStr = line.substring(0, firstPipe).trim()
                val timeSecStr = line.substring(firstPipe + 1, secondPipe).trim()
                val filePath = line.substring(secondPipe + 1).trim()

                val sizeBytes = sizeStr.toLongOrNull() ?: continue
                val timeMs = (timeSecStr.toLongOrNull() ?: 0L) * 1000L

                if (filePath.isNotEmpty()) {
                    entries.add(
                        RawShellFileEntry(
                            absolutePath = filePath,
                            sizeBytes = sizeBytes,
                            lastModifiedEpochMs = timeMs,
                            isDirectory = false
                        )
                    )
                }
            }
            entries
        }

    /**
     * Membaca 1 tingkat anak langsung (folder & file) dari direktori terproteksi menggunakan Shizuku/Root
     * untuk mendukung Mode Folder WizTree pada `/Android/data` dan `/Android/obb`.
     */
    suspend fun listDirectChildrenElevated(rootDirectoryPath: String): List<RawShellFileEntry> =
        withContext(ioDispatcher) {
            val activeMode = detectAndRefreshPrivilegeMode()
            if (activeMode == PrivilegeMode.STANDARD) return@withContext emptyList()

            val escapedRoot = escapeShellArg(rootDirectoryPath)
            val command =
                "toybox find $escapedRoot -mindepth 1 -maxdepth 1 -exec toybox stat -c \"%F|%s|%Y|%n\" {} + 2>/dev/null"
            val result = executeShellCommand(command, activeMode)
            if (result.stdout.isEmpty()) return@withContext emptyList()

            val entries = ArrayList<RawShellFileEntry>(result.stdout.size)
            for (line in result.stdout) {
                val s1 = line.indexOf('|')
                if (s1 <= 0) continue
                val s2 = line.indexOf('|', s1 + 1)
                if (s2 <= s1) continue
                val s3 = line.indexOf('|', s2 + 1)
                if (s3 <= s2) continue

                val fileType = line.substring(0, s1).lowercase()
                val sizeBytes = line.substring(s1 + 1, s2).toLongOrNull() ?: 0L
                val lastModMs = (line.substring(s2 + 1, s3).toLongOrNull() ?: 0L) * 1000L
                val path = line.substring(s3 + 1).trim()
                if (path.isEmpty()) continue

                entries.add(
                    RawShellFileEntry(
                        absolutePath = path,
                        sizeBytes = sizeBytes,
                        lastModifiedEpochMs = lastModMs,
                        isDirectory = fileType.contains("directory")
                    )
                )
            }
            entries
        }

    /**
     * Menghitung total ukuran direktori (byte) melalui `du -sk` pada mode Root / Shizuku.
     */
    suspend fun computeDirectorySizeElevated(directoryPath: String): Long? =
        withContext(ioDispatcher) {
            val activeMode = detectAndRefreshPrivilegeMode()
            if (activeMode == PrivilegeMode.STANDARD) return@withContext null

            val escaped = escapeShellArg(directoryPath)
            val result = executeShellCommand(
                "toybox du -sk $escaped 2>/dev/null || du -sk $escaped 2>/dev/null",
                activeMode
            )
            val firstLine = result.stdout.firstOrNull()?.trim() ?: return@withContext null
            val kb = firstLine.split('\t', ' ').firstOrNull()?.toLongOrNull() ?: return@withContext null
            kb * 1024L
        }

    /**
     * Mengecek keberadaan file terproteksi (misal `/storage/emulated/0/Android/data/org.telegram.messenger/...`)
     * melalui Shizuku (UID 2000) atau Root (UID 0), karena Java `File.exists()` mengembalikan false di Android 11+.
     */
    suspend fun fileExistsElevated(filePath: String): Boolean = withContext(ioDispatcher) {
        val activeMode = detectAndRefreshPrivilegeMode()
        if (activeMode == PrivilegeMode.STANDARD) return@withContext false

        val escaped = escapeShellArg(filePath)
        val result = executeShellCommand("test -f $escaped && echo OK", activeMode)
        result.stdout.any { it.trim() == "OK" }
    }

    /**
     * Mengecek keberadaan direktori terproteksi melalui Shizuku/Root (`test -d`).
     */
    suspend fun directoryExistsElevated(dirPath: String): Boolean = withContext(ioDispatcher) {
        val activeMode = detectAndRefreshPrivilegeMode()
        if (activeMode == PrivilegeMode.STANDARD) return@withContext false

        val escaped = escapeShellArg(dirPath)
        val result = executeShellCommand("test -d $escaped && echo OK", activeMode)
        result.stdout.any { it.trim() == "OK" }
    }

    /**
     * Membaca ukuran asli (byte) dari file terproteksi melalui `stat` di Shizuku/Root.
     */
    suspend fun getFileSizeElevated(filePath: String): Long? = withContext(ioDispatcher) {
        val activeMode = detectAndRefreshPrivilegeMode()
        if (activeMode == PrivilegeMode.STANDARD) return@withContext null

        val escaped = escapeShellArg(filePath)
        val result = executeShellCommand(
            "toybox stat -c %s $escaped 2>/dev/null || stat -c %s $escaped 2>/dev/null",
            activeMode
        )
        result.stdout.firstOrNull()?.trim()?.toLongOrNull()
    }

    /**
     * Menyalin file terproteksi (`/Android/data/...`, `/Android/obb/...`) ke direktori cache eksternal aplikasi
     * (`context.externalCacheDir`) yang dapat dibaca-tulis bersama oleh Shizuku (UID 2000) maupun UID aplikasi sendiri,
     * sehingga file Telegram/WhatsApp dapat dibuka via FileProvider atau dipindahkan ke SD Card via SAF.
     */
    suspend fun stageProtectedFileToAppCache(sourcePath: String, targetFile: File): Boolean =
        withContext(ioDispatcher) {
            val activeMode = detectAndRefreshPrivilegeMode()
            if (activeMode == PrivilegeMode.STANDARD) return@withContext false

            targetFile.parentFile?.mkdirs()
            val escSrc = escapeShellArg(sourcePath)
            val escDst = escapeShellArg(targetFile.absolutePath)
            val cmd = "(toybox cp -f $escSrc $escDst || cp -f $escSrc $escDst) && chmod 644 $escDst 2>/dev/null ; test -f $escDst && echo STAGED_OK"
            val result = executeShellCommand(cmd, activeMode)
            result.stdout.any { it.trim() == "STAGED_OK" } && targetFile.exists() && targetFile.canRead()
        }

    /**
     * Menghitung hash via shell (`toybox md5sum` atau `toybox sha256sum`) untuk file di dalam
     * `/Android/data` atau `/data/user/0` yang tidak bisa dibuka dengan `FileInputStream` biasa pada mode Shizuku.
     */
    suspend fun computeHashViaShell(
        filePath: String,
        partial4KbOnly: Boolean,
        useSha256: Boolean = false
    ): String? = withContext(ioDispatcher) {
        val activeMode = _privilegeMode.value
        if (activeMode == PrivilegeMode.STANDARD) return@withContext null

        val escapedPath = escapeShellArg(filePath)
        val hashBinary = if (useSha256) "toybox sha256sum" else "toybox md5sum"
        val command = if (partial4KbOnly) {
            "dd if=$escapedPath bs=4096 count=1 status=none 2>/dev/null | $hashBinary"
        } else {
            "$hashBinary $escapedPath 2>/dev/null"
        }

        val result = executeShellCommand(command, activeMode)
        val firstLine = result.stdout.firstOrNull()?.trim() ?: return@withContext null
        val hashToken = firstLine.substringBefore(' ').trim()
        if (hashToken.length == 32 || hashToken.length == 64) {
            hashToken.lowercase()
        } else {
            null
        }
    }

    /**
     * Eksekutor perintah shell rendah (low-level) yang mengarahkan ke `libsu` (Root) atau `Shizuku` (ADB).
     */
    suspend fun executeShellCommand(
        command: String,
        mode: PrivilegeMode = _privilegeMode.value
    ): ShellExecutionResult = withContext(ioDispatcher) {
        when (mode) {
            PrivilegeMode.ROOT -> executeRootCommand(command)
            PrivilegeMode.SHIZUKU -> executeShizukuCommand(command)
            PrivilegeMode.STANDARD -> executeStandardProcessCommand(command)
        }
    }

    private fun executeRootCommand(command: String): ShellExecutionResult {
        return runCatching {
            val result = Shell.cmd(command).exec()
            ShellExecutionResult(
                exitCode = result.code,
                stdout = result.out,
                stderr = result.err,
                executedMode = PrivilegeMode.ROOT
            )
        }.getOrElse { error ->
            ShellExecutionResult(
                exitCode = -1,
                stdout = emptyList(),
                stderr = listOf(error.localizedMessage ?: "Root execution error"),
                executedMode = PrivilegeMode.ROOT
            )
        }
    }

    private fun executeShizukuCommand(command: String): ShellExecutionResult {
        if (!isShizukuAvailable()) {
            return ShellExecutionResult(
                exitCode = -1,
                stdout = emptyList(),
                stderr = listOf("Shizuku binder is not available or permission denied."),
                executedMode = PrivilegeMode.SHIZUKU
            )
        }

        return runCatching {
            val process = createShizukuProcess(arrayOf("sh", "-c", command))
                ?: throw IllegalStateException("Unable to invoke Shizuku.newProcess")

            // Tutup stdin segera agar perintah shell tidak pernah menggantung menunggu input
            runCatching { process.outputStream.close() }

            val stdoutLines = mutableListOf<String>()
            val stderrLines = mutableListOf<String>()

            // Drain stderr di thread terpisah agar buffer pipe OS tidak mengalami deadlock
            val stderrThread = Thread {
                runCatching {
                    BufferedReader(InputStreamReader(process.errorStream)).useLines { lines ->
                        lines.forEach { stderrLines.add(it) }
                    }
                }
            }.apply { start() }

            BufferedReader(InputStreamReader(process.inputStream)).useLines { lines ->
                lines.forEach { stdoutLines.add(it) }
            }

            stderrThread.join(5_000)

            val finished = process.waitFor(60, TimeUnit.SECONDS)
            val exitCode = if (finished) {
                process.exitValue()
            } else {
                process.destroyForcibly()
                -2
            }

            ShellExecutionResult(
                exitCode = exitCode,
                stdout = stdoutLines,
                stderr = stderrLines,
                executedMode = PrivilegeMode.SHIZUKU
            )
        }.getOrElse { error ->
            ShellExecutionResult(
                exitCode = -1,
                stdout = emptyList(),
                stderr = listOf(error.localizedMessage ?: "Shizuku execution failed"),
                executedMode = PrivilegeMode.SHIZUKU
            )
        }
    }

    private fun executeStandardProcessCommand(command: String): ShellExecutionResult {
        return runCatching {
            val process = ProcessBuilder("sh", "-c", command)
                .redirectErrorStream(false)
                .start()

            runCatching { process.outputStream.close() }

            val stderrLines = mutableListOf<String>()
            val stderrThread = Thread {
                runCatching {
                    BufferedReader(InputStreamReader(process.errorStream)).useLines { lines ->
                        lines.forEach { stderrLines.add(it) }
                    }
                }
            }.apply { start() }

            val stdoutLines = BufferedReader(InputStreamReader(process.inputStream)).use { it.readLines() }
            stderrThread.join(3_000)
            val finished = process.waitFor(30, TimeUnit.SECONDS)
            val exitCode = if (finished) {
                process.exitValue()
            } else {
                process.destroyForcibly()
                -2
            }

            ShellExecutionResult(
                exitCode = exitCode,
                stdout = stdoutLines,
                stderr = stderrLines,
                executedMode = PrivilegeMode.STANDARD
            )
        }.getOrElse { error ->
            ShellExecutionResult(
                exitCode = -1,
                stdout = emptyList(),
                stderr = listOf(error.localizedMessage ?: "Standard shell failed"),
                executedMode = PrivilegeMode.STANDARD
            )
        }
    }

    private fun createShizukuProcess(cmd: Array<String>): Process? {
        val method = shizukuNewProcessMethod ?: return null
        return method.invoke(null, cmd, null, null) as? Process
    }

    /**
     * Guard Keamanan: Mencegah penghapusan root partisi krusial Android secara tidak sengaja.
     */
    fun isSafeDeletionTarget(path: String): Boolean {
        val normalized = runCatching { File(path).canonicalPath }.getOrElse { path }
        val forbiddenExactPaths = setOf(
            "/",
            "/system",
            "/vendor",
            "/product",
            "/data",
            "/data/media",
            "/data/media/0",
            "/data/user",
            "/data/user/0",
            "/storage",
            "/storage/emulated",
            "/storage/emulated/0",
            "/sdcard"
        )
        if (normalized in forbiddenExactPaths) return false
        if (normalized.startsWith("/system/") ||
            normalized.startsWith("/vendor/") ||
            normalized.startsWith("/proc/") ||
            normalized.startsWith("/sys/") ||
            normalized.startsWith("/dev/")
        ) {
            return false
        }
        return normalized.count { it == '/' } >= 3
    }

    /**
     * Melakukan POSIX single-quote escaping agar nama file dengan spasi, tanda kutip, dollar ($),
     * atau karakter khusus aman dieksekusi oleh `toybox rm -rf`.
     */
    fun escapeShellArg(rawPath: String): String {
        return "'" + rawPath.replace("'", "'\\''") + "'"
    }

    fun openElevatedFile(path: String): File {
        return if (_privilegeMode.value == PrivilegeMode.ROOT) {
            SuFile.open(path)
        } else {
            File(path)
        }
    }
}
