package com.example.basekotlin.ui.optimizer

import android.content.Intent
import android.os.Bundle
import android.text.format.Formatter
import android.view.View
import com.bumptech.glide.Glide
import com.example.basekotlin.R
import com.example.basekotlin.base.BaseActivity
import com.example.basekotlin.base.tap
import com.example.basekotlin.data.optimizer.OptimizerKind
import com.example.basekotlin.databinding.ActivityOptimizerInfoBinding
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class OptimizerInfoActivity :
    BaseActivity<ActivityOptimizerInfoBinding>(ActivityOptimizerInfoBinding::inflate) {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val path = intent.getStringExtra(EXTRA_PATH)
        val fromScan = OptimizerScanResults.items.firstOrNull { it.path == path }
        val item = fromScan ?: OptimizerSelection.items.firstOrNull { it.path == path }
            ?: return finish()
        val isVideo = if (fromScan != null) {
            OptimizerScanResults.kind == OptimizerKind.VIDEO
        } else {
            OptimizerSelection.kind == OptimizerKind.VIDEO
        }
        Glide.with(this).load(item.uri).fitCenter().into(binding.ivPhoto)
        binding.tvTitle.setText(if (isVideo) R.string.optimizer_videos else R.string.optimizer_photos)
        binding.tvResolutionLabel.setText(
            if (isVideo) R.string.ui_video_resolution else R.string.ui_photo_resolution
        )
        binding.tvSize.text = Formatter.formatFileSize(this, item.sizeBytes)
        binding.tvResolution.text = getString(R.string.ui_resolution_px, item.width, item.height)
        val seconds = item.durationMs / 1000
        binding.tvDuration.text = getString(R.string.duration_clock, seconds / 60, seconds % 60)
        binding.rowDuration.visibility = if (isVideo) View.VISIBLE else View.GONE
        binding.tvType.text =
            item.name.substringAfterLast('.', getString(R.string.file_type)).uppercase()
        binding.tvPath.text = item.path
        binding.tvDate.text = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).format(Date(item.added))
        binding.ivBack.tap { finish() }
        binding.btnView.tap {
            startActivity(
                Intent(this, OptimizerViewerActivity::class.java).putExtra(EXTRA_PATH, item.path)
            )
        }
    }

    companion object {
        const val EXTRA_PATH = "EXTRA_PATH"
    }
}
