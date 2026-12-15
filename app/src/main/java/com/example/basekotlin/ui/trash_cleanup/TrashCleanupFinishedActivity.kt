package com.example.basekotlin.ui.main.cleanup

import android.content.Intent
import android.os.Bundle
import com.example.basekotlin.base.BaseActivity
import com.example.basekotlin.base.tap
import com.example.basekotlin.databinding.ActivityTrashCleanupFinishedBinding
import com.example.basekotlin.dialog.permission.FeaturePermissionGate
import com.example.basekotlin.ui.largefile.LargeFileScanActivity
import com.example.basekotlin.ui.screenshot.ScreenshotCleanerScanActivity
import com.example.basekotlin.ui.similar.SimilarPhotoScanActivity

class TrashCleanupFinishedActivity :
    BaseActivity<ActivityTrashCleanupFinishedBinding>(ActivityTrashCleanupFinishedBinding::inflate) {

    private val permissionGate = FeaturePermissionGate(this)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding.ringDone.sweep = 360f
        binding.ivBack.tap { finish() }
        binding.btnSimilarClean.tap { open(SimilarPhotoScanActivity::class.java) }
        binding.rowScreenshots.tap { open(ScreenshotCleanerScanActivity::class.java) }
        binding.rowLargeFiles.tap { open(LargeFileScanActivity::class.java) }
    }

    private fun open(target: Class<*>) {
        permissionGate.runWithAccess {
            startActivity(Intent(this, target))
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
