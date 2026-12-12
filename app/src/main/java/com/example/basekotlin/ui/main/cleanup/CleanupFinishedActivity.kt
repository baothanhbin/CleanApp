package com.example.basekotlin.ui.main.cleanup

import android.content.Intent
import android.os.Bundle
import com.example.basekotlin.base.BaseActivity
import com.bumptech.glide.Glide
import com.example.basekotlin.databinding.ActivityCleanupFinishedBinding
import com.example.basekotlin.dialog.permission.FeaturePermissionGate
import com.example.basekotlin.base.tap
import com.example.basekotlin.ui.files.FileScanActivity

class CleanupFinishedActivity :
    BaseActivity<ActivityCleanupFinishedBinding>(ActivityCleanupFinishedBinding::inflate) {

    private val permissionGate = FeaturePermissionGate(this)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Glide.with(this).load("file:///android_asset/ui/common/bg_main.webp").into(binding.ivBg)
        Glide.with(this).load("file:///android_asset/ui/home_clean_finish/sample_photo_up.jpg")
            .centerCrop().into(binding.ivPhotoUp)
        Glide.with(this).load("file:///android_asset/ui/home_clean_finish/sample_photo_mid.jpg")
            .centerCrop().into(binding.ivPhotoMid)
        Glide.with(this).load("file:///android_asset/ui/home_clean_finish/sample_photo_down.jpg")
            .centerCrop().into(binding.ivPhotoDown)
        val freed = intent.getLongExtra(EXTRA_FREED_BYTES, 0L)
        binding.ringDone.sweep = 360f
        binding.ivBack.tap { finish() }
        binding.btnSimilarClean.tap { open(FileScanActivity.SIMILAR) }
        binding.rowScreenshots.tap { open(FileScanActivity.SCREENSHOT) }
        binding.rowLargeFiles.tap { open(FileScanActivity.LARGE) }
    }

    private fun open(mode: String) {
        permissionGate.runWithAccess {
            startActivity(
                Intent(
                    this, FileScanActivity::class.java
                ).putExtra(FileScanActivity.EXTRA_MODE, mode)
            )
        }
    }

    override fun onResume() {
        super.onResume()
        permissionGate.refresh()
    }

    companion object {
        const val EXTRA_FREED_BYTES = "EXTRA_FREED_BYTES"
    }
}
