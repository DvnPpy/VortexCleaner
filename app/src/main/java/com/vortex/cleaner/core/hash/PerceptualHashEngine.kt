package com.vortex.cleaner.core.hash

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.vortex.cleaner.core.di.DefaultDispatcher
import com.vortex.cleaner.core.di.IoDispatcher
import com.vortex.cleaner.core.scanner.ScanPhase
import com.vortex.cleaner.core.scanner.ScanProgress
import com.vortex.cleaner.data.local.dao.FileDao
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sqrt

data class SimilarMediaResult(
    val similarFilesCount: Int,
    val similarGroupsCount: Int,
    val reclaimableBytes: Long
)

@Singleton
class PerceptualHashEngine @Inject constructor(
    private val fileDao: FileDao,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    @DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher
) {
    companion object {
        private const val DCT_SIZE = 32
        private const val LOW_FREQ_SIZE = 8
        private const val HAMMING_THRESHOLD = 5
        private const val DECODE_TARGET_SIZE = 128
        private const val PHASH_CONCURRENCY = 4
        private const val PROGRESS_EMIT_INTERVAL_MS = 180L

        // Precomputed 1D DCT cosine basis for 32-point transform (rows 0..7 only needed for 8x8 low-freq)
        private val COS_TABLE: Array<DoubleArray> = Array(LOW_FREQ_SIZE) { u ->
            val alpha = if (u == 0) sqrt(1.0 / DCT_SIZE) else sqrt(2.0 / DCT_SIZE)
            DoubleArray(DCT_SIZE) { x ->
                alpha * cos(((2.0 * x + 1.0) * u * PI) / (2.0 * DCT_SIZE))
            }
        }
    }

    /**
     * Menghitung 64-bit 2D DCT Perceptual Hash (pHash) untuk seluruh foto yang belum ter-hash,
     * lalu mengelompokkan foto dengan Hamming Distance <= 5 menggunakan Union-Find.
     */
    suspend fun detectSimilarPhotos(
        totalScannedBytes: Long = 0L,
        onProgress: (ScanProgress) -> Unit = {}
    ): SimilarMediaResult = withContext(ioDispatcher) {
        val pendingImages = fileDao.getImagesPendingPHash()
        if (pendingImages.isNotEmpty()) {
            computeAndPersistPHashes(pendingImages.map { it.path }, totalScannedBytes, onProgress)
        }

        ensureActive()

        onProgress(
            ScanProgress(
                phase = ScanPhase.CLUSTERING_SIMILAR,
                message = "Mengelompokkan foto serupa...",
                scannedBytes = totalScannedBytes,
                isRunning = true,
                isIndeterminate = true
            )
        )

        clusterSimilarImages()
    }

    private suspend fun computeAndPersistPHashes(
        imagePaths: List<String>,
        totalScannedBytes: Long,
        onProgress: (ScanProgress) -> Unit
    ) = coroutineScope {
        val total = imagePaths.size
        val processed = AtomicInteger(0)
        val lastEmitMs = AtomicLong(0L)
        val semaphore = Semaphore(PHASH_CONCURRENCY)

        imagePaths.chunked(128).forEach { chunk ->
            ensureActive()
            chunk.map { path ->
                async(ioDispatcher) {
                    semaphore.withPermit {
                        ensureActive()
                        val pHash = computeDctPHash64(path)
                        if (pHash != null) {
                            fileDao.updatePHash(path, pHash)
                        }
                        val done = processed.incrementAndGet()
                        val now = System.currentTimeMillis()
                        val prev = lastEmitMs.get()
                        if (done == total || (now - prev >= PROGRESS_EMIT_INTERVAL_MS && lastEmitMs.compareAndSet(prev, now))) {
                            onProgress(
                                ScanProgress(
                                    phase = ScanPhase.COMPUTING_PHASH,
                                    message = "Menghitung pHash foto ($done/$total)",
                                    processedFiles = done,
                                    totalFiles = total,
                                    scannedBytes = totalScannedBytes,
                                    currentPath = path,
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
    }

    /**
     * Algoritma 2D DCT 64-bit Perceptual Hash:
     * 1. Decode gambar hemat RAM dengan `inSampleSize`.
     * 2. Resize ke 32x32 grayscale luminance.
     * 3. Hitung 2D Discrete Cosine Transform (separable 1D-row + 1D-col untuk sub-matriks 8x8).
     * 4. Ambil 63 koefisien AC frekuensi rendah (tanpa komponen DC [0][0]), hitung median.
     * 5. Bangun bitmask 64-bit Long.
     */
    fun computeDctPHash64(filePath: String): Long? {
        val file = File(filePath)
        if (!file.exists() || !file.canRead()) return null

        var decodedBitmap: Bitmap? = null
        var scaledBitmap: Bitmap? = null

        return try {
            val boundsOptions = BitmapFactory.Options().apply {
                inJustDecodeBounds = true
            }
            BitmapFactory.decodeFile(filePath, boundsOptions)
            if (boundsOptions.outWidth <= 0 || boundsOptions.outHeight <= 0) {
                return null
            }

            val decodeOptions = BitmapFactory.Options().apply {
                inSampleSize = calculateInSampleSize(
                    boundsOptions.outWidth,
                    boundsOptions.outHeight,
                    DECODE_TARGET_SIZE
                )
                inPreferredConfig = Bitmap.Config.RGB_565
            }

            decodedBitmap = BitmapFactory.decodeFile(filePath, decodeOptions) ?: return null
            scaledBitmap = Bitmap.createScaledBitmap(decodedBitmap, DCT_SIZE, DCT_SIZE, true)

            val pixels = IntArray(DCT_SIZE * DCT_SIZE)
            scaledBitmap.getPixels(pixels, 0, DCT_SIZE, 0, 0, DCT_SIZE, DCT_SIZE)

            val gray = Array(DCT_SIZE) { y ->
                DoubleArray(DCT_SIZE) { x ->
                    val argb = pixels[y * DCT_SIZE + x]
                    val r = (argb shr 16) and 0xFF
                    val g = (argb shr 8) and 0xFF
                    val b = argb and 0xFF
                    0.299 * r + 0.587 * g + 0.114 * b
                }
            }

            // Separable 2D DCT: Step 1 -> transform rows into LOW_FREQ_SIZE columns
            val temp = Array(DCT_SIZE) { y ->
                DoubleArray(LOW_FREQ_SIZE) { v ->
                    var sum = 0.0
                    val row = gray[y]
                    val cosV = COS_TABLE[v]
                    for (x in 0 until DCT_SIZE) {
                        sum += row[x] * cosV[x]
                    }
                    sum
                }
            }

            // Step 2 -> transform columns into LOW_FREQ_SIZE x LOW_FREQ_SIZE DCT matrix
            val acValues = DoubleArray(LOW_FREQ_SIZE * LOW_FREQ_SIZE - 1)
            var idx = 0
            for (u in 0 until LOW_FREQ_SIZE) {
                val cosU = COS_TABLE[u]
                for (v in 0 until LOW_FREQ_SIZE) {
                    if (u == 0 && v == 0) continue // Abaikan komponen DC [0][0]
                    var sum = 0.0
                    for (y in 0 until DCT_SIZE) {
                        sum += temp[y][v] * cosU[y]
                    }
                    acValues[idx++] = sum
                }
            }

            val sorted = acValues.copyOf().apply { sort() }
            val median = sorted[sorted.size / 2]

            var hash = 0L
            for (i in acValues.indices) {
                if (acValues[i] > median) {
                    hash = hash or (1L shl i)
                }
            }

            // Pastikan nilai valid non-zero untuk membedakan dari belum dihitung
            if (hash == 0L) 1L else hash
        } catch (_: Throwable) {
            null
        } finally {
            if (scaledBitmap != null && scaledBitmap !== decodedBitmap && !scaledBitmap.isRecycled) {
                scaledBitmap.recycle()
            }
            if (decodedBitmap != null && !decodedBitmap.isRecycled) {
                decodedBitmap.recycle()
            }
        }
    }

    private suspend fun clusterSimilarImages(): SimilarMediaResult = withContext(defaultDispatcher) {
        fileDao.clearAllSimilarGroupIds()
        val images = fileDao.getImagesWithComputedPHash()
        val n = images.size
        if (n < 2) {
            return@withContext SimilarMediaResult(0, 0, 0L)
        }

        val hashes = LongArray(n) { images[it].phash ?: 0L }
        val uf = UnionFind(n)

        for (i in 0 until n) {
            ensureActive()
            val hashA = hashes[i]
            if (hashA == 0L) continue
            for (j in i + 1 until n) {
                val hashB = hashes[j]
                if (hashB == 0L) continue
                if (hammingDistance(hashA, hashB) <= HAMMING_THRESHOLD) {
                    uf.union(i, j)
                }
            }
        }

        val clusters = mutableMapOf<Int, MutableList<Int>>()
        for (i in 0 until n) {
            val root = uf.find(i)
            clusters.getOrPut(root) { mutableListOf() }.add(i)
        }

        val multiClusters = clusters.values.filter { it.size >= 2 }
        var groupIndex = 1
        var totalSimilarFiles = 0
        var reclaimableBytes = 0L
        val pendingUpdates = ArrayList<Pair<String, String?>>()

        for (memberIndices in multiClusters) {
            ensureActive()
            val groupId = String.format(Locale.ROOT, "SIM_%04d", groupIndex++)
            val groupFiles = memberIndices.map { images[it] }
            groupFiles.forEach { entity ->
                pendingUpdates.add(entity.path to groupId)
            }
            totalSimilarFiles += groupFiles.size
            val largestSize = groupFiles.maxOfOrNull { it.fileSize } ?: 0L
            reclaimableBytes += (groupFiles.sumOf { it.fileSize } - largestSize).coerceAtLeast(0L)
        }

        if (pendingUpdates.isNotEmpty()) {
            fileDao.bulkUpdateSimilarGroupIds(pendingUpdates)
        }

        SimilarMediaResult(
            similarFilesCount = totalSimilarFiles,
            similarGroupsCount = multiClusters.size,
            reclaimableBytes = reclaimableBytes
        )
    }

    fun hammingDistance(hashA: Long, hashB: Long): Int {
        return java.lang.Long.bitCount(hashA xor hashB)
    }

    private fun calculateInSampleSize(width: Int, height: Int, target: Int): Int {
        var inSampleSize = 1
        val minDim = minOf(width, height)
        while ((minDim / (inSampleSize * 2)) >= target) {
            inSampleSize *= 2
        }
        return inSampleSize
    }

    private class UnionFind(size: Int) {
        private val parent = IntArray(size) { it }
        private val rank = ByteArray(size)

        fun find(x: Int): Int {
            var root = x
            while (parent[root] != root) {
                parent[root] = parent[parent[root]]
                root = parent[root]
            }
            return root
        }

        fun union(a: Int, b: Int) {
            val rootA = find(a)
            val rootB = find(b)
            if (rootA == rootB) return
            when {
                rank[rootA] < rank[rootB] -> parent[rootA] = rootB
                rank[rootA] > rank[rootB] -> parent[rootB] = rootA
                else -> {
                    parent[rootB] = rootA
                    rank[rootA] = (rank[rootA] + 1).toByte()
                }
            }
        }
    }
}
