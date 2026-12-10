package com.example.basekotlin.ui.main.home

import android.animation.ValueAnimator
import android.app.AppOpsManager
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.view.View
import android.os.Process
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.bumptech.glide.Glide
import com.example.basekotlin.R
import com.example.basekotlin.data.apps.RarelyUsedApp
import com.example.basekotlin.data.apps.RarelyUsedAppScanner
import com.example.basekotlin.databinding.ActivityFeatureScanBinding
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay

object RarelyUsedResults { var apps: List<RarelyUsedApp> = emptyList() }

class RarelyUsedScanActivity : AppCompatActivity() {
    private lateinit var binding: ActivityFeatureScanBinding
    private var animator: ValueAnimator? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityFeatureScanBinding.inflate(layoutInflater)
        setContentView(binding.root)
        Glide.with(this).load("file:///android_asset/ui/common/bg_main.webp").into(binding.ivBg)
        binding.tvTitle.setText(R.string.port_home_rarely_used)
        Glide.with(this).load("file:///android_asset/ui/cleanup/scan_phone.webp").into(binding.ivArt)
        installScanBack(binding.btnBack) { binding.layoutScanning.visibility == View.VISIBLE }
        binding.btnViewFiles.setText(R.string.port_view_apps)
        binding.btnViewFiles.isEnabled = false
        binding.btnViewFiles.alpha = .5f
        binding.btnViewFiles.setOnClickListener {
            startActivity(Intent(this, RarelyUsedAppsActivity::class.java))
            finish()
        }
        animator = ValueAnimator.ofFloat(0f, 360f).apply {
            duration = 1800
            repeatCount = ValueAnimator.INFINITE
            addUpdateListener {
                val angle = it.animatedValue as Float
                binding.ringScan.sweep = angle
                binding.ivArt.updateScanMotion(angle)
            }
            start()
        }
        lifecycleScope.launch {
            val startedAt = SystemClock.elapsedRealtime()
            RarelyUsedResults.apps = RarelyUsedAppScanner.scan(this@RarelyUsedScanActivity)
            delay((4500L - (SystemClock.elapsedRealtime() - startedAt)).coerceAtLeast(0L))
            animator?.cancel()
            binding.ringScan.sweep = 360f
            binding.layoutScanning.visibility = View.GONE
            binding.layoutComplete.visibility = View.VISIBLE
            binding.layoutFound.visibility = View.VISIBLE
            binding.ringDone.sweep = 360f
            binding.tvFound.text = getString(R.string.port_found_apps, RarelyUsedResults.apps.size)
            binding.btnViewFiles.isEnabled = RarelyUsedResults.apps.isNotEmpty()
            binding.btnViewFiles.alpha = if (binding.btnViewFiles.isEnabled) 1f else .5f
        }
    }

    override fun onDestroy() { animator?.cancel(); super.onDestroy() }
}
