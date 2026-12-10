package com.example.basekotlin.ui.main.tools

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.example.basekotlin.databinding.ActivityFileListBinding
import com.example.basekotlin.databinding.ItemPortStoreAppRowBinding

class StoreCheckAppsActivity : AppCompatActivity() {
    private lateinit var b: ActivityFileListBinding
    private lateinit var adapter: Adapter
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityFileListBinding.inflate(layoutInflater)
        setContentView(b.root)
        Glide.with(this).load("file:///android_asset/ui/common/bg_main.webp").into(b.ivBg)
        b.tvTitle.text = getString(com.example.basekotlin.R.string.port_code_store_check)
        b.btnDelete.visibility = View.GONE
        b.btnSelectAll.visibility = View.GONE
        b.btnBack.setOnClickListener { finish() }
        adapter = Adapter()
        b.fileList.layoutManager = LinearLayoutManager(this)
        b.fileList.adapter = adapter
        render()
    }
    override fun onResume() { super.onResume(); if (::adapter.isInitialized) render() }
    private fun render() {
        val ignored = getSharedPreferences("store_check", MODE_PRIVATE).getStringSet("ignored", emptySet()).orEmpty()
        StoreCheckResults.apps = StoreCheckResults.apps.filter { (_, pkg) ->
            pkg !in ignored && runCatching { packageManager.getPackageInfo(pkg, 0) }.isSuccess
        }
        b.tvCount.text = getString(com.example.basekotlin.R.string.port_apps_count, StoreCheckResults.apps.size)
        adapter.notifyDataSetChanged()
    }
    private inner class Adapter : RecyclerView.Adapter<Holder>() {
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder = Holder(
            ItemPortStoreAppRowBinding.inflate(LayoutInflater.from(parent.context), parent, false))
        override fun getItemCount() = StoreCheckResults.apps.size
        override fun onBindViewHolder(holder: Holder, position: Int) {
            val (label, pkg) = StoreCheckResults.apps[position]
            holder.b.tvName.text = label
            holder.b.ivIcon.setImageDrawable(runCatching { packageManager.getApplicationIcon(pkg) }.getOrNull())
            holder.b.btnDetails.setOnClickListener { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg"))) }
            holder.b.btnIgnore.setOnClickListener {
                val prefs = getSharedPreferences("store_check", MODE_PRIVATE)
                val old = prefs.getStringSet("ignored", emptySet()).orEmpty()
                prefs.edit().putStringSet("ignored", old + pkg).apply()
                render()
            }
        }
    }
    private class Holder(val b: ItemPortStoreAppRowBinding) : RecyclerView.ViewHolder(b.root)
}
