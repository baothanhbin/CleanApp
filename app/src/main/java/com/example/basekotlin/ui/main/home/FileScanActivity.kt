package com.example.basekotlin.ui.main.home

import android.animation.ValueAnimator
import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.bumptech.glide.Glide
import com.example.basekotlin.R
import com.example.basekotlin.data.files.StorageFiles
import com.example.basekotlin.data.similar.ImageCleanupScanner
import com.example.basekotlin.databinding.ActivityFeatureScanBinding
import kotlinx.coroutines.launch

class FileScanActivity : AppCompatActivity() {
    private lateinit var binding: ActivityFeatureScanBinding
    private var animator: ValueAnimator? = null
    private var mode = LARGE

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityFeatureScanBinding.inflate(layoutInflater)
        setContentView(binding.root)
        mode = intent.getStringExtra(EXTRA_MODE) ?: LARGE
        Glide.with(this).load("file:///android_asset/ui/common/bg_main.webp").into(binding.ivBg)
        binding.tvTitle.setText(when (mode) {
            DUPLICATE -> R.string.port_duplicate_files
            SIMILAR -> R.string.port_similar_photos
            SCREENSHOT -> R.string.port_screenshots
            else -> R.string.port_large_files
        })
        binding.ivArt.setImageResource(when (mode) {
            DUPLICATE -> R.drawable.ic_home_duplicate
            SIMILAR -> R.drawable.ic_cleanup_similar
            SCREENSHOT -> R.drawable.ic_cleanup_screenshot
            else -> R.drawable.ic_home_large_files
        })
        binding.btnBack.setOnClickListener { finish() }
        binding.btnViewFiles.isEnabled = false
        binding.btnViewFiles.alpha = .5f
        binding.btnViewFiles.setOnClickListener {
            startActivity(Intent(this, if (mode == SIMILAR || mode == SCREENSHOT) SimilarPhotosActivity::class.java else FeatureFilesActivity::class.java)
                .putExtra(EXTRA_MODE, mode))
        }
        animator = ValueAnimator.ofFloat(0f, 360f).apply {
            duration = 1800
            repeatCount = ValueAnimator.INFINITE
            addUpdateListener { binding.ringScan.sweep = it.animatedValue as Float }
            start()
        }
        lifecycleScope.launch {
            val count = when (mode) {
                DUPLICATE -> StorageFiles.duplicateGroups().sumOf { it.size }
                SIMILAR -> ImageCleanupScanner.similar(this@FileScanActivity).size
                SCREENSHOT -> ImageCleanupScanner.screenshots(this@FileScanActivity).size
                else -> StorageFiles.largeFiles().size
            }
            animator?.cancel()
            binding.ringScan.sweep = 360f
            binding.layoutScanning.visibility = View.GONE
            binding.layoutComplete.visibility = View.VISIBLE
            binding.layoutFound.visibility = View.VISIBLE
            binding.ringDone.sweep = 360f
            binding.tvFound.text = getString(R.string.port_found_files, count)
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
