package com.example.basekotlin.worker

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.OneTimeWorkRequest
import androidx.work.WorkerParameters
import com.example.basekotlin.data.optimizer.MediaCompressor
import com.example.basekotlin.data.optimizer.OptimizerItem
import com.example.basekotlin.data.optimizer.OptimizerQuality
import com.example.basekotlin.data.optimizer.OptimizerResolution
import com.example.basekotlin.data.optimizer.OptimizerSaveMode
import com.google.gson.Gson
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.io.File

@HiltWorker
class VideoCompressWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val mediaCompressor: MediaCompressor,
    gson: Gson
) : BaseMediaCompressWorker(appContext, workerParams, gson) {

    override val sourceType: String = SOURCE_VIDEO
    override val reportsItemProgress: Boolean = true

    override suspend fun compressItem(
        item: OptimizerItem,
        resolution: OptimizerResolution,
        quality: OptimizerQuality,
        saveMode: OptimizerSaveMode,
        qualityPercent: Int,
        onProgress: (Int) -> Unit
    ): File? = mediaCompressor.compressVideo(
        context = applicationContext,
        item = item,
        resolution = resolution,
        quality = quality,
        mode = saveMode,
        qualityPercent = qualityPercent,
        onProgress = onProgress
    )

    companion object {
        const val UNIQUE_WORK_NAME = "video_compress_unique_work"
        const val WORK_TAG = "video_compress_work"
        const val SOURCE_VIDEO = "video"

        fun enqueue(
            context: Context,
            items: List<OptimizerItem>,
            resolution: OptimizerResolution,
            quality: OptimizerQuality,
            saveMode: OptimizerSaveMode,
            qualityPercent: Int
        ): OneTimeWorkRequest = enqueueWork(
            context = context,
            workerClass = VideoCompressWorker::class.java,
            uniqueWorkName = UNIQUE_WORK_NAME,
            workTag = WORK_TAG,
            sourceType = SOURCE_VIDEO,
            items = items,
            resolution = resolution,
            quality = quality,
            saveMode = saveMode,
            qualityPercent = qualityPercent
        )
    }
}
