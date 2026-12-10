package com.example.basekotlin.ui.main.tools

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.text.format.DateFormat
import android.view.View
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.example.basekotlin.databinding.ActivityFileListBinding
import com.example.basekotlin.databinding.ItemPortAppRowBinding
import java.util.Date
import java.util.Locale

class ActivityMonitorAppsActivity : AppCompatActivity() {
    private lateinit var b: ActivityFileListBinding
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityFileListBinding.inflate(layoutInflater)
        setContentView(b.root)
        Glide.with(this).load("file:///android_asset/ui/common/bg_main.webp").into(b.ivBg)
        b.tvTitle.text = getString(com.example.basekotlin.R.string.port_code_activity_monitor)
        b.tvCount.text = getString(com.example.basekotlin.R.string.port_apps_count, ActivityMonitorResults.apps.size)
        b.btnDelete.visibility = View.GONE
        b.btnSelectAll.visibility = View.GONE
        b.btnBack.setOnClickListener { finish() }
        b.fileList.layoutManager = LinearLayoutManager(this)
        b.fileList.adapter = object : RecyclerView.Adapter<Holder>() {
            override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = Holder(
                ItemPortAppRowBinding.inflate(LayoutInflater.from(parent.context), parent, false))
            override fun getItemCount() = ActivityMonitorResults.apps.size
            override fun onBindViewHolder(holder: Holder, position: Int) {
                val app = ActivityMonitorResults.apps[position]
                holder.b.tvName.text = app.label
                val minutes = app.foregroundMs / 60_000.0
                val duration = if (minutes < 60.0)
                    getString(com.example.basekotlin.R.string.port_duration_minutes,
                        String.format(Locale.getDefault(), "%.1f", minutes))
                else getString(com.example.basekotlin.R.string.port_duration_hours,
                    String.format(Locale.getDefault(), "%.1f", minutes / 60.0))
                holder.b.tvDetails.text = getString(com.example.basekotlin.R.string.port_activity_details,
                    DateFormat.getMediumDateFormat(this@ActivityMonitorAppsActivity).format(Date(app.lastLaunch)),
                    duration, app.launches)
                holder.b.tvLastUsed.visibility = View.GONE
                holder.b.ivIcon.setImageDrawable(runCatching { packageManager.getApplicationIcon(app.packageName) }.getOrNull())
                holder.b.root.setOnClickListener { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${app.packageName}"))) }
            }
        }
    }
    private class Holder(val b: ItemPortAppRowBinding) : RecyclerView.ViewHolder(b.root)
}
