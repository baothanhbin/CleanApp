package com.example.basekotlin.ui.main.home

import android.content.Intent
import android.os.Bundle
import android.os.Build
import androidx.activity.result.contract.ActivityResultContracts
import android.text.format.Formatter
import androidx.appcompat.app.AppCompatActivity
import com.bumptech.glide.Glide
import com.example.basekotlin.databinding.ActivityCleanupFinishedBinding
import com.example.basekotlin.permission.StorageAccess

class CleanupFinishedActivity : AppCompatActivity() {
    private lateinit var binding: ActivityCleanupFinishedBinding
    private var pendingMode: String? = null
    private val legacyStorageLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()) {
        if (StorageAccess.hasAccess(this)) pendingMode?.let { open(it) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityCleanupFinishedBinding.inflate(layoutInflater)
        setContentView(binding.root)
        Glide.with(this).load("file:///android_asset/ui/common/bg_main.webp").into(binding.ivBg)
        Glide.with(this).load("file:///android_asset/ui/home_clean_finish/sample_photo_up.jpg").centerCrop().into(binding.ivPhotoUp)
        Glide.with(this).load("file:///android_asset/ui/home_clean_finish/sample_photo_mid.jpg").centerCrop().into(binding.ivPhotoMid)
        Glide.with(this).load("file:///android_asset/ui/home_clean_finish/sample_photo_down.jpg").centerCrop().into(binding.ivPhotoDown)
        val freed = intent.getLongExtra(EXTRA_FREED_BYTES, 0L)
        binding.tvFreed.text = getString(com.example.basekotlin.R.string.port_freed_size, Formatter.formatFileSize(this, freed))
        binding.ringDone.sweep = 360f
        binding.ivCheck.alpha = 0f
        binding.ivCheck.animate().alpha(1f).scaleX(1.12f).scaleY(1.12f).setDuration(650).withEndAction {
            binding.ivCheck.animate().scaleX(1f).scaleY(1f).setDuration(220).start()
        }.start()
        binding.btnBack.setOnClickListener { finish() }
        binding.btnSimilarClean.setOnClickListener { open(FileScanActivity.SIMILAR) }
        binding.rowScreenshots.setOnClickListener { open(FileScanActivity.SCREENSHOT) }
        binding.rowLargeFiles.setOnClickListener { open(FileScanActivity.LARGE) }
    }

    private fun open(mode: String) {
        if (StorageAccess.hasAccess(this)) {
            pendingMode = null
            startActivity(Intent(this, FileScanActivity::class.java).putExtra(FileScanActivity.EXTRA_MODE, mode))
        } else {
            pendingMode = mode
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R)
                startActivity(StorageAccess.settingsIntent(this))
            else legacyStorageLauncher.launch(StorageAccess.legacyPermissions)
        }
    }

    override fun onResume() {
        super.onResume()
        if (StorageAccess.hasAccess(this)) pendingMode?.let { open(it) }
    }

    companion object { const val EXTRA_FREED_BYTES = "EXTRA_FREED_BYTES" }
}
