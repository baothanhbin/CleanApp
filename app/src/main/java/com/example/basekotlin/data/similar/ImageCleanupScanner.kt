package com.example.basekotlin.data.similar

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
import java.io.File
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

object ImageScanResults {
    @Volatile var similar: List<StorageFile> = emptyList()
    @Volatile var similarGroups: List<List<StorageFile>> = emptyList()
    @Volatile var screenshots: List<StorageFile> = emptyList()
}

object ImageCleanupScanner {
    private const val MAX_HAMMING_DISTANCE = 6
    // 7 disjoint slices covering all 64 bits (6 x 9 bits + 1 x 10 bits).
    // By pigeonhole principle, any two hashes within Hamming distance <= 6 share at least 1 slice.
    private val BAND_SHIFTS = intArrayOf(0, 9, 18, 27, 36, 45, 54)
    private val BAND_MASKS = longArrayOf(0x1FFL, 0x1FFL, 0x1FFL, 0x1FFL, 0x1FFL, 0x1FFL, 0x3FFL)

    suspend fun screenshots(context: Context): List<StorageFile> = withContext(Dispatchers.IO) {
        OptimizerScanner.scan(context, OptimizerKind.PHOTO)
            .filter { isScreenshot(it.path) }
            .map { StorageFile(it.path, it.sizeBytes, it.added) }
            .also { ImageScanResults.screenshots = it }
    }

    suspend fun similar(context: Context): List<StorageFile> = withContext(Dispatchers.IO) {
        val items = OptimizerScanner.scan(context, OptimizerKind.PHOTO)
        if (items.isEmpty()) {
            ImageScanResults.similarGroups = emptyList()
            ImageScanResults.similar = emptyList()
            return@withContext emptyList()
        }
        val pixelAreas = HashMap<String, Long>(items.size)
        for (item in items) {
            pixelAreas[item.path] = item.width.toLong() * item.height
        }

        val workerCount = minOf(DevicePerformance.imageHashConcurrency(context), items.size)
        val nextIndex = AtomicInteger(0)
        val hashedItems = coroutineScope {
            List(workerCount) {
                async(Dispatchers.IO) {
                    val local = ArrayList<Pair<StorageFile, Long>>()
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val idx = nextIndex.getAndIncrement()
                        if (idx >= items.size) break
                        val item = items[idx]
                        val hash = hashOf(item.path) ?: continue
                        local.add(StorageFile(item.path, item.sizeBytes, item.added) to hash)
                    }
                    local
                }
            }.awaitAll().flatten()
        }

        val groups = mutableListOf<MutableList<StorageFile>>()
        val groupHashes = mutableListOf<Long>()
        val buckets = Array(BAND_SHIFTS.size) { HashMap<Int, MutableList<Int>>() }
        val checkedCandidates = HashSet<Int>()

        for ((index, entry) in hashedItems.withIndex()) {
            if (index and 0xFF == 0) currentCoroutineContext().ensureActive()
            val (file, hash) = entry

            checkedCandidates.clear()
            var matchedGroupIndex = -1
            for (band in BAND_SHIFTS.indices) {
                val key = ((hash ushr BAND_SHIFTS[band]) and BAND_MASKS[band]).toInt()
                val candidates = buckets[band][key] ?: continue
                for (groupIdx in candidates) {
                    if (!checkedCandidates.add(groupIdx)) continue
                    if (java.lang.Long.bitCount(groupHashes[groupIdx] xor hash) <= MAX_HAMMING_DISTANCE) {
                        matchedGroupIndex = groupIdx
                        break
                    }
                }
                if (matchedGroupIndex >= 0) break
            }

            if (matchedGroupIndex >= 0) {
                groups[matchedGroupIndex].add(file)
            } else {
                val newGroupIdx = groups.size
                groups.add(mutableListOf(file))
                groupHashes.add(hash)
                for (band in BAND_SHIFTS.indices) {
                    val key = ((hash ushr BAND_SHIFTS[band]) and BAND_MASKS[band]).toInt()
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
        ImageScanResults.similarGroups = matches
        matches.flatten().also { ImageScanResults.similar = it }
    }

    private fun isScreenshot(path: String): Boolean {
        val file = File(path)
        val extension = file.extension.lowercase(Locale.ROOT)
        if (extension !in setOf("jpg", "png", "jpeg")) return false
        return listOf("Pictures/Screenshots", "DCIM/Screenshots", "Screenshots").any {
            path.contains(it, ignoreCase = true)
        } || listOf("Screenshot_", "截屏_", "截图_", "screen_shot_", "screencap_").any {
            file.name.startsWith(it, ignoreCase = true)
        }
    }

    private fun hashOf(path: String): Long? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null

        val minSide = minOf(bounds.outWidth, bounds.outHeight)
        var sampleSize = 1
        while ((minSide / (sampleSize * 2)) >= 64) {
            sampleSize *= 2
        }

        val options = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        val decoded = BitmapFactory.decodeFile(path, options) ?: return@runCatching null
        val small = Bitmap.createScaledBitmap(decoded, 9, 8, true)
        try {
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
            hash
        } finally {
            if (small !== decoded) small.recycle()
            decoded.recycle()
        }
    }.getOrNull()

    private fun luma(color: Int) = Color.red(color) * 3 + Color.green(color) * 6 + Color.blue(color)
}
