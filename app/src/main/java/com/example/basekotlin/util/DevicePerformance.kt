package com.example.basekotlin.util

import android.app.ActivityManager
import android.content.Context

object DevicePerformance {
    private const val RAM_3GB_THRESHOLD = 3_500_000_000L
    private const val RAM_4GB_THRESHOLD = 4_500_000_000L
    private const val LOW_HEAP_THRESHOLD = 268_435_456L // 256 MB

    fun photoCompressConcurrency(context: Context): Int {
        val (isLowRam, totalMem) = memoryProfile(context)
        return when {
            isLowRam || totalMem in 1L..RAM_3GB_THRESHOLD -> 1
            totalMem in 1L..RAM_4GB_THRESHOLD -> 2
            else -> 3
        }
    }

    fun imageHashConcurrency(context: Context): Int {
        val (isLowRam, totalMem) = memoryProfile(context)
        return if (isLowRam || totalMem in 1L..RAM_4GB_THRESHOLD) 2 else 4
    }

    fun fileHashConcurrency(): Int {
        val maxHeap = Runtime.getRuntime().maxMemory()
        val cores = Runtime.getRuntime().availableProcessors()
        return if (maxHeap <= LOW_HEAP_THRESHOLD || cores <= 4) 2 else 3
    }

    private fun memoryProfile(context: Context): Pair<Boolean, Long> {
        val am = context.getSystemService(ActivityManager::class.java) ?: return false to 0L
        val info = ActivityManager.MemoryInfo()
        am.getMemoryInfo(info)
        return am.isLowRamDevice to info.totalMem
    }
}
