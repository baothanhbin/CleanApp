package com.example.basekotlin.ui.main.home

import android.content.Intent
import android.os.Bundle
import android.text.format.Formatter
import com.example.basekotlin.base.BaseActivity
import com.bumptech.glide.Glide
import com.example.basekotlin.data.optimizer.OptimizerKind
import com.example.basekotlin.databinding.ActivityOptimizerInfoBinding
import java.util.Date
import java.text.SimpleDateFormat
import java.util.Locale
import com.example.basekotlin.base.tap

class OptimizerInfoActivity : BaseActivity<ActivityOptimizerInfoBinding>(ActivityOptimizerInfoBinding::inflate) {
    private val b get() = binding
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val item = OptimizerScanResults.items.firstOrNull { it.path == intent.getStringExtra(EXTRA_PATH) }
            ?: return finish()
        Glide.with(this).load("file:///android_asset/ui/common/bg_main.webp").into(b.ivBg)
        Glide.with(this).load(item.uri).fitCenter().into(b.ivPhoto)
        b.tvTitle.setText(if (OptimizerScanResults.kind == OptimizerKind.VIDEO)
            com.example.basekotlin.R.string.port_optimizer_videos else com.example.basekotlin.R.string.port_optimizer_photos)
        b.tvSize.text = getString(com.example.basekotlin.R.string.port_info_size, Formatter.formatFileSize(this, item.sizeBytes))
        b.tvResolution.text = getString(com.example.basekotlin.R.string.port_info_resolution, item.width, item.height)
        val seconds = item.durationMs / 1000
        b.tvDuration.text = getString(com.example.basekotlin.R.string.port_info_duration,
            getString(com.example.basekotlin.R.string.port_duration_clock, seconds / 60, seconds % 60))
        b.tvDuration.visibility = if (OptimizerScanResults.kind == OptimizerKind.VIDEO) android.view.View.VISIBLE else android.view.View.GONE
        b.tvType.text = getString(com.example.basekotlin.R.string.port_info_type,
            item.name.substringAfterLast('.', getString(com.example.basekotlin.R.string.port_file_type)).uppercase())
        b.tvPath.text = getString(com.example.basekotlin.R.string.port_info_path, item.path)
        b.tvPath.setSingleLine(false)
        b.tvPath.ellipsize = null
        b.tvPath.maxLines = 4
        b.tvDate.text = getString(com.example.basekotlin.R.string.port_info_date,
            SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).format(Date(item.added)))
        b.btnBack.tap { finish() }
        b.btnView.tap { startActivity(Intent(this, OptimizerViewerActivity::class.java).putExtra(EXTRA_PATH, item.path)) }
    }
    companion object { const val EXTRA_PATH = "EXTRA_PATH" }
}
