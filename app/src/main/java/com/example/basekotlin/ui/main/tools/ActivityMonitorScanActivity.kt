package com.example.basekotlin.ui.main.tools

import android.animation.ValueAnimator
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.view.View
import com.example.basekotlin.base.BaseActivity
import androidx.lifecycle.lifecycleScope
import com.bumptech.glide.Glide
import com.example.basekotlin.ui.scan.updateScanMotion
import com.example.basekotlin.ui.scan.installScanBack
import com.example.basekotlin.databinding.ActivityFeatureScanBinding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.example.basekotlin.base.tap

internal object ActivityMonitorResults {
    var apps: List<MonitoredApp> = emptyList()
}

internal data class MonitoredApp(
    val label: String,
    val packageName: String,
    val launches: Int,
    val lastLaunch: Long,
    val foregroundMs: Long,
)

class ActivityMonitorScanActivity : BaseActivity<ActivityFeatureScanBinding>(ActivityFeatureScanBinding::inflate) {
    private val b get() = binding
    private var animator: ValueAnimator? = null
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Glide.with(this).load("file:///android_asset/ui/common/bg_main.webp").into(b.ivBg)
        Glide.with(this).load("file:///android_asset/ui/cleanup/scan_phone_orange.png").into(b.ivArt)
        b.tvTitle.text = getString(com.example.basekotlin.R.string.code_activity_monitor)
        b.tvStatus.text = getString(com.example.basekotlin.R.string.code_scanning_activity)
        installScanBack(b.ivBack) { b.layoutScanning.visibility == View.VISIBLE }
        b.btnViewFiles.text = getString(com.example.basekotlin.R.string.code_view_apps)
        b.btnViewFiles.isEnabled = false
        b.btnViewFiles.alpha = .5f
        b.btnViewFiles.tap {
            startActivity(Intent(this, ActivityMonitorAppsActivity::class.java))
            finish()
        }
        b.AroundScan.startScan()
        animator = ValueAnimator.ofFloat(0f, 360f).apply {
            duration = 1800; repeatCount = ValueAnimator.INFINITE
            addUpdateListener {
                val angle = it.animatedValue as Float
                b.ivArt.updateScanMotion(angle)
            }; start()
        }
        lifecycleScope.launch {
            val startedAt = SystemClock.elapsedRealtime()
            ActivityMonitorResults.apps = withContext(Dispatchers.IO) {
                val manager = getSystemService(UsageStatsManager::class.java)
                val now = System.currentTimeMillis()
                val events = manager.queryEvents(now - 86_400_000L, now)
                val event = UsageEvents.Event()
                data class Tally(var launches: Int = 0, var lastLaunch: Long = 0L,
                    var foregroundMs: Long = 0L, var openedAt: Long = -1L, var closedAt: Long = -1L)
                val tallies = mutableMapOf<String, Tally>()
                val launcher = packageManager.queryIntentActivities(
                    Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0
                ).map { it.activityInfo.packageName }.toSet()
                var eventIndex = 0
                while (events.hasNextEvent()) {
                    if (eventIndex++ and 0xFF == 0) currentCoroutineContext().ensureActive()
                    events.getNextEvent(event)
                    if (event.packageName != packageName && event.packageName in launcher) {
                        val tally = tallies.getOrPut(event.packageName) { Tally() }
                        when (event.eventType) {
                            UsageEvents.Event.ACTIVITY_RESUMED -> {
                                if (tally.closedAt < 0 || event.timeStamp - tally.closedAt > 3000L) {
                                    tally.launches++
                                    tally.lastLaunch = event.timeStamp
                                }
                                if (tally.openedAt < 0) tally.openedAt = event.timeStamp
                            }
                            UsageEvents.Event.ACTIVITY_PAUSED -> if (tally.openedAt >= 0) {
                                tally.foregroundMs += event.timeStamp - tally.openedAt
                                tally.openedAt = -1L
                                tally.closedAt = event.timeStamp
                            }
                        }
                    }
                }
                tallies.entries.filter { it.value.launches > 0 }
                    .sortedByDescending { it.value.lastLaunch }.mapNotNull { (pkg, tally) ->
                    runCatching {
                        if (tally.openedAt >= 0) tally.foregroundMs += now - tally.openedAt
                        MonitoredApp(packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString(),
                            pkg, tally.launches, tally.lastLaunch, tally.foregroundMs)
                    }.getOrNull()
                }
            }
            delay((1000L - (SystemClock.elapsedRealtime() - startedAt)).coerceAtLeast(0L))
            animator?.cancel()
            b.AroundScan.finishScan()
            b.layoutScanning.visibility = View.GONE
            b.layoutComplete.visibility = View.VISIBLE
            b.layoutFound.visibility = View.VISIBLE
            b.ringDone.sweep = 360f
            b.tvFound.text = getString(com.example.basekotlin.R.string.apps_found, ActivityMonitorResults.apps.size)
            b.btnViewFiles.isEnabled = ActivityMonitorResults.apps.isNotEmpty()
            b.btnViewFiles.alpha = if (b.btnViewFiles.isEnabled) 1f else .5f
        }
    }
    override fun onDestroy() { animator?.cancel(); super.onDestroy() }
}
