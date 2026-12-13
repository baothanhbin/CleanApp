package com.example.basekotlin.worker

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.text.format.Formatter
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ListenableWorker
import androidx.work.OneTimeWorkRequest
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.example.basekotlin.R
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
    protected abstract val notificationId: Int
    protected abstract val notificationTitleRes: Int
    protected open val maxConcurrency: Int = 1

    private val stateMutex = Mutex()
    private var lastNotificationUpdateMs = 0L

    protected abstract suspend fun compressItem(
        item: OptimizerItem,
        resolution: OptimizerResolution,
        quality: OptimizerQuality,
        saveMode: OptimizerSaveMode,
        qualityPercent: Int
    ): File?

    override suspend fun doWork(): Result {
        val requestPath = inputData.getString(KEY_REQUEST_FILE) ?: return Result.failure()
        val requestFile = File(requestPath)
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
            showProgressNotification(processedPaths.size, total)
            lastNotificationUpdateMs = SystemClock.elapsedRealtime()

            if (maxConcurrency <= 1) {
                for (item in remainingItems) {
                    currentCoroutineContext().ensureActive()
                    if (isStopped) break

                    val displayIndex = (processedPaths.size + 1).coerceAtMost(total)
                    updateProgressAndNotification(
                        current = displayIndex,
                        total = total,
                        completed = completedCount,
                        forceNotification = true
                    )

                    val output = compressSafely(item, resolution, quality, saveMode, qualityPercent)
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
                                updateProgressAndNotification(
                                    current = doneCount,
                                    total = total,
                                    completed = currentCompleted,
                                    forceNotification = (doneCount == 1 || doneCount == total)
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
                        "${processedPaths.size}/$total -> scheduling retry"
                )
                return Result.retry()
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
            if (completedCount > 0) {
                showCompletionNotification(completedCount, freed)
            }

            return Result.success(
                workDataOf(
                    KEY_COMPLETED to completedCount,
                    KEY_ORIGINAL_BYTES to originalBytes,
                    KEY_COMPRESSED_BYTES to compressedBytes,
                    KEY_SOURCE to sourceType
                )
            )
        } finally {
            cancelProgressNotification()
            val cancelledByApp = stopReason == WorkInfo.STOP_REASON_CANCELLED_BY_APP
            if (finishedAll || cancelledByApp) {
                withContext(Dispatchers.IO) {
                    runCatching { requestFile.delete() }
                }
            }
        }
    }

    private suspend fun compressSafely(
        item: OptimizerItem,
        resolution: OptimizerResolution,
        quality: OptimizerQuality,
        saveMode: OptimizerSaveMode,
        qualityPercent: Int
    ): File? = try {
        compressItem(item, resolution, quality, saveMode, qualityPercent)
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

    private suspend fun updateProgressAndNotification(
        current: Int,
        total: Int,
        completed: Int,
        forceNotification: Boolean
    ) {
        runCatching {
            setProgress(
                workDataOf(
                    KEY_CURRENT to current,
                    KEY_TOTAL to total,
                    KEY_COMPLETED to completed
                )
            )
        }
        val now = SystemClock.elapsedRealtime()
        if (forceNotification || now - lastNotificationUpdateMs >= NOTIFICATION_UPDATE_INTERVAL_MS) {
            lastNotificationUpdateMs = now
            showProgressNotification(current, total)
        }
    }

    private fun showProgressNotification(current: Int, total: Int) {
        runCatching {
            ensureNotificationChannel()
            val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                ?: return
            val contentText = if (total > 0 && current > 0) {
                applicationContext.getString(R.string.compressing_count, current, total)
            } else {
                applicationContext.getString(R.string.compress)
            }
            val cancelIntent = WorkManager.getInstance(applicationContext).createCancelPendingIntent(id)

            val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
                .setSmallIcon(R.drawable.logo_app)
                .setContentTitle(applicationContext.getString(notificationTitleRes))
                .setContentText(contentText)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setProgress(total, current, total <= 0)
                .addAction(0, applicationContext.getString(R.string.cancel), cancelIntent)
                .build()

            manager.notify(notificationId, notification)
        }
    }

    private fun cancelProgressNotification() {
        runCatching {
            val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                ?: return
            manager.cancel(notificationId)
        }
    }

    private fun showCompletionNotification(completed: Int, freedBytes: Long) {
        runCatching {
            ensureNotificationChannel()
            val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                ?: return
            val freedText = applicationContext.getString(
                R.string.freed_size,
                Formatter.formatFileSize(applicationContext, freedBytes)
            )
            val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
                .setSmallIcon(R.drawable.logo_app)
                .setContentTitle(applicationContext.getString(R.string.compression_complete))
                .setContentText("$completed • $freedText")
                .setAutoCancel(true)
                .build()
            manager.notify(notificationId + COMPLETION_NOTIFICATION_OFFSET, notification)
        }
    }

    private fun ensureNotificationChannel() {
        val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            applicationContext.getString(R.string.compress),
            NotificationManager.IMPORTANCE_LOW
        )
        manager.createNotificationChannel(channel)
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
        const val KEY_REQUEST_FILE = "request_file"
        const val KEY_CURRENT = "current"
        const val KEY_TOTAL = "total"
        const val KEY_COMPLETED = "completed"
        const val KEY_ORIGINAL_BYTES = "original_bytes"
        const val KEY_COMPRESSED_BYTES = "compressed_bytes"
        const val KEY_SOURCE = "source"

        private const val CHANNEL_ID = "media_compress_channel"
        private const val NOTIFICATION_UPDATE_INTERVAL_MS = 400L
        private const val COMPLETION_NOTIFICATION_OFFSET = 100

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
