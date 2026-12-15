package com.example.basekotlin.ui.optimizer

import android.content.Intent
import android.os.Bundle
import android.text.SpannableString
import android.text.Spanned
import android.text.format.Formatter
import android.text.style.ForegroundColorSpan
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.SeekBar
import androidx.activity.OnBackPressedCallback
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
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
import com.example.basekotlin.databinding.ItemOptimizerPreviewThumbBinding
import com.example.basekotlin.ui.files.FeatureResultActivity
import com.example.basekotlin.worker.BaseMediaCompressWorker
import com.example.basekotlin.worker.ImageCompressWorker
import com.example.basekotlin.worker.VideoCompressWorker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

class OptimizerPreviewActivity :
    BaseActivity<ActivityOptimizerPreviewBinding>(ActivityOptimizerPreviewBinding::inflate) {
    private var index = 0
    private var compressing = false
    private var activeWorkId: UUID? = null
    private var estimateJob: Job? = null

    private val activeStrokeColor by lazy { ContextCompat.getColor(this, R.color.orange_normal) }
    private val inactiveStrokeColor = 0x330D0D0D
    private val activeStrokeWidthPx by lazy {
        (1.5f * resources.displayMetrics.density).toInt().coerceAtLeast(1)
    }
    private val inactiveStrokeWidthPx by lazy {
        (1f * resources.displayMetrics.density).toInt().coerceAtLeast(1)
    }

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
        val isVideo = OptimizerSelection.kind == OptimizerKind.VIDEO
        binding.tvTitle.setText(if (isVideo) R.string.optimizer_videos else R.string.optimizer_photos)

        if (OptimizerSelection.items.size <= 1) {
            binding.tvSelected.setText(
                if (isVideo) R.string.selected_video else R.string.selected_photo
            )
            binding.layoutThumbs.visibility = View.GONE
        } else {
            val countStr = OptimizerSelection.items.size.toString()
            val selectedLabel = getString(
                if (isVideo) R.string.selected_videos_count else R.string.selected_photos_count,
                OptimizerSelection.items.size
            )
            binding.tvSelected.text = SpannableString(selectedLabel).apply {
                val start = selectedLabel.lastIndexOf(countStr)
                if (start >= 0) {
                    setSpan(
                        ForegroundColorSpan(
                            ContextCompat.getColor(this@OptimizerPreviewActivity, R.color.orange_normal)
                        ), start, start + countStr.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                    )
                }
            }
            binding.layoutThumbs.visibility = View.VISIBLE
            binding.rcvThumbs.layoutManager =
                LinearLayoutManager(this, RecyclerView.HORIZONTAL, false)
            binding.rcvThumbs.itemAnimator = null
            binding.rcvThumbs.adapter = object : RecyclerView.Adapter<ThumbHolder>() {
                override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = ThumbHolder(
                    ItemOptimizerPreviewThumbBinding.inflate(
                        LayoutInflater.from(parent.context), parent, false
                    )
                )

                override fun getItemCount() = OptimizerSelection.items.size

                override fun onBindViewHolder(
                    holder: ThumbHolder, position: Int, payloads: MutableList<Any>
                ) {
                    if (payloads.isEmpty()) {
                        onBindViewHolder(holder, position)
                        return
                    }
                    bindThumbState(holder, position)
                }

                override fun onBindViewHolder(holder: ThumbHolder, position: Int) {
                    val item = OptimizerSelection.items[position]
                    Glide.with(holder.b.ivThumb).load(item.uri).centerCrop().into(holder.b.ivThumb)
                    bindThumbState(holder, position)
                    holder.b.cardThumb.tap {
                        val pos = holder.bindingAdapterPosition
                        if (!compressing && pos != RecyclerView.NO_POSITION && index != pos) {
                            val old = index
                            index = pos
                            notifyItemChanged(old, PAYLOAD_SELECTED)
                            notifyItemChanged(index, PAYLOAD_SELECTED)
                            scrollThumbToCenter(pos)
                            render()
                        }
                    }
                }

                private fun bindThumbState(holder: ThumbHolder, position: Int) {
                    val isSelected = position == index
                    holder.b.cardThumb.strokeColor =
                        if (isSelected) activeStrokeColor else inactiveStrokeColor
                    holder.b.cardThumb.strokeWidth =
                        if (isSelected) activeStrokeWidthPx else inactiveStrokeWidthPx
                }
            }
        }

        binding.ivBack.tap { if (!compressing) finish() }
        binding.ivPreview.tap {
            if (!compressing) startActivity(
                Intent(this, OptimizerInfoActivity::class.java).putExtra(
                        OptimizerInfoActivity.EXTRA_PATH, OptimizerSelection.items[index].path
                    )
            )
        }
        binding.seekQuality.progress = (OptimizerSelection.qualityPercent - 10).coerceIn(0, 89)
        binding.seekQuality.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
                OptimizerSelection.qualityPercent = progress + 10
                renderEstimate(debounceMs = if (fromUser) 180L else 0L)
            }

            override fun onStartTrackingTouch(seekBar: SeekBar) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar) = Unit
        })
        binding.btnCompress.tap { compress() }
        render()
        observeUniqueWork()
    }

    private fun scrollThumbToCenter(position: Int) {
        binding.rcvThumbs.post {
            val lm = binding.rcvThumbs.layoutManager as? LinearLayoutManager ?: return@post
            val thumbWidthPx = (80 * resources.displayMetrics.density).toInt()
            val offset = (binding.rcvThumbs.width - thumbWidthPx) / 2
            lm.scrollToPositionWithOffset(position, offset.coerceAtLeast(0))
        }
    }

    private fun render() {
        val item = OptimizerSelection.items[index]
        Glide.with(this).load(item.uri).centerCrop().into(binding.ivPreview)
        binding.tvName.text = item.name
        renderEstimate(debounceMs = 0L)
    }

    private fun renderEstimate(debounceMs: Long) {
        if (OptimizerSelection.items.isEmpty()) return
        val item = OptimizerSelection.items[index]
        val percent = OptimizerSelection.qualityPercent
        val percentToken = "$percent%"
        val qualityLabel = getString(R.string.ui_select_quality_percent, percent)
        binding.tvQuality.text = SpannableString(qualityLabel).apply {
            val start = qualityLabel.lastIndexOf(percentToken)
            if (start >= 0) {
                setSpan(
                    ForegroundColorSpan(
                        ContextCompat.getColor(this@OptimizerPreviewActivity, R.color.orange_normal)
                    ), start, start + percentToken.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )
            }
        }
        val origText = Formatter.formatFileSize(this, item.sizeBytes)
        estimateJob?.cancel()
        estimateJob = lifecycleScope.launch {
            if (debounceMs > 0L) delay(debounceMs)
            val bytes = MediaCompressor.estimateBytes(
                item, OptimizerSelection.kind, OptimizerSelection.resolution, percent
            )
            val estText = Formatter.formatFileSize(this@OptimizerPreviewActivity, bytes)
            val arrowText = getString(R.string.ui_size_arrow, origText, estText)
            binding.tvSizeArrow.text = SpannableString(arrowText).apply {
                val start = arrowText.lastIndexOf(estText)
                if (start >= 0) {
                    setSpan(
                        ForegroundColorSpan(
                            ContextCompat.getColor(
                                this@OptimizerPreviewActivity, R.color.orange_normal
                            )
                        ), start, start + estText.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                    )
                }
            }
        }
    }

    private fun observeUniqueWork() {
        WorkManager.getInstance(this).getWorkInfosForUniqueWorkLiveData(uniqueWorkName)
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
                binding.btnCompress.isEnabled = false
                binding.seekQuality.isEnabled = false
                val current = info.progress.getInt(BaseMediaCompressWorker.KEY_CURRENT, 0)
                val total = info.progress.getInt(BaseMediaCompressWorker.KEY_TOTAL, totalFallback)
                val rawItemProgress = info.progress.getInt(
                    BaseMediaCompressWorker.KEY_ITEM_PROGRESS,
                    BaseMediaCompressWorker.ITEM_PROGRESS_UNAVAILABLE
                )
                val displayProgress = when {
                    rawItemProgress in 0..100 -> rawItemProgress
                    OptimizerSelection.kind == OptimizerKind.VIDEO -> 0
                    else -> BaseMediaCompressWorker.ITEM_PROGRESS_UNAVAILABLE
                }
                if (total > 0) {
                    val displayCurrent = if (current > 0) current else 1
                    binding.btnCompress.text =
                        formatCompressingText(displayCurrent, total, displayProgress)
                }
            }

            WorkInfo.State.SUCCEEDED -> {
                if (activeWorkId != info.id) return
                activeWorkId = null
                compressing = false
                val completed = info.outputData.getInt(BaseMediaCompressWorker.KEY_COMPLETED, 0)
                val fallbackTotal = OptimizerSelection.items.sumOf { it.sizeBytes }
                val original = if (completed > 0) {
                    info.outputData.getLong(BaseMediaCompressWorker.KEY_ORIGINAL_BYTES, 0L)
                } else {
                    fallbackTotal
                }
                val compressed = if (completed > 0) {
                    info.outputData.getLong(BaseMediaCompressWorker.KEY_COMPRESSED_BYTES, 0L)
                } else {
                    fallbackTotal
                }
                val source = info.outputData.getString(BaseMediaCompressWorker.KEY_SOURCE)
                    ?: if (OptimizerSelection.kind == OptimizerKind.PHOTO) "photo" else "video"
                startActivity(
                    Intent(this, FeatureResultActivity::class.java).putExtra(
                        FeatureResultActivity.EXTRA_SOURCE,
                        source
                    ).putExtra(FeatureResultActivity.EXTRA_COMPRESS, true).putExtra(
                        FeatureResultActivity.EXTRA_FREED_BYTES,
                        (original - compressed).coerceAtLeast(0L)
                    ).putExtra(FeatureResultActivity.EXTRA_ORIGINAL_BYTES, original)
                        .putExtra(FeatureResultActivity.EXTRA_COMPRESSED_BYTES, compressed)
                )
                finish()
            }

            WorkInfo.State.FAILED, WorkInfo.State.CANCELLED -> {
                if (activeWorkId != info.id) return
                activeWorkId = null
                compressing = false
                binding.btnCompress.isEnabled = true
                binding.seekQuality.isEnabled = true
                binding.btnCompress.setText(R.string.ui_compress)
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
        binding.btnCompress.isEnabled = false
        binding.seekQuality.isEnabled = false
        val initialProgress = if (OptimizerSelection.kind == OptimizerKind.VIDEO) {
            0
        } else {
            BaseMediaCompressWorker.ITEM_PROGRESS_UNAVAILABLE
        }
        binding.btnCompress.text = formatCompressingText(1, items.size, initialProgress)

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

    private fun formatCompressingText(current: Int, total: Int, itemProgress: Int): String {
        return if (itemProgress in 0..100) {
            getString(R.string.compressing_count_percent, current, total, itemProgress)
        } else {
            getString(R.string.compressing_count, current, total)
        }
    }

    override fun onDestroy() {
        estimateJob?.cancel()
        MediaCompressor.clearEstimateCache()
        super.onDestroy()
    }

    private class ThumbHolder(val b: ItemOptimizerPreviewThumbBinding) :
        RecyclerView.ViewHolder(b.root)

    companion object {
        private const val PAYLOAD_SELECTED = "selected"
    }
}

internal object OptimizerSelection {
    var kind = OptimizerKind.PHOTO
    var items: List<OptimizerItem> = emptyList()
    var resolution = OptimizerResolution.FHD
    var quality = OptimizerQuality.BALANCED
    var qualityPercent = 60
    var saveMode = OptimizerSaveMode.COPY
}
