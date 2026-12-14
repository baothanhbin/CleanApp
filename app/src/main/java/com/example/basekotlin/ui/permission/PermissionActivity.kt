package com.example.basekotlin.ui.permission

import android.app.AppOpsManager
import android.content.Intent
import android.os.Build
import android.os.Process
import android.provider.Settings
import androidx.activity.result.contract.ActivityResultContracts
import com.b9default.a1_common_utils.ad.AdCommon
import com.example.basekotlin.R
import com.example.basekotlin.base.BaseActivity
import com.example.basekotlin.databinding.ActivityPermissionBinding
import com.example.basekotlin.permission.StorageAccess
import com.example.basekotlin.ui.main.MainActivity
import com.example.basekotlin.util.RemoteKey
import com.example.basekotlin.base.tap

class PermissionActivity : BaseActivity<ActivityPermissionBinding>(ActivityPermissionBinding::inflate) {
    private var openingHome = false
    private val storageRequest = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        renderPermissions()
    }

    override fun initView() {
        binding.tvDesc.setSingleLine(false)
        binding.tvDesc.ellipsize = null
        binding.frAds.post {
            if (!isFinishing && !isDestroyed && !openingHome) {
                AdCommon.loadAndShowAdNativeAdvance(
                    lifecycle, RemoteKey.AD_NATIVE_PERMISSION, binding.frAds
                )
            }
        }
    }

    override fun bindView() {
        binding.swAllFiles.tap {
            if (!StorageAccess.hasAccess(this)) requestStorage()
        }
        binding.swUsage.tap {
            if (!hasUsageAccess()) startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
        }
        binding.tvContinue.tap { openHome() }
    }

    override fun onResume() {
        super.onResume()
        renderPermissions()
        binding.ivFolder.post {
            if (!openingHome && !isFinishing && !isDestroyed && !binding.ivFolder.isAnimating) {
                binding.ivFolder.playAnimation()
            }
        }
    }

    override fun onPause() {
        binding.ivFolder.pauseAnimation()
        super.onPause()
    }

    private fun requestStorage() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            startActivity(StorageAccess.settingsIntent(this))
        } else {
            storageRequest.launch(StorageAccess.legacyPermissions)
        }
    }

    private fun hasUsageAccess(): Boolean {
        val ops = getSystemService(AppOpsManager::class.java)
        return ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), packageName) ==
            AppOpsManager.MODE_ALLOWED
    }

    private fun renderPermissions() {
        val hasStorageAccess = StorageAccess.hasAccess(this)
        val hasUsageAccess = hasUsageAccess()
        binding.swAllFiles.setImageResource(if (hasStorageAccess) R.drawable.iv_sw_on else R.drawable.iv_sw_off)
        binding.swUsage.setImageResource(if (hasUsageAccess) R.drawable.iv_sw_on else R.drawable.iv_sw_off)
        binding.tvContinue.setText(
            if (hasStorageAccess && hasUsageAccess) R.string.agree_and_continue
            else R.string.skip_and_continue
        )
        binding.tvContinue.contentDescription = binding.tvContinue.text
        binding.tvContinue.alpha = if (hasStorageAccess && hasUsageAccess) 1f else 0.92f
    }

    private fun openHome() {
        if (openingHome) return
        openingHome = true
        binding.tvContinue.isEnabled = false
        binding.ivFolder.cancelAnimation()
        val intent = MainActivity.newIntent(this).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        }
        startActivity(intent)
        overridePendingTransition(R.anim.in_right, R.anim.out_left)
    }

    override fun onBack() {
        finishAffinity()
    }

}
