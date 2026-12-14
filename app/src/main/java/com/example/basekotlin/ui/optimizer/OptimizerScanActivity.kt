package com.example.basekotlin.ui.optimizer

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
import com.example.basekotlin.base.BaseActivity
import androidx.lifecycle.lifecycleScope
import com.bumptech.glide.Glide
import com.example.basekotlin.R
import com.example.basekotlin.data.optimizer.OptimizerItem
import com.example.basekotlin.data.optimizer.OptimizerKind
import com.example.basekotlin.data.optimizer.OptimizerScanner
import com.example.basekotlin.databinding.ActivityScanBinding
import kotlinx.coroutines.launch
import com.example.basekotlin.base.tap
import com.example.basekotlin.ui.scan.installScanBack


class OptimizerScanActivity : BaseActivity<ActivityScanBinding>(ActivityScanBinding::inflate) {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val video = intent.getBooleanExtra(OptimizerActivity.EXTRA_VIDEO, false)
        binding.tvTitle.setText(if (video) R.string.optimizer_videos else R.string.optimizer_photos)
        binding.ivArt.setAnimation(if (video) R.raw.iv_scan_video else R.raw.iv_cleanup_finished)
        binding.ivArt.playAnimation()
        installScanBack(binding.ivBack) { binding.layoutScanning.visibility == View.VISIBLE }
        binding.btnViewFiles.isEnabled = false
        binding.btnViewFiles.tap {
            startActivity(
                Intent(
                    this, OptimizerActivity::class.java
                ).putExtra(OptimizerActivity.EXTRA_VIDEO, video)
            )
            finish()
        }
        binding.AroundScan.startScan()
        lifecycleScope.launch {
            OptimizerScanResults.items = OptimizerScanner.scan(
                this@OptimizerScanActivity, if (video) OptimizerKind.VIDEO else OptimizerKind.PHOTO
            )
            OptimizerScanResults.kind = if (video) OptimizerKind.VIDEO else OptimizerKind.PHOTO
            binding.AroundScan.finishScan {
                if (isFinishing || isDestroyed) return@finishScan
                binding.ivArt.cancelAnimation()
                binding.layoutScanning.visibility = View.GONE
                binding.ringDone.setSweepImmediately(360f)
                binding.layoutComplete.visibility = View.VISIBLE
                binding.ivCheck.playAnimation()
                binding.layoutFound.visibility = View.VISIBLE
                val count = OptimizerScanResults.items.size
                val countText = count.toString()
                val foundText = getString(
                    if (video) R.string.found_video_files else R.string.found_photo_files,
                    count
                )
                binding.tvFound.text = SpannableString(foundText).apply {
                    val start = foundText.indexOf(countText)
                    if (start >= 0) {
                        val end = start + countText.length
                        setSpan(
                            ForegroundColorSpan(
                                ContextCompat.getColor(this@OptimizerScanActivity, R.color.orange_normal)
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
                binding.btnViewFiles.isEnabled = OptimizerScanResults.items.isNotEmpty()
            }
        }
    }

    override fun onDestroy() {
        binding.ivArt.cancelAnimation()
        binding.ivCheck.cancelAnimation()
        super.onDestroy()
    }
}

internal object OptimizerScanResults {
    var items: List<OptimizerItem> = emptyList()
    var kind: OptimizerKind? = null
}
