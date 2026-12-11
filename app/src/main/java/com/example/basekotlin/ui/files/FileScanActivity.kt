package com.example.basekotlin.ui.files

import android.animation.ValueAnimator
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.view.View
import com.example.basekotlin.base.BaseActivity
import androidx.lifecycle.lifecycleScope
import com.bumptech.glide.Glide
import com.example.basekotlin.R
import com.example.basekotlin.data.files.StorageFiles
import com.example.basekotlin.data.similar.ImageCleanupScanner
import com.example.basekotlin.databinding.ActivityFeatureScanBinding
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.example.basekotlin.base.tap
import com.example.basekotlin.ui.main.home.FeatureFilesActivity
import com.example.basekotlin.ui.main.home.SimilarPhotosActivity
import com.example.basekotlin.ui.scan.installScanBack
import com.example.basekotlin.ui.scan.updateScanMotion

class FileScanActivity : BaseActivity<ActivityFeatureScanBinding>(ActivityFeatureScanBinding::inflate) {

    private var animator: ValueAnimator? = null
    private var mode = LARGE

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        mode = intent.getStringExtra(EXTRA_MODE) ?: LARGE
        Glide.with(this).load("file:///android_asset/ui/common/bg_main.webp").into(binding.ivBg)
        binding.tvTitle.setText(when (mode) {
            DUPLICATE -> R.string.duplicate_files
            SIMILAR -> R.string.similar_photos
            SCREENSHOT -> R.string.screenshots
            else -> R.string.large_files
        })
        Glide.with(this).load(when (mode) {
            DUPLICATE -> "file:///android_asset/ui/cleanup/scan_files.webp"
            LARGE -> "file:///android_asset/ui/cleanup/scan_folder.webp"
            else -> "file:///android_asset/ui/home_clean_finish/sample_photo_mid.jpg"
        }).into(binding.ivArt)
        installScanBack(binding.btnBack) { binding.layoutScanning.visibility == View.VISIBLE }
        binding.btnViewFiles.isEnabled = false
        binding.btnViewFiles.alpha = .5f
        binding.btnViewFiles.tap {
            startActivity(Intent(this, if (mode == SIMILAR || mode == SCREENSHOT) SimilarPhotosActivity::class.java else FeatureFilesActivity::class.java)
                .putExtra(EXTRA_MODE, mode))
            finish()
        }
        binding.AroundScan.startScan()
        animator = ValueAnimator.ofFloat(0f, 360f).apply {
            duration = 1800
            repeatCount = ValueAnimator.INFINITE
            addUpdateListener {
                val angle = it.animatedValue as Float
                binding.AroundScan.sweep = angle
                binding.ivArt.updateScanMotion(angle)
            }
            start()
        }
        lifecycleScope.launch {
            val startedAt = SystemClock.elapsedRealtime()
            val count = when (mode) {
                DUPLICATE -> StorageFiles.duplicateGroups().sumOf { it.size }
                SIMILAR -> ImageCleanupScanner.similar(this@FileScanActivity).size
                SCREENSHOT -> ImageCleanupScanner.screenshots(this@FileScanActivity).size
                else -> StorageFiles.largeFiles().size
            }
            val minimumMs = when (mode) {
                DUPLICATE -> 4200L
                LARGE -> 3000L
                else -> 2000L
            }
            delay((minimumMs - (SystemClock.elapsedRealtime() - startedAt)).coerceAtLeast(0L))
            animator?.cancel()
            binding.AroundScan.finishScan()
            binding.AroundScan.sweep = 360f
            binding.layoutScanning.visibility = View.GONE
            binding.layoutComplete.visibility = View.VISIBLE
            binding.layoutFound.visibility = View.VISIBLE
            binding.ringDone.sweep = 360f
            binding.tvFound.text = getString(R.string.found_files, count)
            binding.btnViewFiles.isEnabled = count > 0
            binding.btnViewFiles.alpha = if (count > 0) 1f else .5f
        }
    }

    override fun onDestroy() { animator?.cancel(); super.onDestroy() }

    companion object {
        const val EXTRA_MODE = "feature_mode"
        const val LARGE = "large"
        const val DUPLICATE = "duplicate"
        const val SIMILAR = "similar"
        const val SCREENSHOT = "screenshot"
    }
}
