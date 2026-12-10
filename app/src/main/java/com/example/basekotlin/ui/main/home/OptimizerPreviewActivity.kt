package com.example.basekotlin.ui.main.home

import android.content.Intent
import android.os.Bundle
import android.text.format.Formatter
import android.widget.SeekBar
import androidx.appcompat.app.AppCompatActivity
import androidx.activity.OnBackPressedCallback
import androidx.lifecycle.lifecycleScope
import com.bumptech.glide.Glide
import com.example.basekotlin.data.optimizer.MediaCompressor
import com.example.basekotlin.data.optimizer.OptimizerItem
import com.example.basekotlin.data.optimizer.OptimizerKind
import com.example.basekotlin.data.optimizer.OptimizerQuality
import com.example.basekotlin.data.optimizer.OptimizerResolution
import com.example.basekotlin.data.optimizer.OptimizerSaveMode
import com.example.basekotlin.databinding.ActivityOptimizerPreviewBinding
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job

internal object OptimizerSelection {
    var kind = OptimizerKind.PHOTO
    var items: List<OptimizerItem> = emptyList()
    var resolution = OptimizerResolution.FHD
    var quality = OptimizerQuality.BALANCED
    var qualityPercent = 60
    var saveMode = OptimizerSaveMode.COPY
}

class OptimizerPreviewActivity : AppCompatActivity() {
    private lateinit var b: ActivityOptimizerPreviewBinding
    private var index = 0
    private var compressing = false
    private var estimateJob: Job? = null
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityOptimizerPreviewBinding.inflate(layoutInflater)
        setContentView(b.root)
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (!compressing) finish()
            }
        })
        if (OptimizerSelection.items.isEmpty()) return finish()
        Glide.with(this).load("file:///android_asset/ui/common/bg_main.webp").into(b.ivBg)
        b.tvTitle.setText(if (OptimizerSelection.kind == OptimizerKind.VIDEO)
            com.example.basekotlin.R.string.port_optimizer_videos else com.example.basekotlin.R.string.port_optimizer_photos)
        b.tvSelected.text = getString(com.example.basekotlin.R.string.port_selected_count, OptimizerSelection.items.size)
        b.btnBack.setOnClickListener { if (!compressing) finish() }
        b.btnPrev.setOnClickListener { if (!compressing) { index = (index - 1 + OptimizerSelection.items.size) % OptimizerSelection.items.size; render() } }
        b.btnNextItem.setOnClickListener { if (!compressing) { index = (index + 1) % OptimizerSelection.items.size; render() } }
        b.ivPreview.setOnClickListener {
            if (!compressing) startActivity(Intent(this, OptimizerInfoActivity::class.java)
                .putExtra(OptimizerInfoActivity.EXTRA_PATH, OptimizerSelection.items[index].path))
        }
        b.seekQuality.progress = (OptimizerSelection.qualityPercent - 10).coerceIn(0, 89)
        b.seekQuality.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
                OptimizerSelection.qualityPercent = progress + 10
                renderEstimate()
            }
            override fun onStartTrackingTouch(seekBar: SeekBar) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar) = Unit
        })
        b.btnCompress.setOnClickListener { compress() }
        render()
    }
    private fun render() {
        val item = OptimizerSelection.items[index]
        Glide.with(this).load(item.uri).fitCenter().into(b.ivPreview)
        b.tvName.text = item.name
        b.tvOriginal.text = getString(com.example.basekotlin.R.string.port_original_size, Formatter.formatFileSize(this, item.sizeBytes))
        b.tvPage.text = getString(com.example.basekotlin.R.string.port_page_count, index + 1, OptimizerSelection.items.size)
        renderEstimate()
    }
    private fun renderEstimate() {
        if (!::b.isInitialized || OptimizerSelection.items.isEmpty()) return
        val item = OptimizerSelection.items[index]
        val percent = OptimizerSelection.qualityPercent
        b.tvQuality.text = getString(com.example.basekotlin.R.string.port_quality_percent, percent)
        estimateJob?.cancel()
        estimateJob = lifecycleScope.launch {
            val bytes = MediaCompressor.estimateBytes(item, OptimizerSelection.kind,
                OptimizerSelection.resolution, percent)
            b.tvCompressed.text = getString(com.example.basekotlin.R.string.port_estimated_size,
                Formatter.formatFileSize(this@OptimizerPreviewActivity, bytes))
        }
    }
    private fun compress() {
        if (compressing) return
        estimateJob?.cancel()
        compressing = true
        b.btnCompress.isEnabled = false
        b.seekQuality.isEnabled = false
        lifecycleScope.launch {
            var completed = 0
            var original = 0L
            var compressed = 0L
            val items = OptimizerSelection.items
            for ((i, item) in items.withIndex()) {
                b.btnCompress.text = getString(com.example.basekotlin.R.string.port_compressing_count, i + 1, items.size)
                val output = runCatching {
                    if (OptimizerSelection.kind == OptimizerKind.PHOTO)
                        MediaCompressor.compressPhoto(this@OptimizerPreviewActivity, item,
                            OptimizerSelection.resolution, OptimizerSelection.quality,
                            OptimizerSelection.saveMode, OptimizerSelection.qualityPercent)
                    else MediaCompressor.compressVideo(this@OptimizerPreviewActivity, item,
                        OptimizerSelection.resolution, OptimizerSelection.quality,
                        OptimizerSelection.saveMode, OptimizerSelection.qualityPercent)
                }.getOrNull()
                if (output != null) {
                    completed++
                    original += item.sizeBytes
                    compressed += output.length()
                }
            }
            compressing = false
            if (completed > 0) {
                startActivity(Intent(this@OptimizerPreviewActivity, FeatureResultActivity::class.java)
                    .putExtra(FeatureResultActivity.EXTRA_SOURCE, if (OptimizerSelection.kind == OptimizerKind.PHOTO) "photo" else "video")
                    .putExtra(FeatureResultActivity.EXTRA_COMPRESS, true)
                    .putExtra(FeatureResultActivity.EXTRA_FREED_BYTES, original - compressed)
                    .putExtra(FeatureResultActivity.EXTRA_ORIGINAL_BYTES, original)
                    .putExtra(FeatureResultActivity.EXTRA_COMPRESSED_BYTES, compressed))
                finish()
            } else {
                b.btnCompress.isEnabled = true
                b.seekQuality.isEnabled = true
                b.btnCompress.text = getString(com.example.basekotlin.R.string.port_code_nothing_saved_retry)
            }
        }
    }
}
