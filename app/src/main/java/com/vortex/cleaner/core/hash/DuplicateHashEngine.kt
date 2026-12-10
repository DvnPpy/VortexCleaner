package com.vortex.cleaner.core.hash

import com.vortex.cleaner.core.di.IoDispatcher
import com.vortex.cleaner.core.scanner.ScanPhase
import com.vortex.cleaner.core.scanner.ScanProgress
import com.vortex.cleaner.core.shell.ElevatedShellExecutor
import com.vortex.cleaner.data.local.dao.FileDao
import com.vortex.cleaner.data.local.entity.FileEntity
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

data class DuplicateScanResult(
    val exactDuplicateFilesCount: Int,
    val exactDuplicateGroupsCount: Int,
    val reclaimableBytes: Long
)

@Singleton
class DuplicateHashEngine @Inject constructor(
    private val fileDao: FileDao,
    private val elevatedShellExecutor: ElevatedShellExecutor,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher
) {
    companion object {
        private const val PARTIAL_HASH_BYTES = 4096 // 4KB Stage-1 fast fingerprint
        private const val FULL_HASH_BUFFER_BYTES = 64 * 1024 // 64KB streaming buffer
        private const val HASH_CONCURRENCY = 4
        private const val PROGRESS_EMIT_INTERVAL_MS = 160L
        private val HEX_CHARS = "0123456789abcdef".toCharArray()
    }

    /**
     * Pipeline Deteksi Duplikat Persis 2-Tahap:
     * Tahap 0: Kelompokkan berdasarkan `file_size` identik (SQL).
     * Tahap 1: Hitung Partial MD5 (4KB awal) untuk kandidat ukuran sama.
     * Tahap 2: Hitung Full MD5 streaming 64KB hanya untuk file dengan `(file_size, partial_hash)` sama.
     */
    suspend fun detectExactDuplicates(
        totalScannedBytes: Long = 0L,
        onProgress: (ScanProgress) -> Unit = {}
    ): DuplicateScanResult = withContext(ioDispatcher) {
        // Tahap 0: Kandidat ukuran identik
        val sizeCandidates = fileDao.getCandidateDuplicatesBySize()
        if (sizeCandidates.isEmpty()) {
            return@withContext DuplicateScanResult(0, 0, 0L)
        }

        // Tahap 1: Partial Hash 4KB
        val pendingPartial = sizeCandidates.filter { it.partialHash.isNullOrEmpty() }
        if (pendingPartial.isNotEmpty()) {
            processHashStage(
                files = pendingPartial,
                phase = ScanPhase.HASHING_PARTIAL,
                totalScannedBytes = totalScannedBytes,
                onProgress = onProgress
            ) { fileEntity ->
                val hash = computePartial4KbMd5(fileEntity.path)
                if (hash != null) {
                    fileDao.updatePartialHash(fileEntity.path, hash)
                }
            }
        }

        ensureActive()

        // Tahap 2: Full Hash untuk kandidat yang partial_hash-nya cocok
        val partialMatchedCandidates = fileDao.getCandidatesWithMatchingPartialHash()
        val pendingFull = partialMatchedCandidates.filter { it.fullHash.isNullOrEmpty() }
        if (pendingFull.isNotEmpty()) {
            processHashStage(
                files = pendingFull,
                phase = ScanPhase.HASHING_FULL,
                totalScannedBytes = totalScannedBytes,
                onProgress = onProgress
            ) { fileEntity ->
                val hash = computeFullMd5(fileEntity.path)
                if (hash != null) {
                    fileDao.updateFullHash(fileEntity.path, hash)
                }
            }
        }

        ensureActive()

        // Hitung statistik hasil duplikat terkonfirmasi
        val confirmed = fileDao.getConfirmedExactDuplicatesSnapshot()
        val groups = confirmed.groupBy { it.fullHash.orEmpty() }.filterKeys { it.isNotEmpty() }
        var reclaimable = 0L
        groups.values.forEach { groupFiles ->
            if (groupFiles.size > 1) {
                reclaimable += groupFiles.sumOf { it.fileSize } - groupFiles.first().fileSize
            }
        }

        DuplicateScanResult(
            exactDuplicateFilesCount = confirmed.size,
            exactDuplicateGroupsCount = groups.size,
            reclaimableBytes = reclaimable
        )
    }

    private suspend fun processHashStage(
        files: List<FileEntity>,
        phase: ScanPhase,
        totalScannedBytes: Long,
        onProgress: (ScanProgress) -> Unit,
        hashAction: suspend (FileEntity) -> Unit
    ) = coroutineScope {
        val total = files.size
        val completed = AtomicInteger(0)
        val lastEmitMs = AtomicLong(0L)
        val semaphore = Semaphore(HASH_CONCURRENCY)

        files.map { fileEntity ->
            async(ioDispatcher) {
                semaphore.withPermit {
                    ensureActive()
                    hashAction(fileEntity)
                    val done = completed.incrementAndGet()
                    val now = System.currentTimeMillis()
                    val prev = lastEmitMs.get()
                    if (done == total || (now - prev >= PROGRESS_EMIT_INTERVAL_MS && lastEmitMs.compareAndSet(prev, now))) {
                        onProgress(
                            ScanProgress(
                                phase = phase,
                                message = "${phase.title} ($done/$total)",
                                processedFiles = done,
                                totalFiles = total,
                                scannedBytes = totalScannedBytes,
                                currentPath = fileEntity.path,
                                progressFraction = done.toFloat() / total.coerceAtLeast(1),
                                isRunning = true,
                                isIndeterminate = false
                            )
                        )
                    }
                }
            }
        }.awaitAll()
    }

    suspend fun computePartial4KbMd5(filePath: String): String? = withContext(ioDispatcher) {
        val localHash = runCatching {
            val file = File(filePath)
            if (!file.exists() || !file.canRead()) return@runCatching null
            FileInputStream(file).use { input ->
                val buffer = ByteArray(PARTIAL_HASH_BYTES)
                val bytesRead = input.read(buffer)
                if (bytesRead <= 0) return@runCatching null
                val digest = MessageDigest.getInstance("MD5")
                digest.update(buffer, 0, bytesRead)
                bytesToHex(digest.digest())
            }
        }.getOrNull()

        localHash ?: elevatedShellExecutor.computeHashViaShell(
            filePath = filePath,
            partial4KbOnly = true,
            useSha256 = false
        )
    }

    suspend fun computeFullMd5(filePath: String): String? = withContext(ioDispatcher) {
        val localHash = runCatching {
            val file = File(filePath)
            if (!file.exists() || !file.canRead()) return@runCatching null
            FileInputStream(file).use { input ->
                val digest = MessageDigest.getInstance("MD5")
                val buffer = ByteArray(FULL_HASH_BUFFER_BYTES)
                var read: Int
                while (input.read(buffer).also { read = it } != -1) {
                    ensureActive()
                    digest.update(buffer, 0, read)
                }
                bytesToHex(digest.digest())
            }
        }.getOrNull()

        localHash ?: elevatedShellExecutor.computeHashViaShell(
            filePath = filePath,
            partial4KbOnly = false,
            useSha256 = false
        )
    }

    private fun bytesToHex(bytes: ByteArray): String {
        val result = CharArray(bytes.size * 2)
        for (i in bytes.indices) {
            val value = bytes[i].toInt() and 0xFF
            result[i * 2] = HEX_CHARS[value ushr 4]
            result[i * 2 + 1] = HEX_CHARS[value and 0x0F]
        }
        return String(result)
    }
}
