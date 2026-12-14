package com.example.basekotlin.ui.main.home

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
import com.example.basekotlin.ui.optimizer.OptimizerScanResults
import com.example.basekotlin.ui.optimizer.OptimizerViewerActivity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class OptimizerInfoActivity :
    BaseActivity<ActivityOptimizerInfoBinding>(ActivityOptimizerInfoBinding::inflate) {
    private val b get() = binding
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val item = OptimizerScanResults.items.firstOrNull {
            it.path == intent.getStringExtra(EXTRA_PATH)
        } ?: return finish()
        val isVideo = OptimizerScanResults.kind == OptimizerKind.VIDEO
        Glide.with(this).load("file:///android_asset/ui/common/bg_main.webp").into(b.ivBg)
        Glide.with(this).load(item.uri).fitCenter().into(b.ivPhoto)
        b.tvTitle.setText(if (isVideo) R.string.optimizer_videos else R.string.optimizer_photos)
        b.tvResolutionLabel.setText(
            if (isVideo) R.string.ui_video_resolution else R.string.ui_photo_resolution
        )
        b.tvSize.text = Formatter.formatFileSize(this, item.sizeBytes)
        b.tvResolution.text = getString(R.string.ui_resolution_px, item.width, item.height)
        val seconds = item.durationMs / 1000
        b.tvDuration.text = getString(R.string.duration_clock, seconds / 60, seconds % 60)
        b.rowDuration.visibility = if (isVideo) View.VISIBLE else View.GONE
        b.tvType.text =
            item.name.substringAfterLast('.', getString(R.string.file_type)).uppercase()
        b.tvPath.text = item.path
        b.tvPath.setSingleLine(false)
        b.tvPath.ellipsize = null
        b.tvPath.maxLines = 4
        b.tvDate.text = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).format(Date(item.added))
        b.ivBack.tap { finish() }
        b.btnView.tap {
            startActivity(
                Intent(this, OptimizerViewerActivity::class.java).putExtra(EXTRA_PATH, item.path)
            )
        }
    }

    companion object {
        const val EXTRA_PATH = "EXTRA_PATH"
    }
}
