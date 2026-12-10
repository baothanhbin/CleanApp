package com.example.basekotlin.ui.main.home

import android.content.Intent
import android.os.Bundle
import android.text.format.DateFormat
import android.text.format.Formatter
import androidx.appcompat.app.AppCompatActivity
import com.bumptech.glide.Glide
import com.example.basekotlin.data.optimizer.OptimizerKind
import com.example.basekotlin.databinding.ActivityOptimizerInfoBinding
import java.util.Date

class OptimizerInfoActivity : AppCompatActivity() {
    private lateinit var b: ActivityOptimizerInfoBinding
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityOptimizerInfoBinding.inflate(layoutInflater)
        setContentView(b.root)
        val item = OptimizerScanResults.items.firstOrNull { it.path == intent.getStringExtra(EXTRA_PATH) }
            ?: return finish()
        Glide.with(this).load("file:///android_asset/ui/common/bg_main.webp").into(b.ivBg)
        Glide.with(this).load(item.uri).fitCenter().into(b.ivPhoto)
        b.tvTitle.setText(if (OptimizerScanResults.kind == OptimizerKind.VIDEO)
            com.example.basekotlin.R.string.port_optimizer_videos else com.example.basekotlin.R.string.port_optimizer_photos)
        b.tvSize.text = getString(com.example.basekotlin.R.string.port_info_size, Formatter.formatFileSize(this, item.sizeBytes))
        b.tvResolution.text = getString(com.example.basekotlin.R.string.port_info_resolution, item.width, item.height)
        b.tvDuration.text = getString(com.example.basekotlin.R.string.port_info_duration, item.durationMs / 1000)
        b.tvDuration.visibility = if (OptimizerScanResults.kind == OptimizerKind.VIDEO) android.view.View.VISIBLE else android.view.View.GONE
        b.tvType.text = getString(com.example.basekotlin.R.string.port_info_type,
            item.name.substringAfterLast('.', getString(com.example.basekotlin.R.string.port_file_type)).uppercase())
        b.tvPath.text = getString(com.example.basekotlin.R.string.port_info_path, item.path)
        b.tvDate.text = getString(com.example.basekotlin.R.string.port_info_date, DateFormat.getMediumDateFormat(this).format(Date(item.added)))
        b.btnBack.setOnClickListener { finish() }
        b.btnView.setOnClickListener { startActivity(Intent(this, OptimizerViewerActivity::class.java).putExtra(EXTRA_PATH, item.path)) }
    }
    companion object { const val EXTRA_PATH = "EXTRA_PATH" }
}
