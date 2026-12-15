package com.example.basekotlin.ui.files

import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.text.SpannableString
import android.text.Spanned
import android.text.style.AbsoluteSizeSpan
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.view.View
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.example.basekotlin.R
import com.example.basekotlin.base.BaseActivity
import com.example.basekotlin.base.tap
import com.example.basekotlin.data.files.StorageFiles
import com.example.basekotlin.data.similar.ImageCleanupScanner
import com.example.basekotlin.databinding.ActivityScanBinding
import com.example.basekotlin.ui.main.home.FeatureFilesActivity
import com.example.basekotlin.ui.scan.installScanBack
import com.example.basekotlin.ui.similar.SimilarPhotosActivity
import kotlinx.coroutines.launch

class FileScanActivity : BaseActivity<ActivityScanBinding>(ActivityScanBinding::inflate) {

    private var mode = LARGE

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        mode = intent.getStringExtra(EXTRA_MODE) ?: LARGE
        binding.tvTitle.setText(
            when (mode) {
                DUPLICATE -> R.string.duplicate_files
                SIMILAR -> R.string.similar_photos
                SCREENSHOT -> R.string.screenshots
                else -> R.string.large_files
            }
        )
        binding.ivArt.setAnimation(
            when (mode) {
                DUPLICATE -> R.raw.iv_duplicate_file
                LARGE -> R.raw.iv_result_folder
                else -> R.raw.iv_cleanup_finished
            }
        )
        binding.ivArt.playAnimation()
        installScanBack(binding.ivBack) { binding.layoutScanning.visibility == View.VISIBLE }
        binding.btnViewFiles.isEnabled = false
        binding.btnViewFiles.tap {
            startActivity(
                Intent(
                    this,
                    if (mode == SIMILAR || mode == SCREENSHOT) SimilarPhotosActivity::class.java
                    else FeatureFilesActivity::class.java
                ).putExtra(EXTRA_MODE, mode)
            )
            finish()
        }
        binding.AroundScan.startScan()
        lifecycleScope.launch {
            val count = when (mode) {
                DUPLICATE -> StorageFiles.duplicateGroups().sumOf { it.size }
                SIMILAR -> ImageCleanupScanner.similar(this@FileScanActivity).size
                SCREENSHOT -> ImageCleanupScanner.screenshots(this@FileScanActivity).size
                else -> StorageFiles.largeFiles().size
            }
            binding.AroundScan.finishScan {
                if (isFinishing || isDestroyed) return@finishScan
                binding.ivArt.cancelAnimation()
                binding.layoutScanning.visibility = View.GONE
                binding.ringDone.setSweepImmediately(360f)
                binding.layoutComplete.visibility = View.VISIBLE
                binding.ivCheck.playAnimation()
                binding.layoutFound.visibility = View.VISIBLE
                val countText = count.toString()
                val foundText = getString(
                    if (mode == SIMILAR || mode == SCREENSHOT) R.string.found_photo_files
                    else R.string.found_files,
                    count
                )
                binding.tvFound.text = SpannableString(foundText).apply {
                    val start = foundText.indexOf(countText)
                    if (start >= 0) {
                        val end = start + countText.length
                        setSpan(
                            ForegroundColorSpan(
                                ContextCompat.getColor(this@FileScanActivity, R.color.orange_normal)
                            ),
                            start,
                            end,
                            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                        )
                        setSpan(
                            StyleSpan(Typeface.BOLD),
                            start,
                            end,
                            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                        )
                        setSpan(
                            AbsoluteSizeSpan(15, true),
                            start,
                            end,
                            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                        )
                    }
                }
                binding.tvFound.contentDescription = foundText
                binding.btnViewFiles.isEnabled = count > 0
            }
        }
    }

    override fun onDestroy() {
        binding.ivArt.cancelAnimation()
        binding.ivCheck.cancelAnimation()
        super.onDestroy()
    }

    companion object {
        const val EXTRA_MODE = "feature_mode"
        const val LARGE = "large"
        const val DUPLICATE = "duplicate"
        const val SIMILAR = "similar"
        const val SCREENSHOT = "screenshot"
    }
}
