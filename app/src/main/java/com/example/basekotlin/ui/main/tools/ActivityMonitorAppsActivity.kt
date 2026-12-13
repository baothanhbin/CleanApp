package com.example.basekotlin.ui.main.tools

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.text.format.DateFormat
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.example.basekotlin.base.BaseActivity
import com.example.basekotlin.base.tap
import com.example.basekotlin.databinding.ActivityFileListBinding
import com.example.basekotlin.databinding.ItemAppRowBinding
import com.example.basekotlin.util.AppIconLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Date
import java.util.Locale

class ActivityMonitorAppsActivity : BaseActivity<ActivityFileListBinding>(ActivityFileListBinding::inflate) {
    private val b get() = binding
    private val dateFormatter by lazy { DateFormat.getMediumDateFormat(this) }
    private var openedAppDetails = false
    private var refreshJob: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Glide.with(this).load("file:///android_asset/ui/common/bg_main.webp").into(b.ivBg)
        b.tvTitle.text = getString(com.example.basekotlin.R.string.code_activity_monitor)
        b.tvCount.text = getString(com.example.basekotlin.R.string.apps_count, ActivityMonitorResults.apps.size)
        b.btnDelete.visibility = View.GONE
        b.btnSelectAll.visibility = View.GONE
        b.ivBack.tap { finish() }
        b.fileList.layoutManager = LinearLayoutManager(this)
        b.fileList.adapter = object : RecyclerView.Adapter<Holder>() {
            override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = Holder(
                ItemAppRowBinding.inflate(LayoutInflater.from(parent.context), parent, false)
            )

            override fun getItemCount() = ActivityMonitorResults.apps.size

            override fun onBindViewHolder(holder: Holder, position: Int) {
                val app = ActivityMonitorResults.apps[position]
                holder.b.tvName.text = app.label
                val minutes = app.foregroundMs / 60_000.0
                val duration = if (minutes < 60.0) {
                    getString(
                        com.example.basekotlin.R.string.duration_minutes,
                        String.format(Locale.getDefault(), "%.1f", minutes)
                    )
                } else {
                    getString(
                        com.example.basekotlin.R.string.duration_hours,
                        String.format(Locale.getDefault(), "%.1f", minutes / 60.0)
                    )
                }
                holder.b.tvDetails.text = getString(
                    com.example.basekotlin.R.string.activity_details,
                    dateFormatter.format(Date(app.lastLaunch)),
                    duration,
                    app.launches
                )
                holder.b.tvLastUsed.visibility = View.GONE
                AppIconLoader.load(lifecycleScope, holder.b.ivIcon, app.packageName)
                holder.b.root.tap {
                    openedAppDetails = true
                    startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${app.packageName}")))
                }
            }
        }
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
                b.tvCount.text = getString(com.example.basekotlin.R.string.apps_count, filtered.size)
                b.fileList.adapter?.notifyDataSetChanged()
            }
        }
    }

    private class Holder(val b: ItemAppRowBinding) : RecyclerView.ViewHolder(b.root)
}
