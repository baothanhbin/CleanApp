package com.example.basekotlin.permission

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat

object PermissionManager {
    fun notificationPermission(): String = Manifest.permission.POST_NOTIFICATIONS

    fun hasNotificationPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true

        return ContextCompat.checkSelfPermission(
            context,
            notificationPermission(),
        ) == PackageManager.PERMISSION_GRANTED
    }
}
