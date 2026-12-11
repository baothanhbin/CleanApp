package com.example.basekotlin.ui.main.tools

import android.animation.ValueAnimator
import android.content.Intent
import android.content.pm.ApplicationInfo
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
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import com.example.basekotlin.base.tap

internal object StoreCheckResults {
    var apps: List<Pair<String, String>> = emptyList()
}

class StoreCheckScanActivity : BaseActivity<ActivityFeatureScanBinding>(ActivityFeatureScanBinding::inflate) {
    private val b get() = binding
    private var animator: ValueAnimator? = null
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Glide.with(this).load("file:///android_asset/ui/common/bg_main.webp").into(b.ivBg)
        Glide.with(this).load("file:///android_asset/ui/tools/scan_store.webp").into(b.ivArt)
        b.tvTitle.text = getString(com.example.basekotlin.R.string.code_store_check)
        b.tvStatus.text = getString(com.example.basekotlin.R.string.code_scanning_installed_apps)
        installScanBack(b.btnBack) { b.layoutScanning.visibility == View.VISIBLE }
        b.btnViewFiles.text = getString(com.example.basekotlin.R.string.code_view_apps)
        b.btnViewFiles.isEnabled = false
        b.btnViewFiles.alpha = .5f
        b.btnViewFiles.tap {
            startActivity(Intent(this, StoreCheckAppsActivity::class.java))
            finish()
        }
        b.AroundScan.startScan()
        animator = ValueAnimator.ofFloat(0f, 360f).apply {
            duration = 1800; repeatCount = ValueAnimator.INFINITE
            addUpdateListener {
                val angle = it.animatedValue as Float
                b.AroundScan.sweep = angle
                b.ivArt.updateScanMotion(angle)
            }; start()
        }
        lifecycleScope.launch {
            val startedAt = SystemClock.elapsedRealtime()
            StoreCheckResults.apps = withContext(Dispatchers.IO) {
                val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                val semaphore = Semaphore(6)
                val ignored = getSharedPreferences("store_check", MODE_PRIVATE).getStringSet("ignored", emptySet()).orEmpty()
                packageManager.queryIntentActivities(intent, 0).map { it.activityInfo.packageName }.distinct()
                    .filter { it != packageName && it !in ignored }.map { pkg -> async {
                        val info = runCatching { packageManager.getApplicationInfo(pkg, 0) }.getOrNull() ?: return@async null
                        if (info.flags and ApplicationInfo.FLAG_SYSTEM != 0) return@async null
                        if (semaphore.withPermit { isListed(pkg) }) null else packageManager.getApplicationLabel(info).toString() to pkg
                    } }.awaitAll().filterNotNull()
            }
            delay((4500L - (SystemClock.elapsedRealtime() - startedAt)).coerceAtLeast(0L))
            animator?.cancel()
            b.AroundScan.finishScan()
            b.layoutScanning.visibility = View.GONE
            b.layoutComplete.visibility = View.VISIBLE
            b.layoutFound.visibility = View.VISIBLE
            b.ringDone.sweep = 360f
            b.tvFound.text = getString(com.example.basekotlin.R.string.apps_found, StoreCheckResults.apps.size)
            b.btnViewFiles.isEnabled = StoreCheckResults.apps.isNotEmpty()
            b.btnViewFiles.alpha = if (b.btnViewFiles.isEnabled) 1f else .5f
        }
    }
    private fun isListed(pkg: String): Boolean = runCatching {
        (URL("https://play.google.com/store/apps/details?hl=en&id=$pkg").openConnection() as HttpURLConnection).run {
            connectTimeout = 8000; readTimeout = 8000; instanceFollowRedirects = true
            setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android)")
            try { responseCode != 404 } finally { disconnect() }
        }
    }.getOrDefault(true)
    override fun onDestroy() { animator?.cancel(); super.onDestroy() }
}
