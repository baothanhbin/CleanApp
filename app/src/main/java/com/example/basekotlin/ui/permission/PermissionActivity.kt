package com.example.basekotlin.ui.permission

import android.app.AppOpsManager
import android.animation.ValueAnimator
import android.content.Intent
import android.os.Build
import android.os.Process
import android.provider.Settings
import androidx.activity.result.contract.ActivityResultContracts
import com.b9default.a1_common_utils.ad.AdCommon
import com.bumptech.glide.Glide
import com.example.basekotlin.R
import com.example.basekotlin.base.BaseActivity
import com.example.basekotlin.databinding.ActivityPermissionBinding
import com.example.basekotlin.databinding.ItemFeaturePermissionRowBinding
import com.example.basekotlin.permission.StorageAccess
import com.example.basekotlin.ui.main.MainActivity
import com.example.basekotlin.util.RemoteKey

class PermissionActivity : BaseActivity<ActivityPermissionBinding>(ActivityPermissionBinding::inflate) {
    private var openingHome = false
    private var folderMotion: ValueAnimator? = null
    private val storageRequest = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        renderPermissions()
    }

    override fun initView() {
        binding.tvDesc.setSingleLine(false)
        binding.tvDesc.ellipsize = null
        Glide.with(this).load("file:///android_asset/ui/permission/img_folder.webp").into(binding.ivFolder)
        folderMotion = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 3600L
            repeatCount = ValueAnimator.INFINITE
            addUpdateListener {
                val progress = it.animatedValue as Float
                binding.ivFolder.translationY = kotlin.math.sin(progress * Math.PI * 2).toFloat() * 8f * resources.displayMetrics.density
                binding.ivFolder.rotation = kotlin.math.sin(progress * Math.PI * 4).toFloat() * 3f
            }
            start()
        }
        AdCommon.loadAndShowAdNativeAdvance(lifecycle, RemoteKey.AD_NATIVE_PERMISSION, binding.frAds)
        binding.rowAllFiles.tvName.setText(R.string.port_permission_all_files)
        binding.rowUsage.tvName.setText(R.string.port_permission_usage_access)
        renderPermissions()
    }

    override fun bindView() {
        binding.rowAllFiles.root.setOnClickListener {
            if (!StorageAccess.hasAccess(this)) requestStorage()
        }
        binding.rowUsage.root.setOnClickListener {
            if (!hasUsageAccess()) startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
        }
        binding.tvContinue.setOnClickListener { openHome() }
    }

    override fun onResume() {
        super.onResume()
        renderPermissions()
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
        renderRow(binding.rowAllFiles, StorageAccess.hasAccess(this))
        renderRow(binding.rowUsage, hasUsageAccess())
    }

    private fun renderRow(row: ItemFeaturePermissionRowBinding, granted: Boolean) {
        row.swState.setImageResource(if (granted) R.drawable.iv_sw_on else R.drawable.iv_sw_off)
    }

    private fun openHome() {
        if (openingHome) return
        openingHome = true
        binding.tvContinue.isEnabled = false
        startNextActivity(MainActivity::class.java, null)
        finishAffinity()
    }

    override fun onBack() {
        finishAffinity()
    }

    override fun onDestroy() {
        folderMotion?.cancel()
        super.onDestroy()
    }
}
