package com.example.basekotlin.ui.main.tools

import android.animation.ValueAnimator
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.os.Bundle
import android.os.SystemClock
import android.view.View
import androidx.lifecycle.lifecycleScope
import com.bumptech.glide.Glide
import com.example.basekotlin.base.BaseActivity
import com.example.basekotlin.base.tap
import com.example.basekotlin.databinding.ActivityFeatureScanBinding
import com.example.basekotlin.ui.scan.installScanBack
import com.example.basekotlin.ui.scan.updateScanMotion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.util.Collections
import java.util.concurrent.atomic.AtomicInteger

internal object StoreCheckResults {
    var apps: List<Pair<String, String>> = emptyList()
}

class StoreCheckScanActivity : BaseActivity<ActivityFeatureScanBinding>(ActivityFeatureScanBinding::inflate) {
    private val b get() = binding
    private var animator: ValueAnimator? = null
    private val activeConnections = Collections.synchronizedSet(HashSet<HttpURLConnection>())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Glide.with(this).load("file:///android_asset/ui/common/bg_main.webp").into(b.ivBg)
        Glide.with(this).load("file:///android_asset/ui/tools/scan_store.webp").into(b.ivArt)
        b.tvTitle.text = getString(com.example.basekotlin.R.string.code_store_check)
        b.tvStatus.text = getString(com.example.basekotlin.R.string.code_scanning_installed_apps)
        installScanBack(b.ivBack) { b.layoutScanning.visibility == View.VISIBLE }
        b.btnViewFiles.text = getString(com.example.basekotlin.R.string.code_view_apps)
        b.btnViewFiles.isEnabled = false
        b.btnViewFiles.alpha = .5f
        b.btnViewFiles.tap {
            startActivity(Intent(this, StoreCheckAppsActivity::class.java))
            finish()
        }
        b.AroundScan.startScan()
        animator = ValueAnimator.ofFloat(0f, 360f).apply {
            duration = 1800
            repeatCount = ValueAnimator.INFINITE
            addUpdateListener {
                val angle = it.animatedValue as Float
                b.ivArt.updateScanMotion(angle)
            }
            start()
        }
        lifecycleScope.launch {
            val startedAt = SystemClock.elapsedRealtime()
            StoreCheckResults.apps = withContext(Dispatchers.IO) {
                val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                val ignored = getSharedPreferences("store_check", MODE_PRIVATE)
                    .getStringSet("ignored", emptySet()).orEmpty()
                val candidates = packageManager.queryIntentActivities(intent, 0)
                    .map { it.activityInfo.packageName }
                    .distinct()
                    .filter { it != packageName && it !in ignored }
                    .mapNotNull { pkg ->
                        val info = runCatching { packageManager.getApplicationInfo(pkg, 0) }.getOrNull()
                            ?: return@mapNotNull null
                        if (info.flags and ApplicationInfo.FLAG_SYSTEM != 0) return@mapNotNull null
                        packageManager.getApplicationLabel(info).toString() to pkg
                    }
                if (candidates.isEmpty()) return@withContext emptyList()

                val nextIndex = AtomicInteger(0)
                val workerCount = minOf(MAX_CONCURRENT_REQUESTS, candidates.size)
                coroutineScope {
                    List(workerCount) {
                        async {
                            val unlisted = mutableListOf<Pair<String, String>>()
                            while (true) {
                                currentCoroutineContext().ensureActive()
                                val i = nextIndex.getAndIncrement()
                                if (i >= candidates.size) break
                                val entry = candidates[i]
                                if (!isListed(entry.second)) {
                                    unlisted.add(entry)
                                }
                            }
                            unlisted
                        }
                    }.awaitAll().flatten()
                }
            }
            delay((1000L - (SystemClock.elapsedRealtime() - startedAt)).coerceAtLeast(0L))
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

    private suspend fun isListed(pkg: String): Boolean {
        val job = currentCoroutineContext().job
        return runCatching {
            val connection = (URL("https://play.google.com/store/apps/details?hl=en&id=$pkg").openConnection() as HttpURLConnection).apply {
                requestMethod = "HEAD"
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                instanceFollowRedirects = true
                useCaches = false
                setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android)")
            }
            activeConnections.add(connection)
            val handle = job.invokeOnCompletion { cause ->
                if (cause != null) runCatching { connection.disconnect() }
            }
            try {
                connection.responseCode != 404
            } finally {
                handle.dispose()
                activeConnections.remove(connection)
                connection.disconnect()
            }
        }.getOrDefault(true)
    }

    override fun onDestroy() {
        animator?.cancel()
        val snapshot = synchronized(activeConnections) { activeConnections.toList() }
        activeConnections.clear()
        snapshot.forEach { runCatching { it.disconnect() } }
        super.onDestroy()
    }

    companion object {
        private const val MAX_CONCURRENT_REQUESTS = 6
        private const val TIMEOUT_MS = 4000
    }
}
