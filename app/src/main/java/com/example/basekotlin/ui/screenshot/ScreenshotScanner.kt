package com.example.basekotlin.ui.screenshot

import android.content.Context
import com.example.basekotlin.data.files.StorageFile
import com.example.basekotlin.data.optimizer.OptimizerKind
import com.example.basekotlin.data.optimizer.OptimizerScanner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

object ScreenshotScanResults {
    @Volatile var screenshots: List<StorageFile> = emptyList()
}

object ScreenshotScanner {
    suspend fun scan(context: Context): List<StorageFile> = withContext(Dispatchers.IO) {
        OptimizerScanner.scan(context, OptimizerKind.PHOTO)
            .filter { isScreenshot(it.path) }
            .map { StorageFile(it.path, it.sizeBytes, it.added) }
            .also { ScreenshotScanResults.screenshots = it }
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
}
