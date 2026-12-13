package com.example.basekotlin.ui.main.home

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.example.basekotlin.R
import com.example.basekotlin.base.BaseActivity
import com.example.basekotlin.base.tap
import com.example.basekotlin.data.apps.RarelyUsedApp
import com.example.basekotlin.databinding.ActivityFileListBinding
import com.example.basekotlin.databinding.ItemAppRowBinding
import com.example.basekotlin.util.AppIconLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class RarelyUsedAppsActivity : BaseActivity<ActivityFileListBinding>(ActivityFileListBinding::inflate) {

    private var apps: List<RarelyUsedApp> = emptyList()
    private var renderJob: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Glide.with(this).load("file:///android_asset/ui/common/bg_main.webp").into(binding.ivBg)
        binding.tvTitle.setText(R.string.home_rarely_used)
        binding.ivBack.tap { finish() }
        binding.btnDelete.visibility = View.GONE
        binding.btnSelectAll.visibility = View.GONE
        binding.fileList.layoutManager = LinearLayoutManager(this)
        binding.fileList.adapter = AppAdapter()
        render()
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    private fun render() {
        renderJob?.cancel()
        renderJob = lifecycleScope.launch {
            val filtered = withContext(Dispatchers.IO) {
                RarelyUsedResults.apps.filter {
                    runCatching { packageManager.getPackageInfo(it.packageName, 0) }.isSuccess
                }
            }
            apps = filtered
            binding.tvCount.text = getString(R.string.found_apps, apps.size)
            binding.fileList.adapter?.notifyDataSetChanged()
        }
    }

    private inner class AppAdapter : RecyclerView.Adapter<AppAdapter.Holder>() {
        inner class Holder(val b: ItemAppRowBinding) : RecyclerView.ViewHolder(b.root)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = Holder(
            ItemAppRowBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        )

        override fun getItemCount() = apps.size

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val app = apps[position]
            holder.b.tvName.text = app.label
            holder.b.tvDetails.text = getString(R.string.unused_days, app.unusedDays)
            AppIconLoader.load(lifecycleScope, holder.b.ivIcon, app.packageName)
            holder.b.root.tap {
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${app.packageName}")))
            }
        }
    }
}
