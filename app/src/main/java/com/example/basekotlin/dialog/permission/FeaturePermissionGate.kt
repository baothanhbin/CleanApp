package com.example.basekotlin.dialog.permission

import android.app.Activity
import android.app.AppOpsManager
import android.content.Intent
import android.os.Build
import android.os.Process
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultCaller
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.Fragment
import com.example.basekotlin.R
import com.example.basekotlin.permission.StorageAccess

class FeaturePermissionGate private constructor(
    caller: ActivityResultCaller,
    private val host: () -> Activity?,
) {
    constructor(fragment: Fragment) : this(fragment, { fragment.activity })
    constructor(activity: ComponentActivity) : this(activity, { activity })

    var continueAfterGrant = false
    private var dialog: FeatureAccessDialog? = null
    private var pending: (() -> Unit)? = null
    private val storageRequest = caller.registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        refresh()
    }

    fun runWithAccess(action: () -> Unit) {
        val activity = host() ?: return
        if (StorageAccess.hasAccess(activity)) {
            action()
            return
        }
        pending = action
        dialog?.dismiss()
        dialog = FeatureAccessDialog(activity, R.drawable.ic_home_topic, R.string.port_permission_all_files,
            { StorageAccess.hasAccess(activity) }, {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R)
                    activity.startActivity(StorageAccess.settingsIntent(activity))
                else storageRequest.launch(StorageAccess.legacyPermissions)
            }).also { it.show() }
    }

    fun runWithUsageAccess(action: () -> Unit) {
        val activity = host() ?: return
        if (hasUsageAccess(activity)) {
            action()
            return
        }
        pending = action
        dialog?.dismiss()
        dialog = FeatureAccessDialog(activity, R.drawable.ic_cleanup_rarely_used, R.string.port_permission_usage_access,
            { hasUsageAccess(activity) }, {
                activity.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
            }).also { it.show() }
    }

    fun refresh() {
        val current = dialog ?: return
        val wasShowing = current.isShowing
        current.refresh()
        if (wasShowing && !current.isShowing) {
            dialog = null
            val next = pending
            pending = null
            if (continueAfterGrant) next?.invoke()
        }
    }

    private fun hasUsageAccess(activity: Activity): Boolean {
        val ops = activity.getSystemService(AppOpsManager::class.java)
        return ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), activity.packageName) ==
            AppOpsManager.MODE_ALLOWED
    }
}
