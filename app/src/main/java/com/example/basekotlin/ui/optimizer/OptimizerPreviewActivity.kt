package com.example.basekotlin.ui.main.home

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

class OptimizerPreviewActivity :
    BaseActivity<ActivityOptimizerPreviewBinding>(ActivityOptimizerPreviewBinding::inflate) {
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
        val isVideo = OptimizerSelection.kind == OptimizerKind.VIDEO
        b.tvTitle.setText(if (isVideo) R.string.optimizer_videos else R.string.optimizer_photos)

        val countStr = OptimizerSelection.items.size.toString()
        val selectedLabel = getString(
            if (isVideo) R.string.selected_videos_count else R.string.selected_photos_count,
            OptimizerSelection.items.size
        )
        b.tvSelected.text = SpannableString(selectedLabel).apply {
            val start = selectedLabel.lastIndexOf(countStr)
            if (start >= 0) {
                setSpan(
                    ForegroundColorSpan(
                        ContextCompat.getColor(this@OptimizerPreviewActivity, R.color.orange_normal)
                    ),
                    start,
                    start + countStr.length,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )
            }
        }

        b.rcvThumbs.layoutManager = LinearLayoutManager(this, RecyclerView.HORIZONTAL, false)
        b.rcvThumbs.itemAnimator = null
        b.rcvThumbs.adapter = object : RecyclerView.Adapter<ThumbHolder>() {
            override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = ThumbHolder(
                ItemOptimizerPreviewThumbBinding.inflate(
                    LayoutInflater.from(parent.context),
                    parent,
                    false
                )
            )

            override fun getItemCount() = OptimizerSelection.items.size

            override fun onBindViewHolder(holder: ThumbHolder, position: Int, payloads: MutableList<Any>) {
                if (payloads.isEmpty()) {
                    onBindViewHolder(holder, position)
                    return
                }
                holder.b.root.alpha = if (position == index) 1f else 0.72f
            }

            override fun onBindViewHolder(holder: ThumbHolder, position: Int) {
                val item = OptimizerSelection.items[position]
                Glide.with(holder.b.ivThumb).load(item.uri).centerCrop().into(holder.b.ivThumb)
                holder.b.ivCheck.visibility = View.GONE
                holder.b.root.alpha = if (position == index) 1f else 0.72f
                holder.b.ivThumb.tap {
                    val pos = holder.bindingAdapterPosition
                    if (!compressing && pos != RecyclerView.NO_POSITION && index != pos) {
                        val old = index
                        index = pos
                        notifyItemChanged(old, PAYLOAD_SELECTED)
                        notifyItemChanged(index, PAYLOAD_SELECTED)
                        render()
                    }
                }
            }
        }

        b.ivBack.tap { if (!compressing) finish() }
        b.ivPreview.tap {
            if (!compressing) startActivity(
                Intent(this, OptimizerInfoActivity::class.java)
                    .putExtra(OptimizerInfoActivity.EXTRA_PATH, OptimizerSelection.items[index].path)
            )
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
        Glide.with(this).load(item.uri).centerCrop().into(b.ivPreview)
        b.tvName.text = item.name
        renderEstimate(debounceMs = 0L)
    }

    private fun renderEstimate(debounceMs: Long) {
        if (OptimizerSelection.items.isEmpty()) return
        val item = OptimizerSelection.items[index]
        val percent = OptimizerSelection.qualityPercent
        val percentToken = "$percent%"
        val qualityLabel = getString(R.string.ui_select_quality_percent, percent)
        b.tvQuality.text = SpannableString(qualityLabel).apply {
            val start = qualityLabel.lastIndexOf(percentToken)
            if (start >= 0) {
                setSpan(
                    ForegroundColorSpan(
                        ContextCompat.getColor(this@OptimizerPreviewActivity, R.color.orange_normal)
                    ),
                    start,
                    start + percentToken.length,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )
            }
        }
        val origText = Formatter.formatFileSize(this, item.sizeBytes)
        estimateJob?.cancel()
        estimateJob = lifecycleScope.launch {
            if (debounceMs > 0L) delay(debounceMs)
            val bytes = MediaCompressor.estimateBytes(
                item,
                OptimizerSelection.kind,
                OptimizerSelection.resolution,
                percent
            )
            val estText = Formatter.formatFileSize(this@OptimizerPreviewActivity, bytes)
            val arrowText = getString(R.string.ui_size_arrow, origText, estText)
            b.tvSizeArrow.text = SpannableString(arrowText).apply {
                val start = arrowText.lastIndexOf(estText)
                if (start >= 0) {
                    setSpan(
                        ForegroundColorSpan(
                            ContextCompat.getColor(
                                this@OptimizerPreviewActivity,
                                R.color.orange_normal
                            )
                        ),
                        start,
                        start + estText.length,
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                    )
                }
            }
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
                val original =
                    info.outputData.getLong(BaseMediaCompressWorker.KEY_ORIGINAL_BYTES, 0L)
                val compressed =
                    info.outputData.getLong(BaseMediaCompressWorker.KEY_COMPRESSED_BYTES, 0L)
                val source = info.outputData.getString(BaseMediaCompressWorker.KEY_SOURCE)
                    ?: if (OptimizerSelection.kind == OptimizerKind.PHOTO) "photo" else "video"
                if (completed > 0) {
                    startActivity(
                        Intent(this, FeatureResultActivity::class.java)
                            .putExtra(FeatureResultActivity.EXTRA_SOURCE, source)
                            .putExtra(FeatureResultActivity.EXTRA_COMPRESS, true)
                            .putExtra(
                                FeatureResultActivity.EXTRA_FREED_BYTES,
                                (original - compressed).coerceAtLeast(0L)
                            )
                            .putExtra(FeatureResultActivity.EXTRA_ORIGINAL_BYTES, original)
                            .putExtra(FeatureResultActivity.EXTRA_COMPRESSED_BYTES, compressed)
                    )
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
