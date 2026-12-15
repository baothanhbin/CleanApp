package com.example.basekotlin.ui.similar

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import com.example.basekotlin.data.files.StorageFile
import com.example.basekotlin.data.optimizer.OptimizerKind
import com.example.basekotlin.data.optimizer.OptimizerScanner
import com.example.basekotlin.util.DevicePerformance
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs
import kotlin.math.sqrt

object SimilarPhotoResults {
    @Volatile var similar: List<StorageFile> = emptyList()
    @Volatile var similarGroups: List<List<StorageFile>> = emptyList()
}

object SimilarPhotoScanner {
    private const val MAX_H_HAMMING_DISTANCE = 6
    private const val MAX_V_HAMMING_DISTANCE = 8
    private const val MIN_ASPECT_RATIO_SIMILARITY = 0.82f
    private const val THUMB_SIZE = 16
    private const val THUMB_PIXELS = THUMB_SIZE * THUMB_SIZE
    private const val MAX_MEAN_RGB_DIFF = 18f
    private const val MAX_RMSE_RGB = 28f
    private const val PIXEL_HIGH_DIFF_SUM = 90
    private const val MAX_HIGH_DIFF_PIXELS = (THUMB_PIXELS * 0.12f).toInt()

    // 7 disjoint slices covering all 64 bits (6 x 9 bits + 1 x 10 bits).
    // Any two hashes within Hamming distance <= 6 share at least 1 slice.
    private val BAND_SHIFTS = intArrayOf(0, 9, 18, 27, 36, 45, 54)
    private val BAND_MASKS = longArrayOf(0x1FFL, 0x1FFL, 0x1FFL, 0x1FFL, 0x1FFL, 0x1FFL, 0x3FFL)

    private class PhotoSignature(
        val file: StorageFile,
        val hHash: Long,
        val vHash: Long,
        val aspectRatio: Float,
        val rgb16: ByteArray
    )

    suspend fun scan(context: Context): List<StorageFile> = withContext(Dispatchers.IO) {
        val items = OptimizerScanner.scan(context, OptimizerKind.PHOTO)
        if (items.isEmpty()) {
            SimilarPhotoResults.similarGroups = emptyList()
            SimilarPhotoResults.similar = emptyList()
            return@withContext emptyList()
        }
        val pixelAreas = HashMap<String, Long>(items.size)
        for (item in items) {
            pixelAreas[item.path] = item.width.toLong() * item.height
        }

        val workerCount = minOf(DevicePerformance.imageHashConcurrency(context), items.size)
        val nextIndex = AtomicInteger(0)
        val signatures = coroutineScope {
            List(workerCount) {
                async(Dispatchers.IO) {
                    val local = ArrayList<PhotoSignature>()
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val idx = nextIndex.getAndIncrement()
                        if (idx >= items.size) break
                        val item = items[idx]
                        val sig = computeSignature(
                            StorageFile(item.path, item.sizeBytes, item.added)
                        ) ?: continue
                        local.add(sig)
                    }
                    local
                }
            }.awaitAll().flatten()
        }

        val groups = mutableListOf<MutableList<StorageFile>>()
        val groupReps = mutableListOf<PhotoSignature>()
        val buckets = Array(BAND_SHIFTS.size) { HashMap<Int, MutableList<Int>>() }
        val checkedCandidates = HashSet<Int>()

        for ((index, sig) in signatures.withIndex()) {
            if (index and 0xFF == 0) currentCoroutineContext().ensureActive()

            checkedCandidates.clear()
            var matchedGroupIndex = -1
            for (band in BAND_SHIFTS.indices) {
                val key = ((sig.hHash ushr BAND_SHIFTS[band]) and BAND_MASKS[band]).toInt()
                val candidates = buckets[band][key] ?: continue
                for (groupIdx in candidates) {
                    if (!checkedCandidates.add(groupIdx)) continue
                    if (isVisuallySimilar(groupReps[groupIdx], sig)) {
                        matchedGroupIndex = groupIdx
                        break
                    }
                }
                if (matchedGroupIndex >= 0) break
            }

            if (matchedGroupIndex >= 0) {
                groups[matchedGroupIndex].add(sig.file)
            } else {
                val newGroupIdx = groups.size
                groups.add(mutableListOf(sig.file))
                groupReps.add(sig)
                for (band in BAND_SHIFTS.indices) {
                    val key = ((sig.hHash ushr BAND_SHIFTS[band]) and BAND_MASKS[band]).toInt()
                    buckets[band].getOrPut(key) { mutableListOf() }.add(newGroupIdx)
                }
            }
        }

        val matches = groups.filter { it.size > 1 }.map { group ->
            group.sortedWith(
                compareByDescending<StorageFile> { pixelAreas[it.path] ?: 0L }
                    .thenByDescending { it.sizeBytes }
            )
        }
        SimilarPhotoResults.similarGroups = matches
        matches.flatten().also { SimilarPhotoResults.similar = it }
    }

    private fun isVisuallySimilar(a: PhotoSignature, b: PhotoSignature): Boolean {
        if (java.lang.Long.bitCount(a.hHash xor b.hHash) > MAX_H_HAMMING_DISTANCE) return false
        if (java.lang.Long.bitCount(a.vHash xor b.vHash) > MAX_V_HAMMING_DISTANCE) return false

        val minRatio = minOf(a.aspectRatio, b.aspectRatio)
        val maxRatio = maxOf(a.aspectRatio, b.aspectRatio)
        if (minRatio / maxRatio < MIN_ASPECT_RATIO_SIMILARITY) return false

        val rgbA = a.rgb16
        val rgbB = b.rgb16
        var absSum = 0L
        var sqSum = 0L
        var highDiffPixels = 0

        var i = 0
        while (i < rgbA.size) {
            val dr = abs((rgbA[i].toInt() and 0xFF) - (rgbB[i].toInt() and 0xFF))
            val dg = abs((rgbA[i + 1].toInt() and 0xFF) - (rgbB[i + 1].toInt() and 0xFF))
            val db = abs((rgbA[i + 2].toInt() and 0xFF) - (rgbB[i + 2].toInt() and 0xFF))
            val pixelDiff = dr + dg + db
            absSum += pixelDiff
            sqSum += (dr * dr + dg * dg + db * db).toLong()
            if (pixelDiff > PIXEL_HIGH_DIFF_SUM) {
                highDiffPixels++
                if (highDiffPixels > MAX_HIGH_DIFF_PIXELS) return false
            }
            i += 3
        }

        val channelCount = rgbA.size.toFloat()
        val meanDiff = absSum / channelCount
        if (meanDiff > MAX_MEAN_RGB_DIFF) return false

        val rmse = sqrt(sqSum / channelCount)
        return rmse <= MAX_RMSE_RGB
    }

    private fun computeSignature(file: StorageFile): PhotoSignature? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        val origW = bounds.outWidth
        val origH = bounds.outHeight
        if (origW <= 0 || origH <= 0) return@runCatching null

        val minSide = minOf(origW, origH)
        var sampleSize = 1
        while ((minSide / (sampleSize * 2)) >= 64) {
            sampleSize *= 2
        }

        val options = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = BitmapFactory.decodeFile(file.path, options) ?: return@runCatching null
        val thumb16 = Bitmap.createScaledBitmap(decoded, THUMB_SIZE, THUMB_SIZE, true)
        val smallH = Bitmap.createScaledBitmap(thumb16, 9, 8, true)
        val smallV = Bitmap.createScaledBitmap(thumb16, 8, 9, true)
        try {
            val rgb16 = extractRgbBytes(thumb16)
            val hHash = computeHorizontalDHash(smallH)
            val vHash = computeVerticalDHash(smallV)
            PhotoSignature(
                file = file,
                hHash = hHash,
                vHash = vHash,
                aspectRatio = origW.toFloat() / origH.toFloat(),
                rgb16 = rgb16
            )
        } finally {
            if (smallV !== thumb16) smallV.recycle()
            if (smallH !== thumb16) smallH.recycle()
            if (thumb16 !== decoded) thumb16.recycle()
            decoded.recycle()
        }
    }.getOrNull()

    private fun extractRgbBytes(bitmap: Bitmap): ByteArray {
        val pixels = IntArray(THUMB_PIXELS)
        bitmap.getPixels(pixels, 0, THUMB_SIZE, 0, 0, THUMB_SIZE, THUMB_SIZE)
        val out = ByteArray(THUMB_PIXELS * 3)
        var outIdx = 0
        for (px in pixels) {
            val a = Color.alpha(px)
            val r = Color.red(px)
            val g = Color.green(px)
            val b = Color.blue(px)
            if (a == 255) {
                out[outIdx] = r.toByte()
                out[outIdx + 1] = g.toByte()
                out[outIdx + 2] = b.toByte()
            } else {
                val invA = 255 - a
                out[outIdx] = ((r * a + 255 * invA) / 255).toByte()
                out[outIdx + 1] = ((g * a + 255 * invA) / 255).toByte()
                out[outIdx + 2] = ((b * a + 255 * invA) / 255).toByte()
            }
            outIdx += 3
        }
        return out
    }

    private fun computeHorizontalDHash(small: Bitmap): Long {
        val pixels = IntArray(9 * 8)
        small.getPixels(pixels, 0, 9, 0, 0, 9, 8)
        var hash = 0L
        for (y in 0 until 8) {
            val rowOffset = y * 9
            for (x in 0 until 8) {
                hash = hash shl 1
                if (luma(pixels[rowOffset + x]) > luma(pixels[rowOffset + x + 1])) {
                    hash = hash or 1L
                }
            }
        }
        return hash
    }

    private fun computeVerticalDHash(small: Bitmap): Long {
        val pixels = IntArray(8 * 9)
        small.getPixels(pixels, 0, 8, 0, 0, 8, 9)
        var hash = 0L
        for (y in 0 until 8) {
            val rowOffset = y * 8
            val nextRowOffset = (y + 1) * 8
            for (x in 0 until 8) {
                hash = hash shl 1
                if (luma(pixels[rowOffset + x]) > luma(pixels[nextRowOffset + x])) {
                    hash = hash or 1L
                }
            }
        }
        return hash
    }

    private fun luma(color: Int): Int {
        val a = Color.alpha(color)
        val r = Color.red(color)
        val g = Color.green(color)
        val b = Color.blue(color)
        if (a == 255) return r * 3 + g * 6 + b
        val invA = 255 - a
        val cr = (r * a + 255 * invA) / 255
        val cg = (g * a + 255 * invA) / 255
        val cb = (b * a + 255 * invA) / 255
        return cr * 3 + cg * 6 + cb
    }
}
