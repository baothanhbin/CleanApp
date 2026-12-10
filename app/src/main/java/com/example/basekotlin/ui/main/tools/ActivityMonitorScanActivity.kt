package com.example.basekotlin.ui.main.tools

import android.animation.ValueAnimator
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.bumptech.glide.Glide
import com.example.basekotlin.databinding.ActivityFeatureScanBinding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal object ActivityMonitorResults {
    var apps: List<Triple<String, String, Pair<Int, Long>>> = emptyList()
}

class ActivityMonitorScanActivity : AppCompatActivity() {
    private lateinit var b: ActivityFeatureScanBinding
    private var animator: ValueAnimator? = null
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityFeatureScanBinding.inflate(layoutInflater)
        setContentView(b.root)
        Glide.with(this).load("file:///android_asset/ui/common/bg_main.webp").into(b.ivBg)
        Glide.with(this).load("file:///android_asset/ui/cleanup/scan_phone.webp").into(b.ivArt)
        b.tvTitle.text = getString(com.example.basekotlin.R.string.port_code_activity_monitor)
        b.tvStatus.text = getString(com.example.basekotlin.R.string.port_code_scanning_activity)
        b.btnBack.setOnClickListener { finish() }
        b.btnViewFiles.text = getString(com.example.basekotlin.R.string.port_code_view_apps)
        b.btnViewFiles.isEnabled = false
        b.btnViewFiles.alpha = .5f
        b.btnViewFiles.setOnClickListener { startActivity(Intent(this, ActivityMonitorAppsActivity::class.java)) }
        animator = ValueAnimator.ofFloat(0f, 360f).apply {
            duration = 1800; repeatCount = ValueAnimator.INFINITE
            addUpdateListener { b.ringScan.sweep = it.animatedValue as Float }; start()
        }
        lifecycleScope.launch {
            ActivityMonitorResults.apps = withContext(Dispatchers.Default) {
                val manager = getSystemService(UsageStatsManager::class.java)
                val now = System.currentTimeMillis()
                val events = manager.queryEvents(now - 86_400_000L, now)
                val event = UsageEvents.Event()
                val tallies = mutableMapOf<String, Pair<Int, Long>>()
                val launcher = packageManager.queryIntentActivities(
                    Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0
                ).map { it.activityInfo.packageName }.toSet()
                while (events.hasNextEvent()) {
                    events.getNextEvent(event)
                    if (event.eventType == UsageEvents.Event.ACTIVITY_RESUMED && event.packageName != packageName && event.packageName in launcher) {
                        val old = tallies[event.packageName] ?: (0 to 0L)
                        if (event.timeStamp - old.second > 3000L)
                            tallies[event.packageName] = (old.first + 1) to event.timeStamp
                    }
                }
                tallies.entries.sortedByDescending { it.value.first }.mapNotNull { (pkg, tally) ->
                    runCatching { Triple(packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString(), pkg, tally) }.getOrNull()
                }
            }
            animator?.cancel()
            b.layoutScanning.visibility = View.GONE
            b.layoutComplete.visibility = View.VISIBLE
            b.layoutFound.visibility = View.VISIBLE
            b.ringDone.sweep = 360f
            b.tvFound.text = getString(com.example.basekotlin.R.string.port_apps_found, ActivityMonitorResults.apps.size)
            b.btnViewFiles.isEnabled = ActivityMonitorResults.apps.isNotEmpty()
            b.btnViewFiles.alpha = if (b.btnViewFiles.isEnabled) 1f else .5f
        }
    }
    override fun onDestroy() { animator?.cancel(); super.onDestroy() }
}
