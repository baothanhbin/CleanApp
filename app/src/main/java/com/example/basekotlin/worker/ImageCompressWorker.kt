package com.example.basekotlin.worker

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.OneTimeWorkRequest
import androidx.work.WorkerParameters
import com.example.basekotlin.R
import com.example.basekotlin.data.optimizer.MediaCompressor
import com.example.basekotlin.data.optimizer.OptimizerItem
import com.example.basekotlin.data.optimizer.OptimizerQuality
import com.example.basekotlin.data.optimizer.OptimizerResolution
import com.example.basekotlin.data.optimizer.OptimizerSaveMode
import com.example.basekotlin.util.DevicePerformance
import com.google.gson.Gson
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.io.File

@HiltWorker
class ImageCompressWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val mediaCompressor: MediaCompressor,
    gson: Gson
) : BaseMediaCompressWorker(appContext, workerParams, gson) {

    override val sourceType: String = SOURCE_PHOTO
    override val notificationId: Int = NOTIFICATION_ID
    override val notificationTitleRes: Int = R.string.optimizer_photos
    override val maxConcurrency: Int
        get() = DevicePerformance.photoCompressConcurrency(applicationContext)

    override suspend fun compressItem(
        item: OptimizerItem,
        resolution: OptimizerResolution,
        quality: OptimizerQuality,
        saveMode: OptimizerSaveMode,
        qualityPercent: Int
    ): File? = mediaCompressor.compressPhoto(
        context = applicationContext,
        item = item,
        resolution = resolution,
        quality = quality,
        mode = saveMode,
        qualityPercent = qualityPercent
    )

    companion object {
        const val UNIQUE_WORK_NAME = "image_compress_unique_work"
        const val WORK_TAG = "image_compress_work"
        const val SOURCE_PHOTO = "photo"
        private const val NOTIFICATION_ID = 4092

        fun enqueue(
            context: Context,
            items: List<OptimizerItem>,
            resolution: OptimizerResolution,
            quality: OptimizerQuality,
            saveMode: OptimizerSaveMode,
            qualityPercent: Int
        ): OneTimeWorkRequest = enqueueWork(
            context = context,
            workerClass = ImageCompressWorker::class.java,
            uniqueWorkName = UNIQUE_WORK_NAME,
            workTag = WORK_TAG,
            sourceType = SOURCE_PHOTO,
            items = items,
            resolution = resolution,
            quality = quality,
            saveMode = saveMode,
            qualityPercent = qualityPercent
        )
    }
}
