package com.example.basekotlin.ui.permission

import androidx.activity.result.contract.ActivityResultContracts
import com.b9default.a1_common_utils.ad.AdCommon
import com.example.basekotlin.base.BaseActivity
import com.example.basekotlin.base.tap
import com.example.basekotlin.data.repository.PermissionPromptRepository
import com.example.basekotlin.databinding.ActivityPermissionBinding
import com.example.basekotlin.permission.PermissionManager
import com.example.basekotlin.permission.openAppSettings
import com.example.basekotlin.ui.main.MainActivity
import com.example.basekotlin.R
import com.example.basekotlin.util.RemoteKey

class PermissionActivity :
    BaseActivity<ActivityPermissionBinding>(ActivityPermissionBinding::inflate) {

    override fun initView() {
        AdCommon.loadAndShowAdNativeAdvance(
            lifecycle, RemoteKey.AD_NATIVE_PERMISSION, binding.frAds
        )
    }

    private val permissionPromptRepository by lazy {
        PermissionPromptRepository(this)
    }
    private var isOpeningHome = false

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { isGranted ->
            if (isGranted) {
                updatePermissionState(hasNotificationPermission = true)
                permissionPromptRepository.resetNotificationPermissionDenials()
                return@registerForActivityResult
            }

            updatePermissionState(hasNotificationPermission = false)
            handlePermissionDenied(permissionPromptRepository.markNotificationPermissionDenied())
        }

    override fun onResume() {
        super.onResume()
        updatePermissionState()
    }

    override fun bindView() {
        binding.videoToggle.tap { requestOrOpenVideoSettings() }
        binding.tvContinue.tap { openHome() }
        updatePermissionState()
    }

    private fun requestOrOpenVideoSettings() {
        if (PermissionManager.hasNotificationPermission(this)) {
            updatePermissionState()
            return
        }

        if (permissionPromptRepository.notificationPermissionDenyCount() >= PERMISSION_DENY_DIALOG_THRESHOLD) {
            openAppSettings()
            return
        }

        notificationPermissionLauncher.launch(PermissionManager.notificationPermission())
    }

    private fun handlePermissionDenied(denyCount: Int) {
        if (denyCount >= PERMISSION_OPEN_SETTINGS_THRESHOLD) {
            openAppSettings()
        }
    }

    private fun updatePermissionState(
        hasNotificationPermission: Boolean = PermissionManager.hasNotificationPermission(this),
    ) {
        binding.videoToggle.setImageResource(
            if (hasNotificationPermission) R.drawable.iv_sw_on else R.drawable.iv_sw_off
        )
        binding.tvContinue.setText(
            if (hasNotificationPermission) {
                R.string.agree_and_continue
            } else {
                R.string.skip_and_continue
            }
        )
        binding.tvContinue.alpha = if (hasNotificationPermission) 1f else 0.92f
    }

    private fun openHome() {
        if (isOpeningHome) return
        isOpeningHome = true
        binding.tvContinue.isEnabled = false
        startNextActivity(MainActivity::class.java, null)
        finishAffinity()
    }

    override fun onBack() {
        finishAffinity()
    }

    private companion object {
        const val PERMISSION_DENY_DIALOG_THRESHOLD = 2
        const val PERMISSION_OPEN_SETTINGS_THRESHOLD = 3
    }
}
