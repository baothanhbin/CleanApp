package com.example.basekotlin.ui.main.home

import android.animation.ValueAnimator
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.bumptech.glide.Glide
import com.example.basekotlin.R
import com.example.basekotlin.data.optimizer.OptimizerItem
import com.example.basekotlin.data.optimizer.OptimizerKind
import com.example.basekotlin.data.optimizer.OptimizerScanner
import com.example.basekotlin.databinding.ActivityFeatureScanBinding
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay

internal object OptimizerScanResults {
    var items: List<OptimizerItem> = emptyList()
    var kind: OptimizerKind? = null
}

class OptimizerScanActivity : AppCompatActivity() {
    private lateinit var b: ActivityFeatureScanBinding
    private var animator: ValueAnimator? = null
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityFeatureScanBinding.inflate(layoutInflater)
        setContentView(b.root)
        val video = intent.getBooleanExtra(OptimizerActivity.EXTRA_VIDEO, false)
        Glide.with(this).load("file:///android_asset/ui/common/bg_main.webp").into(b.ivBg)
        b.tvTitle.setText(if (video) R.string.port_optimizer_videos else R.string.port_optimizer_photos)
        Glide.with(this).load(if (video) "file:///android_asset/ui/cleanup/video_scan_sample.jpg"
            else "file:///android_asset/ui/home_clean_finish/sample_photo_mid.jpg").into(b.ivArt)
        installScanBack(b.btnBack) { b.layoutScanning.visibility == View.VISIBLE }
        b.btnViewFiles.isEnabled = false
        b.btnViewFiles.alpha = .5f
        b.btnViewFiles.setOnClickListener {
            startActivity(Intent(this, OptimizerActivity::class.java).putExtra(OptimizerActivity.EXTRA_VIDEO, video))
            finish()
        }
        animator = ValueAnimator.ofFloat(0f, 360f).apply {
            duration = 1800; repeatCount = ValueAnimator.INFINITE
            addUpdateListener {
                val angle = it.animatedValue as Float
                b.ringScan.sweep = angle
                b.ivArt.updateScanMotion(angle)
            }; start()
        }
        lifecycleScope.launch {
            val startedAt = SystemClock.elapsedRealtime()
            OptimizerScanResults.items = OptimizerScanner.scan(this@OptimizerScanActivity,
                if (video) OptimizerKind.VIDEO else OptimizerKind.PHOTO)
            OptimizerScanResults.kind = if (video) OptimizerKind.VIDEO else OptimizerKind.PHOTO
            delay((2000L - (SystemClock.elapsedRealtime() - startedAt)).coerceAtLeast(0L))
            animator?.cancel()
            b.ringScan.sweep = 360f
            b.layoutScanning.visibility = View.GONE
            b.layoutComplete.visibility = View.VISIBLE
            b.layoutFound.visibility = View.VISIBLE
            b.ringDone.sweep = 360f
            b.tvFound.text = getString(R.string.port_found_files, OptimizerScanResults.items.size)
            b.btnViewFiles.isEnabled = OptimizerScanResults.items.isNotEmpty()
            b.btnViewFiles.alpha = if (b.btnViewFiles.isEnabled) 1f else .5f
        }
    }
    override fun onDestroy() { animator?.cancel(); super.onDestroy() }
}
