package com.example.basekotlin.ui.main.home

import android.content.Intent
import android.os.Bundle
import android.text.format.Formatter
import android.widget.SeekBar
import androidx.activity.OnBackPressedCallback
import androidx.lifecycle.lifecycleScope
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.bumptech.glide.Glide
import com.example.basekotlin.R
import com.example.basekotlin.base.BaseActivity
import com.example.basekotlin.base.tap
import com.example.basekotlin.data.optimizer.MediaCompressor
import com.example.basekotlin.data.optimizer.OptimizerItem
import com.example.basekotlin.data.optimizer.OptimizerKind
import com.example.basekotlin.data.optimizer.OptimizerQuality
import com.example.basekotlin.data.optimizer.OptimizerResolution
import com.example.basekotlin.data.optimizer.OptimizerSaveMode
import com.example.basekotlin.databinding.ActivityOptimizerPreviewBinding
import com.example.basekotlin.worker.BaseMediaCompressWorker
import com.example.basekotlin.worker.ImageCompressWorker
import com.example.basekotlin.worker.VideoCompressWorker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

internal object OptimizerSelection {
    var kind = OptimizerKind.PHOTO
    var items: List<OptimizerItem> = emptyList()
    var resolution = OptimizerResolution.FHD
    var quality = OptimizerQuality.BALANCED
    var qualityPercent = 60
    var saveMode = OptimizerSaveMode.COPY
}

class OptimizerPreviewActivity : BaseActivity<ActivityOptimizerPreviewBinding>(ActivityOptimizerPreviewBinding::inflate) {
    private val b get() = binding
    private var index = 0
    private var compressing = false
    private var activeWorkId: UUID? = null
    private var estimateJob: Job? = null

    private val uniqueWorkName: String
        get() = if (OptimizerSelection.kind == OptimizerKind.PHOTO) {
            ImageCompressWorker.UNIQUE_WORK_NAME
        } else {
            VideoCompressWorker.UNIQUE_WORK_NAME
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (!compressing) finish()
            }
        })
        if (OptimizerSelection.items.isEmpty()) return finish()
        Glide.with(this).load("file:///android_asset/ui/common/bg_main.webp").into(b.ivBg)
        b.tvTitle.setText(if (OptimizerSelection.kind == OptimizerKind.VIDEO)
            R.string.optimizer_videos else R.string.optimizer_photos)
        b.tvSelected.text = getString(R.string.selected_count, OptimizerSelection.items.size)
        b.ivBack.tap { if (!compressing) finish() }
        b.btnPrev.tap { if (!compressing) { index = (index - 1 + OptimizerSelection.items.size) % OptimizerSelection.items.size; render() } }
        b.btnNextItem.tap { if (!compressing) { index = (index + 1) % OptimizerSelection.items.size; render() } }
        b.ivPreview.tap {
            if (!compressing) startActivity(Intent(this, OptimizerInfoActivity::class.java)
                .putExtra(OptimizerInfoActivity.EXTRA_PATH, OptimizerSelection.items[index].path))
        }
        b.seekQuality.progress = (OptimizerSelection.qualityPercent - 10).coerceIn(0, 89)
        b.seekQuality.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
                OptimizerSelection.qualityPercent = progress + 10
                renderEstimate(debounceMs = if (fromUser) 180L else 0L)
            }
            override fun onStartTrackingTouch(seekBar: SeekBar) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar) = Unit
        })
        b.btnCompress.tap { compress() }
        render()
        observeUniqueWork()
    }

    private fun render() {
        val item = OptimizerSelection.items[index]
        Glide.with(this).load(item.uri).fitCenter().into(b.ivPreview)
        b.tvName.text = item.name
        b.tvOriginal.text = getString(R.string.original_size, Formatter.formatFileSize(this, item.sizeBytes))
        b.tvPage.text = getString(R.string.page_count, index + 1, OptimizerSelection.items.size)
        renderEstimate(debounceMs = 0L)
    }

    private fun renderEstimate(debounceMs: Long) {
        if (OptimizerSelection.items.isEmpty()) return
        val item = OptimizerSelection.items[index]
        val percent = OptimizerSelection.qualityPercent
        b.tvQuality.text = getString(R.string.quality_percent, percent)
        estimateJob?.cancel()
        estimateJob = lifecycleScope.launch {
            if (debounceMs > 0L) delay(debounceMs)
            val bytes = MediaCompressor.estimateBytes(
                item,
                OptimizerSelection.kind,
                OptimizerSelection.resolution,
                percent
            )
            b.tvCompressed.text = getString(
                R.string.estimated_size,
                Formatter.formatFileSize(this@OptimizerPreviewActivity, bytes)
            )
        }
    }

    private fun observeUniqueWork() {
        WorkManager.getInstance(this)
            .getWorkInfosForUniqueWorkLiveData(uniqueWorkName)
            .observe(this) { infos ->
                val info = infos?.firstOrNull() ?: return@observe
                handleWorkInfo(info)
            }
    }

    private fun handleWorkInfo(info: WorkInfo) {
        val totalFallback = OptimizerSelection.items.size
        when (info.state) {
            WorkInfo.State.ENQUEUED, WorkInfo.State.RUNNING -> {
                activeWorkId = info.id
                compressing = true
                b.btnCompress.isEnabled = false
                b.seekQuality.isEnabled = false
                val current = info.progress.getInt(BaseMediaCompressWorker.KEY_CURRENT, 0)
                val total = info.progress.getInt(BaseMediaCompressWorker.KEY_TOTAL, totalFallback)
                if (current > 0 && total > 0) {
                    b.btnCompress.text = getString(R.string.compressing_count, current, total)
                } else if (total > 0) {
                    b.btnCompress.text = getString(R.string.compressing_count, 1, total)
                }
            }

            WorkInfo.State.SUCCEEDED -> {
                if (activeWorkId != info.id) return
                activeWorkId = null
                compressing = false
                val completed = info.outputData.getInt(BaseMediaCompressWorker.KEY_COMPLETED, 0)
                val original = info.outputData.getLong(BaseMediaCompressWorker.KEY_ORIGINAL_BYTES, 0L)
                val compressed = info.outputData.getLong(BaseMediaCompressWorker.KEY_COMPRESSED_BYTES, 0L)
                val source = info.outputData.getString(BaseMediaCompressWorker.KEY_SOURCE)
                    ?: if (OptimizerSelection.kind == OptimizerKind.PHOTO) "photo" else "video"
                if (completed > 0) {
                    startActivity(Intent(this, FeatureResultActivity::class.java)
                        .putExtra(FeatureResultActivity.EXTRA_SOURCE, source)
                        .putExtra(FeatureResultActivity.EXTRA_COMPRESS, true)
                        .putExtra(FeatureResultActivity.EXTRA_FREED_BYTES, (original - compressed).coerceAtLeast(0L))
                        .putExtra(FeatureResultActivity.EXTRA_ORIGINAL_BYTES, original)
                        .putExtra(FeatureResultActivity.EXTRA_COMPRESSED_BYTES, compressed))
                    finish()
                } else {
                    b.btnCompress.isEnabled = true
                    b.seekQuality.isEnabled = true
                    b.btnCompress.text = getString(R.string.code_nothing_saved_retry)
                }
            }

            WorkInfo.State.FAILED, WorkInfo.State.CANCELLED -> {
                if (activeWorkId != info.id) return
                activeWorkId = null
                compressing = false
                b.btnCompress.isEnabled = true
                b.seekQuality.isEnabled = true
                b.btnCompress.text = getString(R.string.code_nothing_saved_retry)
            }

            else -> Unit
        }
    }

    private fun compress() {
        if (compressing) return
        val items = OptimizerSelection.items
        if (items.isEmpty()) return
        estimateJob?.cancel()
        compressing = true
        b.btnCompress.isEnabled = false
        b.seekQuality.isEnabled = false
        b.btnCompress.text = getString(R.string.compressing_count, 1, items.size)

        lifecycleScope.launch {
            val request = withContext(Dispatchers.IO) {
                if (OptimizerSelection.kind == OptimizerKind.PHOTO) {
                    ImageCompressWorker.enqueue(
                        context = applicationContext,
                        items = items,
                        resolution = OptimizerSelection.resolution,
                        quality = OptimizerSelection.quality,
                        saveMode = OptimizerSelection.saveMode,
                        qualityPercent = OptimizerSelection.qualityPercent
                    )
                } else {
                    VideoCompressWorker.enqueue(
                        context = applicationContext,
                        items = items,
                        resolution = OptimizerSelection.resolution,
                        quality = OptimizerSelection.quality,
                        saveMode = OptimizerSelection.saveMode,
                        qualityPercent = OptimizerSelection.qualityPercent
                    )
                }
            }
            activeWorkId = request.id
        }
    }
}
