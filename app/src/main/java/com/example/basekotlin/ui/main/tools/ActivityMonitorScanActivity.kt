package com.example.basekotlin.ui.main.tools

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.text.SpannableString
import android.text.Spanned
import android.text.style.AbsoluteSizeSpan
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.view.View
import androidx.core.content.ContextCompat
import com.example.basekotlin.base.BaseActivity
import androidx.lifecycle.lifecycleScope
import com.example.basekotlin.R
import com.example.basekotlin.ui.scan.installScanBack
import com.example.basekotlin.databinding.ActivityScanBinding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.example.basekotlin.base.tap

class ActivityMonitorScanActivity :
    BaseActivity<ActivityScanBinding>(ActivityScanBinding::inflate) {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding.ivArt.setAnimation(R.raw.iv_monitor_scan)
        binding.ivArt.playAnimation()
        binding.tvTitle.text = getString(com.example.basekotlin.R.string.code_activity_monitor)
        binding.tvStatus.text = getString(com.example.basekotlin.R.string.code_scanning_activity)
        installScanBack(binding.ivBack) { binding.layoutScanning.visibility == View.VISIBLE }
        binding.btnViewFiles.text = getString(com.example.basekotlin.R.string.code_view_apps)
        binding.btnViewFiles.isEnabled = false
        binding.btnViewFiles.tap {
            startActivity(Intent(this, ActivityMonitorAppsActivity::class.java))
            finish()
        }
        binding.AroundScan.startScan()
        lifecycleScope.launch {
            ActivityMonitorResults.apps = withContext(Dispatchers.IO) {
                val manager = getSystemService(UsageStatsManager::class.java)
                val now = System.currentTimeMillis()
                val events = manager.queryEvents(now - 86_400_000L, now)
                val event = UsageEvents.Event()

                data class Tally(
                    var launches: Int = 0,
                    var lastLaunch: Long = 0L,
                    var foregroundMs: Long = 0L,
                    var openedAt: Long = -1L,
                    var closedAt: Long = -1L
                )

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
                            MonitoredApp(
                                packageManager.getApplicationLabel(
                                    packageManager.getApplicationInfo(
                                        pkg, 0
                                    )
                                ).toString(),
                                pkg,
                                tally.launches,
                                tally.lastLaunch,
                                tally.foregroundMs
                            )
                        }.getOrNull()
                    }
            }
            binding.AroundScan.finishScan {
                if (isFinishing || isDestroyed) return@finishScan
                binding.ivArt.cancelAnimation()
                binding.layoutScanning.visibility = View.GONE
                binding.ringDone.setSweepImmediately(360f)
                binding.layoutComplete.visibility = View.VISIBLE
                binding.ivCheck.playAnimation()
                binding.layoutFound.visibility = View.VISIBLE
                val count = ActivityMonitorResults.apps.size
                val countText = count.toString()
                val foundText = getString(R.string.apps_found, count)
                binding.tvFound.text = SpannableString(foundText).apply {
                    val start = foundText.indexOf(countText)
                    if (start >= 0) {
                        val end = start + countText.length
                        setSpan(
                            ForegroundColorSpan(
                                ContextCompat.getColor(this@ActivityMonitorScanActivity, R.color.orange_normal)
                            ),
                            start,
                            end,
                            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                        )
                        setSpan(StyleSpan(Typeface.BOLD), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                        setSpan(AbsoluteSizeSpan(15, true), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    }
                }
                binding.tvFound.contentDescription = foundText
                binding.btnViewFiles.isEnabled = ActivityMonitorResults.apps.isNotEmpty()
            }
        }
    }

    override fun onDestroy() {
        binding.ivArt.cancelAnimation()
        binding.ivCheck.cancelAnimation()
        super.onDestroy()
    }
}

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