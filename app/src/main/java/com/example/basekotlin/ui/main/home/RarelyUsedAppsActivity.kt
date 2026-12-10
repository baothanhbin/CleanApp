package com.example.basekotlin.ui.main.home

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.example.basekotlin.R
import com.example.basekotlin.data.apps.RarelyUsedApp
import com.example.basekotlin.databinding.ActivityFileListBinding
import com.example.basekotlin.databinding.ItemPortAppRowBinding

class RarelyUsedAppsActivity : AppCompatActivity() {
    private lateinit var binding: ActivityFileListBinding
    private var apps: List<RarelyUsedApp> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityFileListBinding.inflate(layoutInflater)
        setContentView(binding.root)
        Glide.with(this).load("file:///android_asset/ui/common/bg_main.webp").into(binding.ivBg)
        binding.tvTitle.setText(R.string.port_home_rarely_used)
        binding.btnBack.setOnClickListener { finish() }
        binding.btnDelete.visibility = android.view.View.GONE
        binding.btnSelectAll.visibility = android.view.View.GONE
        binding.fileList.layoutManager = LinearLayoutManager(this)
        binding.fileList.adapter = AppAdapter()
        render()
    }

    override fun onResume() { super.onResume(); if (::binding.isInitialized) render() }

    private fun render() {
        apps = RarelyUsedResults.apps.filter { runCatching { packageManager.getPackageInfo(it.packageName, 0) }.isSuccess }
        binding.tvCount.text = getString(R.string.port_found_apps, apps.size)
        binding.fileList.adapter?.notifyDataSetChanged()
    }

    private inner class AppAdapter : RecyclerView.Adapter<AppAdapter.Holder>() {
        inner class Holder(val b: ItemPortAppRowBinding) : RecyclerView.ViewHolder(b.root)
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = Holder(
            ItemPortAppRowBinding.inflate(LayoutInflater.from(parent.context), parent, false))
        override fun getItemCount() = apps.size
        override fun onBindViewHolder(holder: Holder, position: Int) {
            val app = apps[position]
            holder.b.tvName.text = app.label
            holder.b.tvDetails.text = getString(R.string.port_unused_days, app.unusedDays)
            holder.b.ivIcon.setImageDrawable(runCatching {
                packageManager.getApplicationIcon(app.packageName)
            }.getOrNull())
            holder.b.root.setOnClickListener {
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${app.packageName}")))
            }
        }
    }
}
