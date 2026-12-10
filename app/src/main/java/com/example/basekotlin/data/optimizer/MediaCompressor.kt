package com.example.basekotlin.data.optimizer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaScannerConnection
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.coroutines.resume
import kotlin.math.min
import kotlin.math.roundToInt

object MediaCompressor {
    suspend fun compressPhoto(context: Context, item: OptimizerItem, resolution: OptimizerResolution,
                              quality: OptimizerQuality, mode: OptimizerSaveMode, qualityPercent: Int = quality.percent): File? = withContext(Dispatchers.IO) {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(item.path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext null
        val shortSide = min(bounds.outWidth, bounds.outHeight)
        val sample = (shortSide / resolution.shortSide).coerceAtLeast(1)
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        val decoded = BitmapFactory.decodeFile(item.path, options) ?: return@withContext null
        val ratio = min(1f, resolution.shortSide.toFloat() / min(decoded.width, decoded.height))
        val scaled = if (ratio < 1f) Bitmap.createScaledBitmap(decoded,
            (decoded.width * ratio).roundToInt().coerceAtLeast(1),
            (decoded.height * ratio).roundToInt().coerceAtLeast(1), true) else decoded
        val output = destination(item.path, "jpg", mode)
        try {
            FileOutputStream(output).use { scaled.compress(Bitmap.CompressFormat.JPEG, qualityPercent.coerceIn(10, 99), it) }
            if (output.length() == 0L || output.length() >= item.sizeBytes) {
                output.delete()
                return@withContext null
            }
            if (mode == OptimizerSaveMode.REPLACE) {
                val source = File(item.path)
                if (!source.delete()) { output.delete(); return@withContext null }
            }
            MediaScannerConnection.scanFile(context, arrayOf(output.path, item.path), null, null)
            output
        } finally {
            if (scaled !== decoded) scaled.recycle()
            decoded.recycle()
        }
    }

    @androidx.annotation.OptIn(UnstableApi::class)
    suspend fun compressVideo(context: Context, item: OptimizerItem, resolution: OptimizerResolution,
                              quality: OptimizerQuality, mode: OptimizerSaveMode, qualityPercent: Int = quality.percent): File? {
        val temp = File.createTempFile("optimizer_", ".mp4", context.cacheDir)
        temp.delete()
        val targetBitrate = ((item.sizeBytes * 8L / (item.durationMs.coerceAtLeast(1000L) / 1000L))
            * qualityPercent.coerceIn(10, 99) / 100L).coerceIn(300_000L, 20_000_000L).toInt()
        val encoder = DefaultEncoderFactory.Builder(context.applicationContext)
            .setRequestedVideoEncoderSettings(VideoEncoderSettings.Builder().setBitrate(targetBitrate).build())
            .build()
        val result = suspendCancellableCoroutine<Boolean> { continuation ->
            val transformer = Transformer.Builder(context.applicationContext)
                .setEncoderFactory(encoder)
                .addListener(object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                        if (continuation.isActive) continuation.resume(true)
                    }
                    override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                        if (continuation.isActive) continuation.resume(false)
                    }
                }).build()
            val builder = EditedMediaItem.Builder(MediaItem.fromUri(item.uri))
            if (min(item.width, item.height) > resolution.shortSide)
                builder.setEffects(Effects(emptyList(), listOf(Presentation.createForHeight(resolution.shortSide))))
            runCatching { transformer.start(builder.build(), temp.path) }
                .onFailure { if (continuation.isActive) continuation.resume(false) }
            continuation.invokeOnCancellation { transformer.cancel() }
        }
        if (!result || temp.length() <= 0L || temp.length() >= item.sizeBytes) {
            temp.delete(); return null
        }
        return withContext(Dispatchers.IO) {
            val output = destination(item.path, "mp4", mode)
            runCatching {
                temp.copyTo(output, overwrite = true)
                temp.delete()
                if (mode == OptimizerSaveMode.REPLACE && !File(item.path).delete()) {
                    output.delete(); return@runCatching null
                }
                MediaScannerConnection.scanFile(context, arrayOf(output.path, item.path), null, null)
                output
            }.getOrNull()
        }
    }

    private fun destination(sourcePath: String, extension: String, mode: OptimizerSaveMode): File {
        val source = File(sourcePath)
        val stem = source.nameWithoutExtension
        var index = 0
        var output: File
        do {
            val suffix = if (mode == OptimizerSaveMode.COPY) "_optimized" else "_replacement"
            val number = if (index == 0) "" else "_$index"
            output = File(source.parentFile, "$stem$suffix$number.$extension")
            index++
        } while (output.exists())
        return output
    }
}
