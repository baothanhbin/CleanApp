package com.example.basekotlin.util

import android.app.ActivityManager
import android.content.Context
import android.os.Build

/** Caches a lightweight device-tier check used to tune Liquid Glass rendering. */
object DevicePerformanceUtils {
    @Volatile
    private var cachedIsLowOrMidTier: Boolean? = null

    fun isLowOrMidTierDevice(context: Context): Boolean {
        cachedIsLowOrMidTier?.let { return it }

        val activityManager = context.applicationContext
            .getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memoryInfo = ActivityManager.MemoryInfo()
        activityManager?.getMemoryInfo(memoryInfo)

        val totalRamGb = memoryInfo.totalMem / (1024.0 * 1024.0 * 1024.0)
        val result = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            activityManager?.isLowRamDevice == true ||
            totalRamGb <= 4.5 ||
            Runtime.getRuntime().availableProcessors() <= 6
        cachedIsLowOrMidTier = result
        return result
    }
}
