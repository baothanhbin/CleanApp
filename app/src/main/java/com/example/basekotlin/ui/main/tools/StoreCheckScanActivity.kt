package com.example.basekotlin.ui.main.tools

import android.animation.ValueAnimator
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.os.Bundle
import android.os.SystemClock
import android.view.View
import androidx.lifecycle.lifecycleScope
import com.example.basekotlin.R
import com.example.basekotlin.base.BaseActivity
import com.example.basekotlin.base.tap
import com.example.basekotlin.databinding.ActivityScanBinding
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

class StoreCheckScanActivity : BaseActivity<ActivityScanBinding>(ActivityScanBinding::inflate) {
    private var animator: ValueAnimator? = null
    private val activeConnections = Collections.synchronizedSet(HashSet<HttpURLConnection>())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding.ivArt.setImageResource(R.drawable.scan_store)
        binding.tvTitle.text = getString(com.example.basekotlin.R.string.code_store_check)
        binding.tvStatus.text = getString(com.example.basekotlin.R.string.code_scanning_installed_apps)
        installScanBack(binding.ivBack) { binding.layoutScanning.visibility == View.VISIBLE }
        binding.btnViewFiles.text = getString(com.example.basekotlin.R.string.code_view_apps)
        binding.btnViewFiles.isEnabled = false
        binding.btnViewFiles.tap {
            startActivity(Intent(this, StoreCheckAppsActivity::class.java))
            finish()
        }
        binding.AroundScan.startScan()
        animator = ValueAnimator.ofFloat(0f, 360f).apply {
            duration = 1800
            repeatCount = ValueAnimator.INFINITE
            addUpdateListener {
                val angle = it.animatedValue as Float
                binding.ivArt.updateScanMotion(angle)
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
            binding.AroundScan.finishScan()
            binding.layoutScanning.visibility = View.GONE
            binding.layoutComplete.visibility = View.VISIBLE
            binding.layoutFound.visibility = View.VISIBLE
            binding.ringDone.sweep = 360f
            binding.tvFound.text = getString(com.example.basekotlin.R.string.apps_found, StoreCheckResults.apps.size)
            binding.btnViewFiles.isEnabled = StoreCheckResults.apps.isNotEmpty()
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
