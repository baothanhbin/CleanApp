package com.example.basekotlin.ui.main.tools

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
import com.example.basekotlin.base.BaseActivity
import com.example.basekotlin.base.tap
import com.example.basekotlin.databinding.ActivityFileListBinding
import com.example.basekotlin.databinding.ItemStoreAppRowBinding
import com.example.basekotlin.util.AppIconLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class StoreCheckAppsActivity : BaseActivity<ActivityFileListBinding>(ActivityFileListBinding::inflate) {
    private val b get() = binding
    private lateinit var adapter: Adapter
    private var renderJob: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Glide.with(this).load("file:///android_asset/ui/common/bg_main.webp").into(b.ivBg)
        b.tvTitle.text = getString(com.example.basekotlin.R.string.code_store_check)
        b.btnDelete.visibility = View.GONE
        b.btnSelectAll.visibility = View.GONE
        b.ivBack.tap { finish() }
        adapter = Adapter()
        b.fileList.layoutManager = LinearLayoutManager(this)
        b.fileList.adapter = adapter
        render()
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
            b.tvCount.text = getString(com.example.basekotlin.R.string.apps_count, filtered.size)
            adapter.notifyDataSetChanged()
        }
    }

    private inner class Adapter : RecyclerView.Adapter<Holder>() {
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder = Holder(
            ItemStoreAppRowBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        )

        override fun getItemCount() = StoreCheckResults.apps.size

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val (label, pkg) = StoreCheckResults.apps[position]
            holder.b.tvName.text = label
            AppIconLoader.load(lifecycleScope, holder.b.ivIcon, pkg)
            holder.b.btnDetails.tap {
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg")))
            }
            holder.b.btnIgnore.tap {
                val prefs = getSharedPreferences("store_check", MODE_PRIVATE)
                val old = prefs.getStringSet("ignored", emptySet()).orEmpty()
                prefs.edit().putStringSet("ignored", old + pkg).apply()
                render()
            }
        }
    }

    private class Holder(val b: ItemStoreAppRowBinding) : RecyclerView.ViewHolder(b.root)
}
