package com.example.basekotlin.ui.monitor_scan

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.View
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.basekotlin.R
import com.example.basekotlin.base.BaseActivity
import com.example.basekotlin.base.tap
import com.example.basekotlin.databinding.ActivityFileListBinding
import com.example.basekotlin.ui.main.tools.adapter.ActivityMonitorAppsAdapter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ActivityMonitorAppsActivity : BaseActivity<ActivityFileListBinding>(ActivityFileListBinding::inflate) {
    private lateinit var adapter: ActivityMonitorAppsAdapter
    private var openedAppDetails = false
    private var refreshJob: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding.tvTitle.text = getString(R.string.code_activity_monitor)
        binding.tvCount.visibility = View.GONE
        binding.btnDelete.visibility = View.GONE
        binding.btnSelectAll.visibility = View.GONE
        binding.layoutFilters.visibility = View.GONE
        binding.layoutBottom.apply {
            visibility = View.VISIBLE
            layoutParams = layoutParams.apply {
                height = (80 * resources.displayMetrics.density).toInt()
            }
        }
        binding.ivBack.tap { finish() }

        adapter = ActivityMonitorAppsAdapter(lifecycleScope) { app ->
            openedAppDetails = true
            startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${app.packageName}"))
            )
        }
        binding.fileList.layoutManager = LinearLayoutManager(this)
        binding.fileList.adapter = adapter
        binding.tvNoData.visibility = if (ActivityMonitorResults.apps.isEmpty()) View.VISIBLE else View.GONE
        adapter.submitApps(ActivityMonitorResults.apps)
    }

    override fun onResume() {
        super.onResume()
        if (!openedAppDetails) return
        openedAppDetails = false
        refreshJob?.cancel()
        refreshJob = lifecycleScope.launch {
            val filtered = withContext(Dispatchers.IO) {
                ActivityMonitorResults.apps.filter {
                    runCatching { packageManager.getPackageInfo(it.packageName, 0) }.isSuccess
                }
            }
            if (filtered.size != ActivityMonitorResults.apps.size) {
                ActivityMonitorResults.apps = filtered
                binding.tvNoData.visibility = if (filtered.isEmpty()) View.VISIBLE else View.GONE
                adapter.submitApps(filtered)
            }
        }
    }
}
