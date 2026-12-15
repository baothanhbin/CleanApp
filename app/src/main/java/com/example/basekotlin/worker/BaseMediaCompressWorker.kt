package com.example.basekotlin.worker

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ListenableWorker
import androidx.work.OneTimeWorkRequest
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.example.basekotlin.data.optimizer.MediaCompressor
import com.example.basekotlin.data.optimizer.OptimizerItem
import com.example.basekotlin.data.optimizer.OptimizerQuality
import com.example.basekotlin.data.optimizer.OptimizerResolution
import com.example.basekotlin.data.optimizer.OptimizerSaveMode
import com.google.gson.Gson
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

abstract class BaseMediaCompressWorker(
    appContext: Context,
    workerParams: WorkerParameters,
    protected val gson: Gson
) : CoroutineWorker(appContext, workerParams) {

    protected abstract val sourceType: String
    protected open val maxConcurrency: Int = 1
    protected open val reportsItemProgress: Boolean = false

    private val stateMutex = Mutex()

    protected abstract suspend fun compressItem(
        item: OptimizerItem,
        resolution: OptimizerResolution,
        quality: OptimizerQuality,
        saveMode: OptimizerSaveMode,
        qualityPercent: Int,
        onProgress: (Int) -> Unit = {}
    ): File?

    override suspend fun doWork(): Result {
        val requestPath = inputData.getString(KEY_REQUEST_FILE) ?: return Result.failure()
        val requestFile = File(requestPath)
        val workSessionId = inputData.getString(KEY_SESSION_ID)
        if (workSessionId != CURRENT_PROCESS_SESSION_ID) {
            Log.w(
                TAG,
                "[Worker:${javaClass.simpleName}] Aborting stale job from previous app session"
            )
            withContext(Dispatchers.IO) {
                runCatching { requestFile.delete() }
                MediaCompressor.cleanupOrphanTempFiles(applicationContext)
            }
            return Result.failure()
        }
        val payload = withContext(Dispatchers.IO) {
            runCatching {
                gson.fromJson(requestFile.readText(), CompressRequestPayload::class.java)
            }.getOrNull()
        } ?: run {
            requestFile.delete()
            return Result.failure()
        }

        val resolution = runCatching { OptimizerResolution.valueOf(payload.resolution) }
            .getOrDefault(OptimizerResolution.FHD)
        val quality = runCatching { OptimizerQuality.valueOf(payload.quality) }
            .getOrDefault(OptimizerQuality.BALANCED)
        val saveMode = runCatching { OptimizerSaveMode.valueOf(payload.saveMode) }
            .getOrDefault(OptimizerSaveMode.COPY)
        val qualityPercent = payload.qualityPercent.coerceIn(10, 99)

        val total = payload.items.size
        val processedPaths = payload.processedPaths.toMutableSet()
        val remainingItems = payload.items
            .filterNot { it.path in processedPaths }
            .map { it.toOptimizerItem() }

        if (total == 0) {
            requestFile.delete()
            return Result.success(
                workDataOf(
                    KEY_COMPLETED to 0,
                    KEY_ORIGINAL_BYTES to 0L,
                    KEY_COMPRESSED_BYTES to 0L,
                    KEY_SOURCE to sourceType
                )
            )
        }

        var completedCount = payload.completedCount
        var originalBytes = payload.originalBytes
        var compressedBytes = payload.compressedBytes
        var finishedAll = false
        val workerStartMs = SystemClock.elapsedRealtime()

        Log.d(
            TAG,
            "[Worker:${javaClass.simpleName}] Start: source=$sourceType, total=$total, " +
                "remaining=${remainingItems.size}, concurrency=$maxConcurrency, q=$qualityPercent%, " +
                "res=$resolution, mode=$saveMode, attempt=$runAttemptCount"
        )

        try {
            if (maxConcurrency <= 1) {
                for (item in remainingItems) {
                    currentCoroutineContext().ensureActive()
                    if (isStopped) break

                    val displayIndex = (processedPaths.size + 1).coerceAtMost(total)
                    val initialItemProgress = if (reportsItemProgress) 0 else ITEM_PROGRESS_UNAVAILABLE
                    updateProgress(
                        current = displayIndex,
                        total = total,
                        completed = completedCount,
                        itemProgress = initialItemProgress
                    )

                    var lastProgressPercent = initialItemProgress
                    var lastProgressTimeMs = SystemClock.elapsedRealtime()
                    val output = compressSafely(
                        item = item,
                        resolution = resolution,
                        quality = quality,
                        saveMode = saveMode,
                        qualityPercent = qualityPercent,
                        onProgress = { pct ->
                            if (!reportsItemProgress || isStopped) return@compressSafely
                            val clamped = pct.coerceIn(0, 100)
                            val now = SystemClock.elapsedRealtime()
                            val shouldEmit = clamped != lastProgressPercent &&
                                (clamped == 100 || now - lastProgressTimeMs >= PROGRESS_DISPATCH_MIN_INTERVAL_MS)
                            if (shouldEmit) {
                                lastProgressPercent = clamped
                                lastProgressTimeMs = now
                                updateProgressAsync(
                                    current = displayIndex,
                                    total = total,
                                    completed = completedCount,
                                    itemProgress = clamped
                                )
                            }
                        }
                    )
                    stateMutex.withLock {
                        processedPaths.add(item.path)
                        if (output != null) {
                            completedCount++
                            originalBytes += item.sizeBytes
                            compressedBytes += output.length()
                        }
                        persistCheckpoint(
                            requestFile,
                            payload,
                            processedPaths,
                            completedCount,
                            originalBytes,
                            compressedBytes
                        )
                    }
                }
            } else {
                val semaphore = Semaphore(maxConcurrency)
                coroutineScope {
                    remainingItems.map { item ->
                        async(Dispatchers.IO) {
                            semaphore.withPermit {
                                currentCoroutineContext().ensureActive()
                                if (isStopped) return@withPermit

                                val output = compressSafely(item, resolution, quality, saveMode, qualityPercent)
                                val (doneCount, currentCompleted) = stateMutex.withLock {
                                    processedPaths.add(item.path)
                                    if (output != null) {
                                        completedCount++
                                        originalBytes += item.sizeBytes
                                        compressedBytes += output.length()
                                    }
                                    persistCheckpoint(
                                        requestFile,
                                        payload,
                                        processedPaths,
                                        completedCount,
                                        originalBytes,
                                        compressedBytes
                                    )
                                    processedPaths.size to completedCount
                                }
                                updateProgress(
                                    current = doneCount,
                                    total = total,
                                    completed = currentCompleted
                                )
                            }
                        }
                    }.awaitAll()
                }
            }

            if (isStopped && processedPaths.size < total) {
                Log.w(
                    TAG,
                    "[Worker:${javaClass.simpleName}] Stopped early (reason=$stopReason) at " +
                        "${processedPaths.size}/$total -> cancelling without retry"
                )
                return Result.failure()
            }

            finishedAll = true
            val freed = (originalBytes - compressedBytes).coerceAtLeast(0L)
            val totalMs = SystemClock.elapsedRealtime() - workerStartMs
            Log.d(
                TAG,
                "[Worker:${javaClass.simpleName}] Finished: completed=$completedCount/$total, " +
                    "orig=${originalBytes / 1024}KB -> out=${compressedBytes / 1024}KB, " +
                    "freed=${freed / 1024}KB, elapsed=${totalMs}ms"
            )

            return Result.success(
                workDataOf(
                    KEY_COMPLETED to completedCount,
                    KEY_ORIGINAL_BYTES to originalBytes,
                    KEY_COMPRESSED_BYTES to compressedBytes,
                    KEY_SOURCE to sourceType
                )
            )
        } finally {
            withContext(Dispatchers.IO) {
                runCatching { requestFile.delete() }
            }
        }
    }

    private suspend fun compressSafely(
        item: OptimizerItem,
        resolution: OptimizerResolution,
        quality: OptimizerQuality,
        saveMode: OptimizerSaveMode,
        qualityPercent: Int,
        onProgress: (Int) -> Unit = {}
    ): File? = try {
        compressItem(item, resolution, quality, saveMode, qualityPercent, onProgress)
    } catch (ce: CancellationException) {
        throw ce
    } catch (t: Throwable) {
        Log.e(TAG, "[Worker:${javaClass.simpleName}] Error compressing ${item.name}", t)
        null
    }

    private suspend fun persistCheckpoint(
        requestFile: File,
        payload: CompressRequestPayload,
        processedPaths: Set<String>,
        completedCount: Int,
        originalBytes: Long,
        compressedBytes: Long
    ) {
        val updated = payload.copy(
            processedPaths = processedPaths.toList(),
            completedCount = completedCount,
            originalBytes = originalBytes,
            compressedBytes = compressedBytes
        )
        withContext(Dispatchers.IO) {
            runCatching { requestFile.writeText(gson.toJson(updated)) }
        }
    }

    private suspend fun updateProgress(
        current: Int,
        total: Int,
        completed: Int,
        itemProgress: Int = ITEM_PROGRESS_UNAVAILABLE
    ) {
        runCatching {
            setProgress(
                workDataOf(
                    KEY_CURRENT to current,
                    KEY_TOTAL to total,
                    KEY_COMPLETED to completed,
                    KEY_ITEM_PROGRESS to itemProgress
                )
            )
        }
    }

    private fun updateProgressAsync(
        current: Int,
        total: Int,
        completed: Int,
        itemProgress: Int
    ) {
        runCatching {
            setProgressAsync(
                workDataOf(
                    KEY_CURRENT to current,
                    KEY_TOTAL to total,
                    KEY_COMPLETED to completed,
                    KEY_ITEM_PROGRESS to itemProgress
                )
            )
        }
    }

    protected data class CompressRequestPayload(
        val resolution: String,
        val quality: String,
        val saveMode: String,
        val qualityPercent: Int,
        val items: List<CompressItemPayload>,
        val processedPaths: List<String> = emptyList(),
        val completedCount: Int = 0,
        val originalBytes: Long = 0L,
        val compressedBytes: Long = 0L
    )

    protected data class CompressItemPayload(
        val uriString: String,
        val path: String,
        val name: String,
        val sizeBytes: Long,
        val width: Int,
        val height: Int,
        val added: Long,
        val durationMs: Long
    ) {
        fun toOptimizerItem() = OptimizerItem(
            uri = Uri.parse(uriString),
            path = path,
            name = name,
            sizeBytes = sizeBytes,
            width = width,
            height = height,
            added = added,
            durationMs = durationMs
        )

        companion object {
            fun from(item: OptimizerItem) = CompressItemPayload(
                uriString = item.uri.toString(),
                path = item.path,
                name = item.name,
                sizeBytes = item.sizeBytes,
                width = item.width,
                height = item.height,
                added = item.added,
                durationMs = item.durationMs
            )
        }
    }

    companion object {
        private const val TAG = "MediaCompress"
        private val CURRENT_PROCESS_SESSION_ID: String = UUID.randomUUID().toString()
        const val KEY_SESSION_ID = "session_id"
        const val KEY_REQUEST_FILE = "request_file"
        const val KEY_CURRENT = "current"
        const val KEY_TOTAL = "total"
        const val KEY_COMPLETED = "completed"
        const val KEY_ITEM_PROGRESS = "item_progress"
        const val ITEM_PROGRESS_UNAVAILABLE = -1
        private const val PROGRESS_DISPATCH_MIN_INTERVAL_MS = 250L
        const val KEY_ORIGINAL_BYTES = "original_bytes"
        const val KEY_COMPRESSED_BYTES = "compressed_bytes"
        const val KEY_SOURCE = "source"

        fun cancelStaleWorkOnAppStart(context: Context) {
            val appContext = context.applicationContext
            runCatching {
                val wm = WorkManager.getInstance(appContext)
                wm.cancelAllWorkByTag(ImageCompressWorker.WORK_TAG)
                wm.cancelAllWorkByTag(VideoCompressWorker.WORK_TAG)
                wm.pruneWork()
            }
        }

        fun cleanupStaleFilesOnAppStart(context: Context) {
            val appContext = context.applicationContext
            runCatching {
                File(appContext.filesDir, "compress_jobs").listFiles()?.forEach { it.delete() }
            }
            MediaCompressor.cleanupOrphanTempFiles(appContext)
        }

        internal fun <W : ListenableWorker> enqueueWork(
            context: Context,
            workerClass: Class<W>,
            uniqueWorkName: String,
            workTag: String,
            sourceType: String,
            items: List<OptimizerItem>,
            resolution: OptimizerResolution,
            quality: OptimizerQuality,
            saveMode: OptimizerSaveMode,
            qualityPercent: Int
        ): OneTimeWorkRequest {
            val jobsDir = File(context.filesDir, "compress_jobs").apply { mkdirs() }
            val requestFile = File(jobsDir, "${sourceType}_job_${UUID.randomUUID()}.json")
            val payload = CompressRequestPayload(
                resolution = resolution.name,
                quality = quality.name,
                saveMode = saveMode.name,
                qualityPercent = qualityPercent,
                items = items.map { CompressItemPayload.from(it) }
            )
            requestFile.writeText(Gson().toJson(payload))

            val request = OneTimeWorkRequest.Builder(workerClass)
                .setInputData(
                    workDataOf(
                        KEY_SESSION_ID to CURRENT_PROCESS_SESSION_ID,
                        KEY_REQUEST_FILE to requestFile.absolutePath,
                        KEY_TOTAL to items.size,
                        KEY_SOURCE to sourceType
                    )
                )
                .addTag(workTag)
                .build()

            WorkManager.getInstance(context).enqueueUniqueWork(
                uniqueWorkName,
                ExistingWorkPolicy.REPLACE,
                request
            )
            return request
        }
    }
}
