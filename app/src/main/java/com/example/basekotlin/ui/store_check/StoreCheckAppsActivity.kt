package com.example.basekotlin.ui.store_check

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
import com.example.basekotlin.ui.main.tools.adapter.StoreCheckAppsAdapter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class StoreCheckAppsActivity : BaseActivity<ActivityFileListBinding>(ActivityFileListBinding::inflate) {
    private lateinit var adapter: StoreCheckAppsAdapter
    private var renderJob: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding.tvTitle.text = getString(R.string.code_store_check)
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
        adapter = StoreCheckAppsAdapter(
            scope = lifecycleScope,
            onDetailsClick = { pkg ->
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg")))
            },
            onIgnoreClick = { pkg ->
                val prefs = getSharedPreferences("store_check", MODE_PRIVATE)
                val old = prefs.getStringSet("ignored", emptySet()).orEmpty()
                prefs.edit().putStringSet("ignored", old + pkg).apply()
                render()
            }
        )
        binding.fileList.layoutManager = LinearLayoutManager(this)
        binding.fileList.adapter = adapter
    }

    override fun onResume() {
        super.onResume()
        if (::adapter.isInitialized) render()
    }

    private fun render() {
        renderJob?.cancel()
        renderJob = lifecycleScope.launch {
            val filtered = withContext(Dispatchers.IO) {
                val ignored = getSharedPreferences("store_check", MODE_PRIVATE)
                    .getStringSet("ignored", emptySet()).orEmpty()
                StoreCheckResults.apps.filter { (_, pkg) ->
                    pkg !in ignored && runCatching { packageManager.getPackageInfo(pkg, 0) }.isSuccess
                }
            }
            StoreCheckResults.apps = filtered
            binding.tvNoData.visibility = if (filtered.isEmpty()) View.VISIBLE else View.GONE
            adapter.submitApps(filtered)
        }
    }
}
