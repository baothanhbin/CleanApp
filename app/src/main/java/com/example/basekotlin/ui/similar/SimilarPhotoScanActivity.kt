package com.example.basekotlin.ui.similar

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
import com.example.basekotlin.databinding.ActivityScanBinding
import com.example.basekotlin.ui.scan.installScanBack
import kotlinx.coroutines.launch

class SimilarPhotoScanActivity :
    BaseActivity<ActivityScanBinding>(ActivityScanBinding::inflate) {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding.tvTitle.setText(R.string.similar_photos)
        binding.ivArt.setAnimation(R.raw.iv_cleanup_finished)
        binding.ivArt.playAnimation()
        installScanBack(binding.ivBack) { binding.layoutScanning.visibility == View.VISIBLE }
        binding.btnViewFiles.isEnabled = false
        binding.btnViewFiles.tap {
            startActivity(Intent(this, SimilarPhotosActivity::class.java))
            finish()
        }
        binding.AroundScan.startScan()
        lifecycleScope.launch {
            val count = SimilarPhotoScanner.scan(this@SimilarPhotoScanActivity).size
            binding.AroundScan.finishScan {
                if (isFinishing || isDestroyed) return@finishScan
                binding.ivArt.cancelAnimation()
                binding.layoutScanning.visibility = View.GONE
                binding.ringDone.setSweepImmediately(360f)
                binding.layoutComplete.visibility = View.VISIBLE
                binding.ivCheck.playAnimation()
                binding.layoutFound.visibility = View.VISIBLE
                val countText = count.toString()
                val foundText = getString(R.string.found_similar_photo_files, count)
                binding.tvFound.text = SpannableString(foundText).apply {
                    val start = foundText.indexOf(countText)
                    if (start >= 0) {
                        val end = start + countText.length
                        setSpan(
                            ForegroundColorSpan(
                                ContextCompat.getColor(
                                    this@SimilarPhotoScanActivity,
                                    R.color.orange_normal
                                )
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
}
