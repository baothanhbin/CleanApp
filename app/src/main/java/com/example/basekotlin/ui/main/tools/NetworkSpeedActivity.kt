package com.example.basekotlin.ui.main.tools

import android.os.Bundle
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.bumptech.glide.Glide
import com.example.basekotlin.R
import com.example.basekotlin.data.tools.SpeedTester
import com.example.basekotlin.databinding.ActivityNetworkSpeedBinding
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.util.Locale

class NetworkSpeedActivity : AppCompatActivity() {
    private lateinit var binding: ActivityNetworkSpeedBinding
    private var testJob: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityNetworkSpeedBinding.inflate(layoutInflater)
        setContentView(binding.root)
        Glide.with(this).load("file:///android_asset/ui/common/bg_main.webp").into(binding.ivBg)
        binding.btnBack.setOnClickListener { finish() }
        binding.btnRetry.setOnClickListener { startTest() }
        binding.rowPreparing.tvLabel.text = getString(com.example.basekotlin.R.string.port_code_preparing)
        binding.rowDownload.tvLabel.text = getString(com.example.basekotlin.R.string.port_code_download_upload)
        binding.rowResult.tvLabel.text = getString(com.example.basekotlin.R.string.port_code_result)
        binding.valueDownload.tvLabel.text = getString(com.example.basekotlin.R.string.port_code_download)
        binding.valuePing.tvLabel.text = getString(com.example.basekotlin.R.string.port_code_ping)
        binding.valueUpload.tvLabel.text = getString(com.example.basekotlin.R.string.port_code_upload)
        binding.ivNeedle.post { binding.ivNeedle.pivotY = binding.ivNeedle.height.toFloat() }
        startTest()
    }

    private fun startTest() {
        testJob?.cancel()
        binding.tvStep.setText(R.string.port_speed_preparing)
        binding.tvDownload.text = ""
        binding.tvPing.text = ""
        binding.tvUpload.text = ""
        binding.btnRetry.isEnabled = false
        binding.layoutResults.visibility = View.GONE
        binding.rowPreparing.ivState.setImageResource(R.drawable.ic_tools_hourglass)
        binding.rowDownload.ivState.setImageDrawable(null)
        binding.rowResult.ivState.setImageDrawable(null)
        testJob = lifecycleScope.launch {
            val result = SpeedTester.test { step ->
                binding.tvStep.setText(when (step) {
                    1 -> R.string.port_speed_downloading
                    2 -> R.string.port_speed_uploading
                    else -> R.string.port_speed_preparing
                })
                if (step == 1) {
                    binding.rowPreparing.ivState.setImageResource(R.drawable.ic_tools_beenhere_success)
                    binding.rowDownload.ivState.setImageResource(R.drawable.ic_tools_hourglass)
                }
                if (step == 2) binding.rowDownload.ivState.setImageResource(R.drawable.ic_tools_hourglass)
            }
            binding.tvStep.setText(R.string.port_speed_result)
            binding.rowDownload.ivState.setImageResource(R.drawable.ic_tools_beenhere_success)
            binding.rowResult.ivState.setImageResource(R.drawable.ic_tools_beenhere_success)
            binding.tvSpeed.text = result.downloadMbps?.let { String.format(Locale.US, "%.1f", it) } ?: "--"
            binding.tvDownload.text = getString(R.string.port_speed_download, result.downloadMbps?.let { String.format(Locale.US, "%.1f", it) } ?: "--")
            binding.tvPing.text = getString(R.string.port_speed_ping, result.pingMs?.toString() ?: "--")
            binding.tvUpload.text = getString(R.string.port_speed_upload, result.uploadMbps?.let { String.format(Locale.US, "%.1f", it) } ?: "--")
            binding.valueDownload.tvValue.text = result.downloadMbps?.let { String.format(Locale.US, "%.1f Mbps", it) } ?: "--"
            binding.valuePing.tvValue.text = result.pingMs?.let { "$it ms" } ?: "--"
            binding.valueUpload.tvValue.text = result.uploadMbps?.let { String.format(Locale.US, "%.1f Mbps", it) } ?: "--"
            binding.layoutResults.visibility = View.VISIBLE
            binding.ivNeedle.animate().rotation(result.downloadMbps?.let { ((it.coerceAtMost(100.0) / 100.0) * 180 - 90).toFloat() } ?: -90f)
                .setDuration(700).start()
            binding.btnRetry.isEnabled = true
        }
    }

    override fun onDestroy() { testJob?.cancel(); super.onDestroy() }
}
