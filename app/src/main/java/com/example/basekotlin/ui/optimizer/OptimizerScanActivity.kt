package com.example.basekotlin.ui.main.home

import android.animation.ValueAnimator
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.view.View
import com.example.basekotlin.base.BaseActivity
import androidx.lifecycle.lifecycleScope
import com.bumptech.glide.Glide
import com.example.basekotlin.R
import com.example.basekotlin.data.optimizer.OptimizerItem
import com.example.basekotlin.data.optimizer.OptimizerKind
import com.example.basekotlin.data.optimizer.OptimizerScanner
import com.example.basekotlin.databinding.ActivityFeatureScanBinding
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import com.example.basekotlin.base.tap
import com.example.basekotlin.ui.scan.installScanBack
import com.example.basekotlin.ui.scan.updateScanMotion

internal object OptimizerScanResults {
    var items: List<OptimizerItem> = emptyList()
    var kind: OptimizerKind? = null
}

class OptimizerScanActivity : BaseActivity<ActivityFeatureScanBinding>(ActivityFeatureScanBinding::inflate) {
    private val b get() = binding
    private var animator: ValueAnimator? = null
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val video = intent.getBooleanExtra(OptimizerActivity.EXTRA_VIDEO, false)
        Glide.with(this).load("file:///android_asset/ui/common/bg_main.webp").into(b.ivBg)
        b.tvTitle.setText(if (video) R.string.optimizer_videos else R.string.optimizer_photos)
        Glide.with(this).load(if (video) "file:///android_asset/ui/cleanup/video_scan_sample.jpg"
            else "file:///android_asset/ui/home_clean_finish/sample_photo_mid.jpg").into(b.ivArt)
        installScanBack(b.btnBack) { b.layoutScanning.visibility == View.VISIBLE }
        b.btnViewFiles.isEnabled = false
        b.btnViewFiles.alpha = .5f
        b.btnViewFiles.tap {
            startActivity(Intent(this, OptimizerActivity::class.java).putExtra(OptimizerActivity.EXTRA_VIDEO, video))
            finish()
        }
        b.AroundScan.startScan()
        animator = ValueAnimator.ofFloat(0f, 360f).apply {
            duration = 1800; repeatCount = ValueAnimator.INFINITE
            addUpdateListener {
                val angle = it.animatedValue as Float
                b.AroundScan.sweep = angle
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
            b.AroundScan.finishScan()
            b.AroundScan.sweep = 360f
            b.layoutScanning.visibility = View.GONE
            b.layoutComplete.visibility = View.VISIBLE
            b.layoutFound.visibility = View.VISIBLE
            b.ringDone.sweep = 360f
            b.tvFound.text = getString(R.string.found_files, OptimizerScanResults.items.size)
            b.btnViewFiles.isEnabled = OptimizerScanResults.items.isNotEmpty()
            b.btnViewFiles.alpha = if (b.btnViewFiles.isEnabled) 1f else .5f
        }
    }
    override fun onDestroy() { animator?.cancel(); super.onDestroy() }
}
