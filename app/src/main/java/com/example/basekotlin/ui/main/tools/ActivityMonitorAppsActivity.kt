package com.example.basekotlin.ui.main.tools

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
        binding.tvCount.text = getString(R.string.apps_count, ActivityMonitorResults.apps.size)
        binding.btnDelete.visibility = View.GONE
        binding.btnSelectAll.visibility = View.GONE
        binding.ivBack.tap { finish() }

        adapter = ActivityMonitorAppsAdapter(this, lifecycleScope) { app ->
            openedAppDetails = true
            startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${app.packageName}"))
            )
        }
        binding.fileList.layoutManager = LinearLayoutManager(this)
        binding.fileList.adapter = adapter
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
                binding.tvCount.text = getString(R.string.apps_count, filtered.size)
                adapter.submitApps(filtered)
            }
        }
    }
}
