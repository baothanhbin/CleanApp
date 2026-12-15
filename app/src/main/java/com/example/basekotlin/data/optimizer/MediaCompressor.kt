package com.example.basekotlin.data.optimizer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaScannerConnection
import android.os.SystemClock
import android.util.Log
import android.util.LruCache
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.Clock
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Presentation
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultAssetLoaderFactory
import androidx.media3.transformer.DefaultDecoderFactory
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.EncoderSelector
import androidx.media3.transformer.EncoderUtil
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import com.google.common.collect.ImmutableList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

object MediaCompressor {
    private const val TAG = "MediaCompress"
    private const val TEMP_PREFS_NAME = "media_compress_temp_tracker"
    private const val KEY_ACTIVE_TEMP_PATHS = "active_temp_paths"
    private val tempTrackerLock = Any()
    private const val MAX_AUDIO_SCAN_FILE_BYTES = 50_000_000L
    private const val MIN_VIDEO_BITRATE = 96_000L
    private const val MAX_VIDEO_BITRATE = 100_000_000L
    private const val MP4_OVERHEAD_FACTOR = 1.03
    private const val TARGET_UNDERSHOOT_TOLERANCE_PCT = 15.0
    private const val TARGET_OVERSHOOT_TOLERANCE_PCT = 10.0
    private const val MIN_BITRATE_ADJUST_RATIO = 0.03
    private const val CBR_FALLBACK_OVERSHOOT_PCT = 25.0
    private const val SOFTWARE_FALLBACK_OVERSHOOT_PCT = 35.0
    private const val STAGNANT_PASS_TOLERANCE = 0.03
    private const val MAX_VIDEO_PASSES = 3
    private const val PROGRESS_POLL_INTERVAL_MS = 250L
    private const val ESTIMATE_MAX_SHORT_SIDE = 720
    private val audioBytesCache = LruCache<String, Long>(64)
    private val estimateCacheLock = Any()
    private var cachedEstimateKey: String? = null
    private var cachedEstimateBitmap: Bitmap? = null
    private var cachedEstimateAreaScale: Double = 1.0

    fun clearEstimateCache() {
        synchronized(estimateCacheLock) {
            cachedEstimateBitmap?.recycle()
            cachedEstimateBitmap = null
            cachedEstimateKey = null
            cachedEstimateAreaScale = 1.0
        }
    }

    suspend fun estimateBytes(
        item: OptimizerItem,
        kind: OptimizerKind,
        resolution: OptimizerResolution,
        qualityPercent: Int
    ): Long = withContext(Dispatchers.IO) {
        val clampedQuality = qualityPercent.coerceIn(10, 99)
        if (kind == OptimizerKind.VIDEO) {
            val estimatedAudio = estimateAudioBytes(item)
            val duration = item.durationMs
            val shortSide = min(item.width, item.height)
            val ratio = if (shortSide > resolution.shortSide && shortSide > 0) {
                resolution.shortSide.toFloat() / shortSide
            } else 1f
            val width = ((item.width * ratio).roundToInt() / 2) * 2
            val height = ((item.height * ratio).roundToInt() / 2) * 2
            val bitrate = computeTargetVideoBitrate(
                item = item,
                width = width,
                height = height,
                estimatedAudioBytes = estimatedAudio,
                qualityPercent = clampedQuality
            )
            return@withContext if (duration > 0) {
                val estimatedVideoBytes = bitrate * duration / 8_000L
                ((estimatedVideoBytes + estimatedAudio) * MP4_OVERHEAD_FACTOR)
                    .toLong()
                    .coerceAtLeast(1L)
            } else {
                (item.sizeBytes * clampedQuality / 100L).coerceAtLeast(1L)
            }
        }

        val targetShortSide = resolution.shortSide
        val sampleShortSide = min(targetShortSide, ESTIMATE_MAX_SHORT_SIDE)
        val cacheKey = "${item.path}|$targetShortSide"
        synchronized(estimateCacheLock) {
            val bitmap = if (cachedEstimateKey == cacheKey && cachedEstimateBitmap?.isRecycled == false) {
                cachedEstimateBitmap
            } else {
                cachedEstimateBitmap?.recycle()
                cachedEstimateBitmap = null
                cachedEstimateKey = null
                val decoded = decodeAndTransformPhoto(item.path, sampleShortSide)
                    ?: return@withContext item.sizeBytes
                val srcShort = min(item.width, item.height)
                val targetRatio = if (srcShort > targetShortSide && srcShort > 0) {
                    targetShortSide.toDouble() / srcShort
                } else 1.0
                val targetArea = (item.width * targetRatio) * (item.height * targetRatio)
                val sampleArea = decoded.width.toDouble() * decoded.height.toDouble()
                cachedEstimateAreaScale = if (targetArea > 0.0 && sampleArea > 0.0 && targetShortSide > sampleShortSide) {
                    (targetArea / sampleArea).coerceIn(1.0, 16.0)
                } else 1.0
                cachedEstimateBitmap = decoded
                cachedEstimateKey = cacheKey
                decoded
            } ?: return@withContext item.sizeBytes

            ByteArrayOutputStream().use { stream ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, clampedQuality, stream)
                (stream.size() * cachedEstimateAreaScale).roundToInt().toLong().coerceAtLeast(1L)
            }
        }
    }

    private fun estimateAudioBytes(item: OptimizerItem): Long {
        audioBytesCache.get(item.path)?.let { return it }
        val duration = item.durationMs
        val headerAudioBytes = readAudioBytesFromHeader(item, duration)
        val estimated = when {
            headerAudioBytes >= 0L -> headerAudioBytes.coerceAtMost(item.sizeBytes)
            item.sizeBytes <= MAX_AUDIO_SCAN_FILE_BYTES -> {
                val measured = measuredAudioBytes(item)
                when {
                    measured >= 0L -> measured.coerceAtMost(item.sizeBytes)
                    duration > 0L -> (128_000L * duration / 8_000L).coerceAtMost(item.sizeBytes / 4)
                    else -> 0L
                }
            }
            duration > 0L -> (128_000L * duration / 8_000L).coerceAtMost(item.sizeBytes / 4)
            else -> 0L
        }
        audioBytesCache.put(item.path, estimated)
        return estimated
    }

    private fun readAudioBytesFromHeader(item: OptimizerItem, durationMs: Long): Long {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(item.path)
            val audioTrackIndex = (0 until extractor.trackCount).firstOrNull { index ->
                extractor.getTrackFormat(index).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: return 0L
            val format = extractor.getTrackFormat(audioTrackIndex)
            val bitrate = if (format.containsKey(MediaFormat.KEY_BIT_RATE)) {
                runCatching { format.getInteger(MediaFormat.KEY_BIT_RATE) }.getOrDefault(0)
            } else 0
            if (bitrate > 0 && durationMs > 0L) {
                bitrate.toLong() * durationMs / 8_000L
            } else {
                -1L
            }
        } catch (_: Exception) {
            -1L
        } finally {
            extractor.release()
        }
    }

    private fun computeTargetVideoBitrate(
        item: OptimizerItem,
        width: Int,
        height: Int,
        estimatedAudioBytes: Long,
        qualityPercent: Int
    ): Long {
        val durationMs = item.durationMs
        val srcPixels = item.width.toLong() * item.height
        val dstPixels = width.toLong() * height
        val isDownscaling = srcPixels > 0L && dstPixels in 1L until srcPixels
        if (durationMs <= 0L || item.sizeBytes <= 0L) {
            val fallbackBitrate = if (width > 0 && height > 0) {
                (width.toLong() * height * 30 * 0.25 * qualityPercent / 100.0).toLong()
            } else {
                MAX_VIDEO_BITRATE
            }
            return fallbackBitrate.coerceIn(MIN_VIDEO_BITRATE, MAX_VIDEO_BITRATE)
        }
        val resolutionFactor = if (isDownscaling) {
            (dstPixels.toDouble() / srcPixels.toDouble()).pow(0.5)
        } else {
            1.0
        }
        val desiredTotalWithoutOverhead = (item.sizeBytes * qualityPercent / 100.0) / MP4_OVERHEAD_FACTOR
        val baseVideoBytes = (desiredTotalWithoutOverhead - estimatedAudioBytes)
            .coerceAtLeast(item.sizeBytes * 0.03)
        val scaledBitrate = (baseVideoBytes * resolutionFactor * 8_000.0 / durationMs).toLong()
        return scaledBitrate.coerceIn(MIN_VIDEO_BITRATE, MAX_VIDEO_BITRATE)
    }

    private fun measuredAudioBytes(item: OptimizerItem): Long {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(item.path)
            val track = (0 until extractor.trackCount).firstOrNull { index ->
                extractor.getTrackFormat(index).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: return 0L
            extractor.selectTrack(track)
            val buffer = ByteBuffer.allocate(262_144)
            var total = 0L
            while (true) {
                val bytes = extractor.readSampleData(buffer, 0)
                if (bytes < 0) break
                total += bytes
                extractor.advance()
            }
            total
        } catch (_: Exception) {
            -1L
        } finally {
            extractor.release()
        }
    }

    suspend fun compressPhoto(
        context: Context,
        item: OptimizerItem,
        resolution: OptimizerResolution,
        quality: OptimizerQuality,
        mode: OptimizerSaveMode,
        qualityPercent: Int = quality.percent
    ): File? = withContext(Dispatchers.IO) {
        val startMs = SystemClock.elapsedRealtime()
        val bitmap = decodeAndTransformPhoto(item.path, resolution.shortSide)
            ?: run {
                Log.w(TAG, "[Photo] Decode failed: ${item.name}")
                return@withContext null
            }
        val output = destination(item.path, "jpg", mode)
        val tempFile = createSiblingTempFile(output.parentFile, "jpg", context.cacheDir)
        trackActiveTempFile(context, tempFile)
        var saved = false
        try {
            var usedQuality = qualityPercent.coerceIn(10, 99)
            var compressedLen = 0L
            while (true) {
                FileOutputStream(tempFile).use { stream ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, usedQuality, stream)
                    stream.flush()
                }
                compressedLen = tempFile.length()
                if (compressedLen in 1L until item.sizeBytes || usedQuality <= 10) {
                    break
                }
                usedQuality = (usedQuality - 15).coerceAtLeast(10)
            }
            if (compressedLen <= 0L || compressedLen >= item.sizeBytes) {
                Log.w(TAG, "[Photo] Skipped ${item.name}: orig=${item.sizeBytes}B, out=${compressedLen}B, q=$usedQuality%")
                return@withContext null
            }
            if (!moveTempToDestination(tempFile, output)) {
                Log.e(TAG, "[Photo] Move failed: ${tempFile.path} -> ${output.path}")
                output.delete()
                return@withContext null
            }
            if (mode == OptimizerSaveMode.REPLACE && !deleteSource(context, item)) {
                Log.e(TAG, "[Photo] Delete source failed (REPLACE): ${item.path}")
                output.delete()
                return@withContext null
            }
            saved = true
            MediaScannerConnection.scanFile(context, arrayOf(output.path, item.path), null, null)
            val elapsed = SystemClock.elapsedRealtime() - startMs
            val ratioPct = compressedLen * 100.0 / item.sizeBytes.coerceAtLeast(1L)
            Log.d(
                TAG,
                "[Photo] Done ${item.name}: ${formatMb(item.sizeBytes)} -> ${formatMb(compressedLen)} " +
                    "(${"%.1f".format(ratioPct)}%), q=$qualityPercent%, res=${resolution.shortSide}p, ${elapsed}ms"
            )
            output
        } catch (ce: CancellationException) {
            output.delete()
            throw ce
        } finally {
            bitmap.recycle()
            if (!saved) {
                tempFile.delete()
            }
            untrackActiveTempFile(context, tempFile)
        }
    }

    @androidx.annotation.OptIn(UnstableApi::class)
    suspend fun compressVideo(
        context: Context,
        item: OptimizerItem,
        resolution: OptimizerResolution,
        quality: OptimizerQuality,
        mode: OptimizerSaveMode,
        qualityPercent: Int = quality.percent,
        onProgress: ((Int) -> Unit)? = null
    ): File? {
        val clampedQuality = qualityPercent.coerceIn(10, 99)
        val output = destination(item.path, "mp4", mode)
        val tempFile = withContext(Dispatchers.IO) {
            createSiblingTempFile(output.parentFile, "mp4", context.cacheDir).also {
                it.delete()
                trackActiveTempFile(context, it)
            }
        }

        val estimatedAudio = withContext(Dispatchers.IO) { estimateAudioBytes(item) }
        val sourceVideoMime = withContext(Dispatchers.IO) { readVideoMimeType(item) }
        val shortSide = min(item.width, item.height)
        val ratio = if (shortSide > resolution.shortSide && shortSide > 0) {
            resolution.shortSide.toFloat() / shortSide
        } else 1f
        val targetWidth = ((item.width * ratio).roundToInt() / 2) * 2
        val targetHeight = ((item.height * ratio).roundToInt() / 2) * 2
        val targetBitrate = computeTargetVideoBitrate(
            item = item,
            width = targetWidth,
            height = targetHeight,
            estimatedAudioBytes = estimatedAudio,
            qualityPercent = clampedQuality
        ).toInt()

        val expectedTotalBytes = if (item.durationMs > 0L) {
            ((targetBitrate.toLong() * item.durationMs / 8_000L + estimatedAudio) * MP4_OVERHEAD_FACTOR)
                .toLong()
                .coerceAtLeast(1L)
        } else {
            (item.sizeBytes * clampedQuality / 100L).coerceAtLeast(1L)
        }

        val startMs = SystemClock.elapsedRealtime()
        Log.d(
            TAG,
            "[Video] Start ${item.name}: orig=${formatMb(item.sizeBytes)}, dur=${item.durationMs}ms, " +
                "src=${item.width}x${item.height}, targetH=$targetHeight, q=$clampedQuality%, " +
                "estAudio=${formatMb(estimatedAudio)}, bitrate=${targetBitrate / 1000}kbps, " +
                "expected=${formatMb(expectedTotalBytes)}, mode=$mode"
        )

        var chosenTemp: File? = null
        var bestDiff = Long.MAX_VALUE
        val tempFiles = mutableListOf(tempFile)
        var saved = false
        try {
            var currentBitrate = targetBitrate
            var useCbrMode = false
            var outputVideoMimeType: String? = null
            if (isCbrSupported(sourceVideoMime, targetWidth, targetHeight)) {
                useCbrMode = true
            } else if (sourceVideoMime != MimeTypes.VIDEO_H265 &&
                hasHardwareHevcCbrEncoder(targetWidth, targetHeight)
            ) {
                outputVideoMimeType = MimeTypes.VIDEO_H265
                useCbrMode = true
            }
            var useSoftwareEncoder = false
            var useSoftwareDecoder = false
            var prevPassBytes = -1L
            var prevPassConfig = ""
            var maxReportedPercent = 0
            fun reportProgress(percent: Int) {
                val clamped = percent.coerceIn(0, 100)
                if (clamped > maxReportedPercent) {
                    maxReportedPercent = clamped
                    onProgress?.invoke(clamped)
                }
            }
            for (pass in 1..MAX_VIDEO_PASSES) {
                val (passStartPct, passEndPct) = when (pass) {
                    1 -> 0 to 90
                    2 -> 90 to 96
                    else -> 96 to 99
                }
                val passTemp = if (pass == 1) {
                    tempFile
                } else {
                    withContext(Dispatchers.IO) {
                        createSiblingTempFile(output.parentFile, "mp4", context.cacheDir).also {
                            it.delete()
                            trackActiveTempFile(context, it)
                        }
                    }.also { tempFiles.add(it) }
                }

                val passStart = SystemClock.elapsedRealtime()
                val attempt = runVideoTransform(
                    context = context,
                    item = item,
                    shortSide = shortSide,
                    targetHeight = targetHeight,
                    resolution = resolution,
                    targetBitrate = currentBitrate,
                    useCbrMode = useCbrMode,
                    outputVideoMimeType = outputVideoMimeType,
                    preferSoftwareEncoder = useSoftwareEncoder,
                    preferSoftwareDecoder = useSoftwareDecoder,
                    outputFile = passTemp,
                    onProgress = if (onProgress != null) {
                        { rawPct ->
                            val mapped = passStartPct +
                                ((passEndPct - passStartPct) * rawPct.coerceIn(0, 100)) / 100
                            reportProgress(mapped)
                        }
                    } else null
                )
                if (attempt.usedSoftwareDecoder) {
                    useSoftwareDecoder = true
                }
                val passBytes = if (attempt.isSuccess) passTemp.length() else 0L
                val passElapsed = SystemClock.elapsedRealtime() - passStart

                if (!attempt.isSuccess || passBytes <= 0L) {
                    Log.w(
                        TAG,
                        "[Video] Pass $pass failed for ${item.name} (${passElapsed}ms, err=${attempt.errorCode})"
                    )
                    if (attempt.errorCode == ExportException.ERROR_CODE_ENCODING_FORMAT_UNSUPPORTED &&
                        pass < MAX_VIDEO_PASSES
                    ) {
                        if (useCbrMode && outputVideoMimeType != MimeTypes.VIDEO_H265 &&
                            !useSoftwareEncoder && hasHardwareHevcCbrEncoder(targetWidth, targetHeight)
                        ) {
                            outputVideoMimeType = MimeTypes.VIDEO_H265
                            currentBitrate = targetBitrate
                            Log.w(
                                TAG,
                                "[Video] Retrying ${item.name} (Pass ${pass + 1}) with HEVC CBR after format unsupported"
                            )
                            continue
                        }
                        if (!useSoftwareEncoder && hasSoftwareAvcEncoder(targetWidth, targetHeight)) {
                            useSoftwareEncoder = true
                            outputVideoMimeType = MimeTypes.VIDEO_H264
                            useCbrMode = isCbrSupported(
                                MimeTypes.VIDEO_H264,
                                targetWidth,
                                targetHeight,
                                softwareOnly = true
                            )
                            currentBitrate = targetBitrate
                            Log.w(
                                TAG,
                                "[Video] Retrying ${item.name} (Pass ${pass + 1}) with software AVC after format unsupported (cbr=$useCbrMode)"
                            )
                            continue
                        }
                        if (useCbrMode) {
                            useCbrMode = false
                            outputVideoMimeType = null
                            currentBitrate = targetBitrate
                            Log.w(
                                TAG,
                                "[Video] Retrying ${item.name} (Pass ${pass + 1}) with VBR after CBR format unsupported"
                            )
                            continue
                        }
                    }
                    break
                }

                val exportResult = attempt.exportResult
                val diffBytes = abs(passBytes - expectedTotalBytes)
                val diffPct = (passBytes - expectedTotalBytes) * 100.0 / expectedTotalBytes.coerceAtLeast(1L)
                val rateModeLabel = if (useCbrMode) "CBR" else "VBR"
                Log.d(
                    TAG,
                    "[Video] Pass $pass done ${item.name}: out=${formatMb(passBytes)} vs expected=${formatMb(expectedTotalBytes)} " +
                        "(${"%+.1f".format(diffPct)}%), reqBitrate=${currentBitrate / 1000}kbps, rc=$rateModeLabel, " +
                        "enc=${exportResult?.videoEncoderName ?: "unknown"}, " +
                        "vBitrate=${formatBitrateKbps(exportResult?.averageVideoBitrate)}, " +
                        "aBitrate=${formatBitrateKbps(exportResult?.averageAudioBitrate)}, " +
                        "proc=${formatConversionProcess(exportResult?.videoConversionProcess)}, ${passElapsed}ms"
                )

                val isTransmuxed =
                    exportResult?.videoConversionProcess == ExportResult.CONVERSION_PROCESS_TRANSMUXED
                val isValidSize = passBytes < item.sizeBytes && !isTransmuxed
                if (isValidSize && (chosenTemp == null || diffBytes < bestDiff)) {
                    chosenTemp = passTemp
                    bestDiff = diffBytes
                }

                if (isTransmuxed) {
                    Log.w(TAG, "[Video] Stopping ${item.name} after Pass $pass: output was transmuxed without re-encoding")
                    break
                }

                if (item.durationMs <= 0L ||
                    (diffPct >= -TARGET_UNDERSHOOT_TOLERANCE_PCT && diffPct <= TARGET_OVERSHOOT_TOLERANCE_PCT)
                ) {
                    break
                }
                if (pass >= MAX_VIDEO_PASSES) break

                val usedSoftwareNow = useSoftwareEncoder || isSoftwareEncoderName(exportResult?.videoEncoderName)
                val currentConfig = "$usedSoftwareNow|${outputVideoMimeType ?: "default"}|$useCbrMode"

                if (useSoftwareEncoder && prevPassBytes > 0L && passBytes >= prevPassBytes) {
                    Log.d(
                        TAG,
                        "[Video] Early stop ${item.name} after Pass $pass: " +
                            "software encoder did not improve size (${formatMb(prevPassBytes)} -> ${formatMb(passBytes)})"
                    )
                    break
                }

                if (!useCbrMode && diffPct > CBR_FALLBACK_OVERSHOOT_PCT) {
                    val activeMime = outputVideoMimeType ?: inferVideoMimeType(exportResult?.videoEncoderName)
                    if (isCbrSupported(activeMime, targetWidth, targetHeight, softwareOnly = useSoftwareEncoder)) {
                        useCbrMode = true
                        currentBitrate = targetBitrate
                        prevPassBytes = passBytes
                        prevPassConfig = currentConfig
                        Log.d(
                            TAG,
                            "[Video] Switch to CBR ${item.name} (Pass ${pass + 1}): " +
                                "enc=${exportResult?.videoEncoderName ?: "unknown"}, err=${"%+.1f".format(diffPct)}%, " +
                                "bitrate=${currentBitrate / 1000}kbps"
                        )
                        continue
                    }
                    if (!useSoftwareEncoder && activeMime != MimeTypes.VIDEO_H265 &&
                        hasHardwareHevcCbrEncoder(targetWidth, targetHeight)
                    ) {
                        outputVideoMimeType = MimeTypes.VIDEO_H265
                        useCbrMode = true
                        currentBitrate = targetBitrate
                        prevPassBytes = passBytes
                        prevPassConfig = currentConfig
                        Log.d(
                            TAG,
                            "[Video] Switch to HEVC CBR ${item.name} (Pass ${pass + 1}): " +
                                "avcEnc=${exportResult?.videoEncoderName ?: "unknown"} (no CBR), err=${"%+.1f".format(diffPct)}%, " +
                                "bitrate=${currentBitrate / 1000}kbps"
                        )
                        continue
                    }
                    if (!usedSoftwareNow && hasSoftwareAvcEncoder(targetWidth, targetHeight)) {
                        useSoftwareEncoder = true
                        outputVideoMimeType = MimeTypes.VIDEO_H264
                        useCbrMode = isCbrSupported(
                            MimeTypes.VIDEO_H264,
                            targetWidth,
                            targetHeight,
                            softwareOnly = true
                        )
                        currentBitrate = targetBitrate
                        prevPassBytes = passBytes
                        prevPassConfig = currentConfig
                        Log.d(
                            TAG,
                            "[Video] Fallback to software AVC ${item.name} (Pass ${pass + 1}): " +
                                "hwEnc=${exportResult?.videoEncoderName ?: "unknown"} (no CBR), cbr=$useCbrMode, " +
                                "err=${"%+.1f".format(diffPct)}%, bitrate=${currentBitrate / 1000}kbps"
                        )
                        continue
                    }
                }

                if (!usedSoftwareNow && useCbrMode && diffPct > SOFTWARE_FALLBACK_OVERSHOOT_PCT &&
                    hasSoftwareAvcEncoder(targetWidth, targetHeight)
                ) {
                    useSoftwareEncoder = true
                    outputVideoMimeType = MimeTypes.VIDEO_H264
                    useCbrMode = isCbrSupported(
                        MimeTypes.VIDEO_H264,
                        targetWidth,
                        targetHeight,
                        softwareOnly = true
                    )
                    currentBitrate = targetBitrate
                    prevPassBytes = passBytes
                    prevPassConfig = currentConfig
                    Log.d(
                        TAG,
                        "[Video] Fallback to software ${if (useCbrMode) "CBR" else "VBR"} ${item.name} (Pass ${pass + 1}): " +
                            "hwEnc=${exportResult?.videoEncoderName ?: "unknown"}, err=${"%+.1f".format(diffPct)}%, " +
                            "bitrate=${currentBitrate / 1000}kbps"
                    )
                    continue
                }

                if (prevPassBytes > 0L && prevPassConfig == currentConfig) {
                    val sizeDeltaRatio = abs(passBytes - prevPassBytes).toDouble() / prevPassBytes
                    if (sizeDeltaRatio <= STAGNANT_PASS_TOLERANCE) {
                        Log.d(
                            TAG,
                            "[Video] Early stop ${item.name} after Pass $pass: " +
                                "output unchanged (${formatMb(prevPassBytes)} -> ${formatMb(passBytes)})"
                        )
                        break
                    }
                }
                prevPassBytes = passBytes
                prevPassConfig = currentConfig

                val actualVideoBytes = (passBytes / MP4_OVERHEAD_FACTOR - estimatedAudio).coerceAtLeast(1.0)
                val desiredVideoBytes = (expectedTotalBytes / MP4_OVERHEAD_FACTOR - estimatedAudio).coerceAtLeast(1.0)
                val nextBitrate = (currentBitrate * (desiredVideoBytes / actualVideoBytes))
                    .toLong()
                    .coerceIn(MIN_VIDEO_BITRATE, MAX_VIDEO_BITRATE)
                    .toInt()

                if (abs(nextBitrate - currentBitrate) <= currentBitrate * MIN_BITRATE_ADJUST_RATIO) {
                    break
                }
                Log.d(
                    TAG,
                    "[Video] Trigger Pass ${pass + 1} ${item.name}: bitrate ${currentBitrate / 1000}kbps -> ${nextBitrate / 1000}kbps ($rateModeLabel)"
                )
                currentBitrate = nextBitrate
            }

            val finalTemp = chosenTemp
            if (finalTemp == null || finalTemp.length() <= 0L || finalTemp.length() >= item.sizeBytes) {
                Log.w(
                    TAG,
                    "[Video] Skipped ${item.name}: out=${formatMb(finalTemp?.length() ?: 0L)} >= orig=${formatMb(item.sizeBytes)}"
                )
                return null
            }

            val finalBytes = finalTemp.length()
            return withContext(Dispatchers.IO) {
                if (!moveTempToDestination(finalTemp, output)) {
                    Log.e(TAG, "[Video] Move failed: ${finalTemp.path} -> ${output.path}")
                    output.delete()
                    return@withContext null
                }
                if (mode == OptimizerSaveMode.REPLACE && !deleteSource(context, item)) {
                    Log.e(TAG, "[Video] Delete source failed (REPLACE): ${item.path}")
                    output.delete()
                    return@withContext null
                }
                saved = true
                reportProgress(100)
                MediaScannerConnection.scanFile(context, arrayOf(output.path, item.path), null, null)
                val totalElapsed = SystemClock.elapsedRealtime() - startMs
                val ratioPct = finalBytes * 100.0 / item.sizeBytes.coerceAtLeast(1L)
                val finalErrPct = (finalBytes - expectedTotalBytes) * 100.0 / expectedTotalBytes.coerceAtLeast(1L)
                Log.d(
                    TAG,
                    "[Video] Done ${item.name}: ${formatMb(item.sizeBytes)} -> ${formatMb(finalBytes)} " +
                        "(${"%.1f".format(ratioPct)}%, expected=${formatMb(expectedTotalBytes)}, err=${"%+.1f".format(finalErrPct)}%), total=${totalElapsed}ms"
                )
                output
            }
        } catch (ce: CancellationException) {
            withContext(Dispatchers.IO) { runCatching { output.delete() } }
            throw ce
        } finally {
            withContext(Dispatchers.IO) {
                for (temp in tempFiles) {
                    if (!saved || chosenTemp !== temp) {
                        runCatching { temp.delete() }
                    }
                    untrackActiveTempFile(context, temp)
                }
            }
        }
    }

    private data class VideoTransformAttempt(
        val errorCode: Int? = null,
        val exportResult: ExportResult? = null,
        val usedSoftwareDecoder: Boolean = false
    ) {
        val isSuccess: Boolean get() = errorCode == null
    }

    @androidx.annotation.OptIn(UnstableApi::class)
    private val softwareVideoDecoderSelector =
        MediaCodecSelector { mimeType, requiresSecureDecoder, requiresTunnelingDecoder ->
            val all = MediaCodecSelector.DEFAULT.getDecoderInfos(
                mimeType,
                requiresSecureDecoder,
                requiresTunnelingDecoder
            )
            if (!mimeType.startsWith("video/")) {
                all
            } else {
                val software = all.filter { !it.hardwareAccelerated }
                if (software.isEmpty()) all else software
            }
        }

    @androidx.annotation.OptIn(UnstableApi::class)
    private val softwareVideoEncoderSelector = EncoderSelector { mimeType ->
        val all = EncoderUtil.getSupportedEncoders(mimeType)
        val software = all.filter { !EncoderUtil.isHardwareAccelerated(it, mimeType) }
        if (software.isEmpty()) {
            all
        } else {
            val sorted = software.sortedBy { info ->
                when {
                    info.name.equals("c2.android.avc.encoder", ignoreCase = true) -> 0
                    info.name.startsWith("c2.android.", ignoreCase = true) -> 1
                    else -> 2
                }
            }
            ImmutableList.copyOf(sorted)
        }
    }

    @androidx.annotation.OptIn(UnstableApi::class)
    private fun isSizeSupportedOrUnknown(
        info: MediaCodecInfo,
        mimeType: String,
        width: Int,
        height: Int
    ): Boolean {
        if (width <= 0 || height <= 0) return true
        return EncoderUtil.isSizeSupported(info, mimeType, width, height) ||
            EncoderUtil.isSizeSupported(info, mimeType, height, width)
    }

    private fun isBitrateModeSupported(
        info: MediaCodecInfo,
        mimeType: String,
        bitrateMode: Int
    ): Boolean {
        return runCatching {
            info.getCapabilitiesForType(mimeType)
                .encoderCapabilities
                ?.isBitrateModeSupported(bitrateMode) == true
        }.getOrDefault(false)
    }

    @androidx.annotation.OptIn(UnstableApi::class)
    private fun isCbrSupported(
        mimeType: String,
        width: Int,
        height: Int,
        softwareOnly: Boolean = false
    ): Boolean {
        return EncoderUtil.getSupportedEncoders(mimeType).any { info ->
            val isHw = EncoderUtil.isHardwareAccelerated(info, mimeType)
            (!softwareOnly || !isHw) &&
                isSizeSupportedOrUnknown(info, mimeType, width, height) &&
                isBitrateModeSupported(info, mimeType, MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CBR)
        }
    }

    @androidx.annotation.OptIn(UnstableApi::class)
    private fun hasHardwareHevcCbrEncoder(width: Int, height: Int): Boolean {
        return EncoderUtil.getSupportedEncoders(MimeTypes.VIDEO_H265).any { info ->
            EncoderUtil.isHardwareAccelerated(info, MimeTypes.VIDEO_H265) &&
                isSizeSupportedOrUnknown(info, MimeTypes.VIDEO_H265, width, height) &&
                isBitrateModeSupported(
                    info,
                    MimeTypes.VIDEO_H265,
                    MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CBR
                )
        }
    }

    @androidx.annotation.OptIn(UnstableApi::class)
    private fun hasSoftwareAvcEncoder(width: Int, height: Int): Boolean {
        if (width <= 0 || height <= 0) return false
        return EncoderUtil.getSupportedEncoders(MimeTypes.VIDEO_H264).any { info ->
            !EncoderUtil.isHardwareAccelerated(info, MimeTypes.VIDEO_H264) &&
                isSizeSupportedOrUnknown(info, MimeTypes.VIDEO_H264, width, height)
        }
    }

    private fun readVideoMimeType(item: OptimizerItem): String {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(item.path)
            (0 until extractor.trackCount)
                .mapNotNull { index -> extractor.getTrackFormat(index).getString(MediaFormat.KEY_MIME) }
                .firstOrNull { it.startsWith("video/") }
                ?: MimeTypes.VIDEO_H264
        } catch (_: Exception) {
            MimeTypes.VIDEO_H264
        } finally {
            extractor.release()
        }
    }

    private fun inferVideoMimeType(encoderName: String?): String {
        val lower = encoderName?.lowercase().orEmpty()
        return if (lower.contains("hevc") || lower.contains("h265") || lower.contains("265")) {
            MimeTypes.VIDEO_H265
        } else {
            MimeTypes.VIDEO_H264
        }
    }

    private fun isSoftwareEncoderName(name: String?): Boolean {
        if (name.isNullOrBlank()) return false
        val lower = name.lowercase()
        return lower.startsWith("c2.android.") ||
            lower.startsWith("omx.google.") ||
            lower.contains(".sw.") ||
            lower.contains("software")
    }

    private fun formatBitrateKbps(bitrate: Int?): String {
        return if (bitrate != null && bitrate > 0) "${bitrate / 1000}kbps" else "n/a"
    }

    @androidx.annotation.OptIn(UnstableApi::class)
    private fun formatConversionProcess(process: Int?): String = when (process) {
        ExportResult.CONVERSION_PROCESS_TRANSCODED -> "TRANSCODED"
        ExportResult.CONVERSION_PROCESS_TRANSMUXED -> "TRANSMUXED"
        ExportResult.CONVERSION_PROCESS_TRANSMUXED_AND_TRANSCODED -> "MIXED"
        else -> "NA"
    }

    @androidx.annotation.OptIn(UnstableApi::class)
    private suspend fun runVideoTransform(
        context: Context,
        item: OptimizerItem,
        shortSide: Int,
        targetHeight: Int,
        resolution: OptimizerResolution,
        targetBitrate: Int,
        useCbrMode: Boolean,
        outputVideoMimeType: String?,
        preferSoftwareEncoder: Boolean,
        preferSoftwareDecoder: Boolean,
        outputFile: File,
        onProgress: ((Int) -> Unit)? = null
    ): VideoTransformAttempt {
        val encoderSettingsBuilder = VideoEncoderSettings.Builder()
            .setBitrate(targetBitrate)
        if (useCbrMode) {
            encoderSettingsBuilder.setBitrateMode(MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CBR)
        }
        val encoderSettings = encoderSettingsBuilder.build()
        val isDownscaling = shortSide > resolution.shortSide && targetHeight > 0
        val firstAttempt = executeVideoTransform(
            context = context,
            item = item,
            shortSide = shortSide,
            targetHeight = targetHeight,
            resolution = resolution,
            encoderSettings = encoderSettings,
            outputVideoMimeType = outputVideoMimeType,
            preferSoftwareEncoder = preferSoftwareEncoder,
            preferSoftwareDecoder = preferSoftwareDecoder,
            outputFile = outputFile,
            onProgress = onProgress
        )
        if (firstAttempt.isSuccess) return firstAttempt

        if (!preferSoftwareDecoder &&
            (firstAttempt.errorCode == ExportException.ERROR_CODE_DECODING_FAILED ||
                firstAttempt.errorCode == ExportException.ERROR_CODE_DECODER_INIT_FAILED)
        ) {
            Log.w(TAG, "[Video] Retrying ${item.name} with software video decoder")
            withContext(Dispatchers.IO) { runCatching { outputFile.delete() } }
            val swDecodeAttempt = executeVideoTransform(
                context = context,
                item = item,
                shortSide = shortSide,
                targetHeight = targetHeight,
                resolution = resolution,
                encoderSettings = encoderSettings,
                outputVideoMimeType = outputVideoMimeType,
                preferSoftwareEncoder = preferSoftwareEncoder,
                preferSoftwareDecoder = true,
                outputFile = outputFile,
                onProgress = onProgress
            )
            if (swDecodeAttempt.isSuccess ||
                swDecodeAttempt.errorCode != ExportException.ERROR_CODE_ENCODING_FORMAT_UNSUPPORTED ||
                !isDownscaling ||
                useCbrMode
            ) {
                return swDecodeAttempt
            }
            Log.w(TAG, "[Video] Retrying ${item.name} with software decoder + default encoder settings")
            withContext(Dispatchers.IO) { runCatching { outputFile.delete() } }
            return executeVideoTransform(
                context = context,
                item = item,
                shortSide = shortSide,
                targetHeight = targetHeight,
                resolution = resolution,
                encoderSettings = null,
                outputVideoMimeType = outputVideoMimeType,
                preferSoftwareEncoder = preferSoftwareEncoder,
                preferSoftwareDecoder = true,
                outputFile = outputFile,
                onProgress = onProgress
            )
        }

        if (firstAttempt.errorCode == ExportException.ERROR_CODE_ENCODING_FORMAT_UNSUPPORTED &&
            !useCbrMode &&
            isDownscaling
        ) {
            Log.w(TAG, "[Video] Retrying ${item.name} with default encoder settings (hw downscale fallback)")
            withContext(Dispatchers.IO) { runCatching { outputFile.delete() } }
            return executeVideoTransform(
                context = context,
                item = item,
                shortSide = shortSide,
                targetHeight = targetHeight,
                resolution = resolution,
                encoderSettings = null,
                outputVideoMimeType = outputVideoMimeType,
                preferSoftwareEncoder = false,
                preferSoftwareDecoder = preferSoftwareDecoder,
                outputFile = outputFile,
                onProgress = onProgress
            )
        }
        return firstAttempt
    }

    @androidx.annotation.OptIn(UnstableApi::class)
    private suspend fun executeVideoTransform(
        context: Context,
        item: OptimizerItem,
        shortSide: Int,
        targetHeight: Int,
        resolution: OptimizerResolution,
        encoderSettings: VideoEncoderSettings?,
        outputVideoMimeType: String?,
        preferSoftwareEncoder: Boolean,
        preferSoftwareDecoder: Boolean,
        outputFile: File,
        onProgress: ((Int) -> Unit)? = null
    ): VideoTransformAttempt {
        val encoderBuilder = DefaultEncoderFactory.Builder(context.applicationContext)
            .setEnableFallback(true)
        if (preferSoftwareEncoder) {
            encoderBuilder.setVideoEncoderSelector(softwareVideoEncoderSelector)
        }
        if (encoderSettings != null) {
            encoderBuilder.setRequestedVideoEncoderSettings(encoderSettings)
        }
        val encoder = encoderBuilder.build()

        val decoderFactoryBuilder = DefaultDecoderFactory.Builder(context.applicationContext)
            .setEnableDecoderFallback(true)
        if (preferSoftwareDecoder) {
            decoderFactoryBuilder
                .setShouldConfigureOperatingRate(false)
                .setMediaCodecSelector(softwareVideoDecoderSelector)
        }
        val assetLoaderFactory = DefaultAssetLoaderFactory(
            context.applicationContext,
            decoderFactoryBuilder.build(),
            Clock.DEFAULT
        )

        return withContext(Dispatchers.Main) {
            coroutineScope {
                var progressJob: Job? = null
                try {
                    suspendCancellableCoroutine { continuation ->
                        val transformerBuilder = Transformer.Builder(context.applicationContext)
                            .setAssetLoaderFactory(assetLoaderFactory)
                            .setEncoderFactory(encoder)
                            .addListener(object : Transformer.Listener {
                                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                                    progressJob?.cancel()
                                    if (continuation.isActive) {
                                        continuation.resume(
                                            VideoTransformAttempt(
                                                exportResult = exportResult,
                                                usedSoftwareDecoder = preferSoftwareDecoder
                                            )
                                        )
                                    }
                                }

                                override fun onError(
                                    composition: Composition,
                                    exportResult: ExportResult,
                                    exportException: ExportException
                                ) {
                                    progressJob?.cancel()
                                    Log.e(
                                        TAG,
                                        "[Video] Transformer error for ${item.name}: code=${exportException.errorCodeName}",
                                        exportException
                                    )
                                    if (continuation.isActive) {
                                        continuation.resume(
                                            VideoTransformAttempt(
                                                errorCode = exportException.errorCode,
                                                usedSoftwareDecoder = preferSoftwareDecoder
                                            )
                                        )
                                    }
                                }
                            })
                        val resolvedMimeType = outputVideoMimeType ?: if (preferSoftwareEncoder) MimeTypes.VIDEO_H264 else null
                        if (resolvedMimeType != null) {
                            transformerBuilder.setVideoMimeType(resolvedMimeType)
                        }
                        val transformer = transformerBuilder.build()

                        val builder = EditedMediaItem.Builder(MediaItem.fromUri(item.uri))
                        if (shortSide > resolution.shortSide && targetHeight > 0) {
                            builder.setEffects(
                                Effects(
                                    emptyList(),
                                    listOf(Presentation.createForHeight(targetHeight))
                                )
                            )
                        }
                        runCatching { transformer.start(builder.build(), outputFile.path) }
                            .onSuccess {
                                if (onProgress != null) {
                                    val progressHolder = ProgressHolder()
                                    progressJob = launch {
                                        var lastReported = -1
                                        while (isActive) {
                                            if (transformer.getProgress(progressHolder) == Transformer.PROGRESS_STATE_AVAILABLE) {
                                                val pct = progressHolder.progress.coerceIn(0, 100)
                                                if (pct != lastReported) {
                                                    lastReported = pct
                                                    onProgress(pct)
                                                }
                                            }
                                            delay(PROGRESS_POLL_INTERVAL_MS)
                                        }
                                    }
                                }
                            }
                            .onFailure {
                                progressJob?.cancel()
                                Log.e(TAG, "[Video] Failed to start Transformer for ${item.name}", it)
                                if (continuation.isActive) {
                                    continuation.resume(
                                        VideoTransformAttempt(
                                            errorCode = ExportException.ERROR_CODE_UNSPECIFIED,
                                            usedSoftwareDecoder = preferSoftwareDecoder
                                        )
                                    )
                                }
                            }
                        continuation.invokeOnCancellation {
                            progressJob?.cancel()
                            transformer.cancel()
                        }
                    }
                } finally {
                    progressJob?.cancel()
                }
            }
        }
    }

    private fun decodeAndTransformPhoto(path: String, targetShortSide: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        val rawShortSide = min(bounds.outWidth, bounds.outHeight)
        var sampleSize = 1
        while ((rawShortSide / (sampleSize * 2)) >= targetShortSide) {
            sampleSize *= 2
        }

        val decodeOptions = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        val decoded = BitmapFactory.decodeFile(path, decodeOptions) ?: return null

        val decodedShort = min(decoded.width, decoded.height)
        val scale = if (decodedShort > targetShortSide && decodedShort > 0) {
            targetShortSide.toFloat() / decodedShort
        } else 1f

        val matrix = buildExifMatrix(path)
        if (scale < 1f) {
            matrix.postScale(scale, scale)
        }

        if (matrix.isIdentity) {
            return decoded
        }

        return try {
            val transformed = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
            if (transformed !== decoded) {
                decoded.recycle()
            }
            transformed
        } catch (_: OutOfMemoryError) {
            decoded
        }
    }

    private fun buildExifMatrix(path: String): Matrix {
        val matrix = Matrix()
        val orientation = runCatching {
            ExifInterface(path).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.postScale(-1f, 1f)
            }
        }
        return matrix
    }

    fun cleanupOrphanTempFiles(context: Context) {
        synchronized(tempTrackerLock) {
            val prefs = context.applicationContext.getSharedPreferences(TEMP_PREFS_NAME, Context.MODE_PRIVATE)
            val tracked = prefs.getStringSet(KEY_ACTIVE_TEMP_PATHS, emptySet()).orEmpty()
            for (path in tracked) {
                runCatching { File(path).delete() }
            }
            if (tracked.isNotEmpty()) {
                prefs.edit().remove(KEY_ACTIVE_TEMP_PATHS).apply()
            }
        }
        runCatching {
            context.applicationContext.cacheDir
                ?.listFiles { file -> file.name.startsWith(".optimizer_") && file.name.endsWith(".tmp") }
                ?.forEach { it.delete() }
        }
    }

    private fun trackActiveTempFile(context: Context, file: File) {
        synchronized(tempTrackerLock) {
            val prefs = context.applicationContext.getSharedPreferences(TEMP_PREFS_NAME, Context.MODE_PRIVATE)
            val updated = prefs.getStringSet(KEY_ACTIVE_TEMP_PATHS, emptySet()).orEmpty().toMutableSet()
            updated.add(file.absolutePath)
            prefs.edit().putStringSet(KEY_ACTIVE_TEMP_PATHS, updated).apply()
        }
    }

    private fun untrackActiveTempFile(context: Context, file: File) {
        synchronized(tempTrackerLock) {
            val prefs = context.applicationContext.getSharedPreferences(TEMP_PREFS_NAME, Context.MODE_PRIVATE)
            val current = prefs.getStringSet(KEY_ACTIVE_TEMP_PATHS, emptySet()).orEmpty()
            if (file.absolutePath in current) {
                val updated = current.toMutableSet().apply { remove(file.absolutePath) }
                prefs.edit().putStringSet(KEY_ACTIVE_TEMP_PATHS, updated).apply()
            }
        }
    }

    private fun createSiblingTempFile(parentDir: File?, extension: String, fallbackCacheDir: File): File {
        val fileName = ".optimizer_${UUID.randomUUID()}.$extension.tmp"
        if (parentDir != null && parentDir.exists() && parentDir.canWrite()) {
            val candidate = File(parentDir, fileName)
            val created = runCatching { candidate.createNewFile() }.getOrDefault(false)
            if (created) return candidate
        }
        return File(fallbackCacheDir, fileName)
    }

    private fun moveTempToDestination(tempFile: File, output: File): Boolean {
        if (tempFile.renameTo(output)) return true
        return runCatching {
            tempFile.copyTo(output, overwrite = true)
            tempFile.delete()
            true
        }.getOrDefault(false)
    }

    private fun deleteSource(context: Context, item: OptimizerItem): Boolean {
        val source = File(item.path)
        if (!source.exists() || source.delete()) return true
        val deletedRows = runCatching {
            context.contentResolver.delete(item.uri, null, null)
        }.getOrDefault(0)
        return deletedRows > 0 || !source.exists()
    }

    private fun formatMb(bytes: Long): String = "${"%.2f".format(bytes / 1_048_576.0)}MB"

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
