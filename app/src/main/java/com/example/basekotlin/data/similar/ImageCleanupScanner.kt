package com.example.basekotlin.data.similar

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import com.example.basekotlin.data.files.StorageFile
import com.example.basekotlin.data.optimizer.OptimizerKind
import com.example.basekotlin.data.optimizer.OptimizerScanner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

object ImageScanResults {
    @Volatile var similar: List<StorageFile> = emptyList()
    @Volatile var similarGroups: List<List<StorageFile>> = emptyList()
    @Volatile var screenshots: List<StorageFile> = emptyList()
}

object ImageCleanupScanner {
    suspend fun screenshots(context: Context): List<StorageFile> = withContext(Dispatchers.IO) {
        OptimizerScanner.scan(context, OptimizerKind.PHOTO)
            .filter { isScreenshot(it.path) }
            .map { StorageFile(it.path, it.sizeBytes, it.added) }
            .also { ImageScanResults.screenshots = it }
    }

    suspend fun similar(context: Context): List<StorageFile> = withContext(Dispatchers.IO) {
        val items = OptimizerScanner.scan(context, OptimizerKind.PHOTO)
        val pixelAreas = items.associate { it.path to it.width.toLong() * it.height }
        val groups = mutableListOf<MutableList<Pair<StorageFile, Long>>>()
        for (item in items) {
            val hash = hashOf(item.path) ?: continue
            val file = StorageFile(item.path, item.sizeBytes, item.added)
            val group = groups.firstOrNull { java.lang.Long.bitCount(it.first().second xor hash) <= 6 }
            if (group == null) groups.add(mutableListOf(file to hash)) else group.add(file to hash)
        }
        val matches = groups.filter { it.size > 1 }.map { group ->
            group.map { it.first }.sortedWith(compareByDescending<StorageFile> { pixelAreas[it.path] ?: 0L }
                .thenByDescending { it.sizeBytes })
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
        val options = BitmapFactory.Options().apply {
            inSampleSize = (minOf(bounds.outWidth, bounds.outHeight) / 64).coerceAtLeast(1)
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        val decoded = BitmapFactory.decodeFile(path, options) ?: return@runCatching null
        val small = Bitmap.createScaledBitmap(decoded, 9, 8, true)
        var hash = 0L
        for (y in 0 until 8) for (x in 0 until 8) {
            hash = hash shl 1
            if (luma(small.getPixel(x, y)) > luma(small.getPixel(x + 1, y))) hash = hash or 1L
        }
        if (small !== decoded) small.recycle()
        decoded.recycle()
        hash
    }.getOrNull()

    private fun luma(color: Int) = Color.red(color) * 3 + Color.green(color) * 6 + Color.blue(color)
}
