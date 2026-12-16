package com.example.basekotlin.ui.store_check

import android.content.Intent
import android.content.pm.ApplicationInfo
import android.graphics.Typeface
import android.os.Bundle
import android.text.SpannableString
import android.text.Spanned
import android.text.style.AbsoluteSizeSpan
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.view.View
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.example.basekotlin.R
import com.example.basekotlin.base.BaseActivity
import com.example.basekotlin.base.tap
import com.example.basekotlin.databinding.ActivityScanBinding
import com.example.basekotlin.ui.scan.installScanBack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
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
    private val activeConnections = Collections.synchronizedSet(HashSet<HttpURLConnection>())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding.ivArt.setAnimation(R.raw.iv_store_check)
        binding.ivArt.playAnimation()
        binding.tvTitle.text = getString(R.string.code_store_check)
        binding.tvStatus.text = getString(R.string.code_scanning_installed_apps)
        installScanBack(binding.ivBack) { binding.layoutScanning.visibility == View.VISIBLE }
        binding.btnViewFiles.text = getString(R.string.code_view_apps)
        binding.btnViewFiles.isEnabled = false
        binding.btnViewFiles.tap {
            startActivity(Intent(this, StoreCheckAppsActivity::class.java))
            finish()
        }
        binding.AroundScan.startScan()
        lifecycleScope.launch {
            StoreCheckResults.apps = withContext(Dispatchers.IO) {
                val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                val ignored = getSharedPreferences("store_check", MODE_PRIVATE).getStringSet(
                        "ignored",
                        emptySet()
                    ).orEmpty()
                val candidates = packageManager.queryIntentActivities(intent, 0)
                    .map { it.activityInfo.packageName }.distinct()
                    .filter { it != packageName && it !in ignored }.mapNotNull { pkg ->
                        val info =
                            runCatching { packageManager.getApplicationInfo(pkg, 0) }.getOrNull()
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
            binding.AroundScan.finishScan {
                if (isFinishing || isDestroyed) return@finishScan
                binding.ivArt.cancelAnimation()
                binding.layoutScanning.visibility = View.GONE
                binding.ringDone.setSweepImmediately(360f)
                binding.layoutComplete.visibility = View.VISIBLE
                binding.ivCheck.playAnimation()
                binding.layoutFound.visibility = View.VISIBLE
                val count = StoreCheckResults.apps.size
                val countText = count.toString()
                val foundText = getString(R.string.found_store_check_apps, count)
                binding.tvFound.text = SpannableString(foundText).apply {
                    val start = foundText.indexOf(countText)
                    if (start >= 0) {
                        val end = start + countText.length
                        setSpan(
                            ForegroundColorSpan(
                                ContextCompat.getColor(
                                    this@StoreCheckScanActivity, R.color.orange_normal
                                )
                            ), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                        )
                        setSpan(
                            StyleSpan(Typeface.BOLD), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                        )
                        setSpan(
                            AbsoluteSizeSpan(16, true), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                        )
                    }
                }
                binding.tvFound.contentDescription = foundText
                binding.btnViewFiles.isEnabled = StoreCheckResults.apps.isNotEmpty()
            }
        }
    }

    private suspend fun isListed(pkg: String): Boolean {
        val job = currentCoroutineContext().job
        return runCatching {
            val connection =
                (URL("https://play.google.com/store/apps/details?hl=en&id=$pkg").openConnection() as HttpURLConnection).apply {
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
        binding.ivArt.cancelAnimation()
        binding.ivCheck.cancelAnimation()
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
