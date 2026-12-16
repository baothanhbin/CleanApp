package com.example.basekotlin.ui.rarely_used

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

class RarelyUsedScanActivity :
    BaseActivity<ActivityScanBinding>(ActivityScanBinding::inflate) {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding.tvTitle.setText(R.string.home_rarely_used)
        binding.ivArt.setAnimation(R.raw.iv_rarely_used_app)
        binding.ivArt.playAnimation()
        installScanBack(binding.ivBack) { binding.layoutScanning.visibility == View.VISIBLE }
        binding.btnViewFiles.setText(R.string.view_apps)
        binding.btnViewFiles.isEnabled = false
        binding.btnViewFiles.tap {
            startActivity(Intent(this, RarelyUsedAppsActivity::class.java))
            finish()
        }
        binding.AroundScan.startScan()
        lifecycleScope.launch {
            RarelyUsedResults.apps = RarelyUsedAppScanner.scan(this@RarelyUsedScanActivity)
            binding.AroundScan.finishScan {
                if (isFinishing || isDestroyed) return@finishScan
                binding.ivArt.cancelAnimation()
                binding.layoutScanning.visibility = View.GONE
                binding.ringDone.setSweepImmediately(360f)
                binding.layoutComplete.visibility = View.VISIBLE
                binding.ivCheck.playAnimation()
                binding.layoutFound.visibility = View.VISIBLE
                val count = RarelyUsedResults.apps.size
                val countText = count.toString()
                val foundText = getString(R.string.found_rarely_used_apps, count)
                binding.tvFound.text = SpannableString(foundText).apply {
                    val start = foundText.indexOf(countText)
                    if (start >= 0) {
                        val end = start + countText.length
                        setSpan(
                            ForegroundColorSpan(
                                ContextCompat.getColor(
                                    this@RarelyUsedScanActivity,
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
                binding.btnViewFiles.isEnabled = RarelyUsedResults.apps.isNotEmpty()
            }
        }
    }

    override fun onDestroy() {
        binding.ivArt.cancelAnimation()
        binding.ivCheck.cancelAnimation()
        super.onDestroy()
    }
}
