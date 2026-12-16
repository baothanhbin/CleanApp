package com.example.basekotlin.ui.rarely_used

import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class RarelyUsedApp(val packageName: String, val label: String, val unusedDays: Int)

object RarelyUsedResults {
    @Volatile var apps: List<RarelyUsedApp> = emptyList()
}

object RarelyUsedAppScanner {
    private const val DAY_MS = 86_400_000L
    private const val RARELY_USED_DAYS = 30

    suspend fun scan(context: Context): List<RarelyUsedApp> = withContext(Dispatchers.IO) {
        val usage = context.getSystemService(UsageStatsManager::class.java)
        val now = System.currentTimeMillis()
        val lastUsed = usage.queryUsageStats(UsageStatsManager.INTERVAL_YEARLY, 0, now)
            .groupBy { it.packageName }
            .mapValues { (_, stats) -> stats.maxOf { it.lastTimeUsed } }
        val pm = context.packageManager
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        pm.queryIntentActivities(launcher, 0).map { it.activityInfo.packageName }
            .distinct().filter { it != context.packageName }.mapNotNull { name ->
                runCatching {
                    val info = pm.getPackageInfo(name, 0)
                    val app = info.applicationInfo ?: return@runCatching null
                    if (app.flags and ApplicationInfo.FLAG_SYSTEM != 0) return@runCatching null
                    val last = lastUsed[name]?.takeIf { it > 0 } ?: info.firstInstallTime
                    val days = ((now - last) / DAY_MS).toInt()
                    if (days < RARELY_USED_DAYS) null
                    else RarelyUsedApp(name, app.loadLabel(pm).toString(), days)
                }.getOrNull()
            }.sortedByDescending { it.unusedDays }
            .also { RarelyUsedResults.apps = it }
    }
}
