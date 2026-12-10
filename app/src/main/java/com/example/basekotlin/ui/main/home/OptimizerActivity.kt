package com.example.basekotlin.ui.main.home

import android.content.Intent
import android.os.Bundle
import android.os.Build
import android.provider.MediaStore
import android.app.Activity
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import android.text.format.Formatter
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.PopupMenu
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.example.basekotlin.R
import com.example.basekotlin.data.optimizer.OptimizerItem
import com.example.basekotlin.data.optimizer.OptimizerKind
import com.example.basekotlin.data.optimizer.OptimizerQuality
import com.example.basekotlin.data.optimizer.OptimizerResolution
import com.example.basekotlin.data.optimizer.OptimizerSaveMode
import com.example.basekotlin.data.optimizer.OptimizerScanner
import com.example.basekotlin.databinding.ActivityOptimizerSelectBinding
import com.example.basekotlin.databinding.ItemPortOptimizerThumbBinding
import com.example.basekotlin.dialog.delete.DeleteDialog
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class OptimizerActivity : AppCompatActivity() {
    private lateinit var binding: ActivityOptimizerSelectBinding
    private var kind = OptimizerKind.PHOTO
    private var items: List<OptimizerItem> = emptyList()
    private var allItems: List<OptimizerItem> = emptyList()
    private var groupStarts: Map<Int, Pair<String, Set<String>>> = emptyMap()
    private var filterIndex = 0
    private val selected = mutableSetOf<String>()
    private lateinit var adapter: ItemAdapter
    private var compressing = false
    private var deleting = false
    private var openedPreview = false
    private val deleteLauncher = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) afterDelete()
        deleting = false
        renderSelection()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityOptimizerSelectBinding.inflate(layoutInflater)
        setContentView(binding.root)
        kind = if (intent.getBooleanExtra(EXTRA_VIDEO, false)) OptimizerKind.VIDEO else OptimizerKind.PHOTO
        Glide.with(this).load("file:///android_asset/ui/common/bg_main.webp").into(binding.ivBg)
        binding.tvTitle.setText(if (kind == OptimizerKind.PHOTO) R.string.port_optimizer_photos else R.string.port_optimizer_videos)
        binding.btnBack.setOnClickListener { finish() }
        binding.chipFilter.setOnClickListener { anchor ->
            val labels = if (kind == OptimizerKind.PHOTO)
                listOf(R.string.port_ui_all_size, R.string.port_filter_1mb, R.string.port_filter_5mb, R.string.port_filter_10mb).map(::getString)
            else listOf(R.string.port_ui_all_size, R.string.port_filter_5mb, R.string.port_filter_10mb, R.string.port_filter_50mb).map(::getString)
            PopupMenu(this, anchor).apply {
                labels.forEachIndexed { index, label -> menu.add(0, index, index, label) }
                setOnMenuItemClickListener { item ->
                    filterIndex = item.itemId
                    binding.chipFilter.text = labels[filterIndex]
                    applyFilter()
                    true
                }
                show()
            }
        }
        adapter = ItemAdapter()
        binding.mediaList.layoutManager = LinearLayoutManager(this)
        binding.mediaList.adapter = adapter
        binding.btnSelectAll.setOnClickListener {
            if (items.all { it.path in selected }) selected.removeAll(items.map { it.path }.toSet())
            else selected.addAll(items.map { it.path })
            adapter.notifyDataSetChanged()
            renderSelection()
        }
        binding.btnCompress.setOnClickListener {
            if (selected.isEmpty()) return@setOnClickListener
            OptimizerSelection.kind = kind
            OptimizerSelection.items = allItems.filter { it.path in selected }
            openedPreview = true
            startActivity(Intent(this, OptimizerCompressActivity::class.java))
        }
        binding.btnDelete.setOnClickListener { confirmDelete() }
        binding.tvCount.setText(R.string.port_home_scanning)
        binding.btnCompress.isEnabled = false
        lifecycleScope.launch {
            allItems = if (OptimizerScanResults.kind == kind) OptimizerScanResults.items
                else OptimizerScanner.scan(this@OptimizerActivity, kind)
            applyFilter()
        }
    }

    override fun onResume() {
        super.onResume()
        if (openedPreview && ::binding.isInitialized) {
            openedPreview = false
            lifecycleScope.launch {
                val refreshed = OptimizerScanner.scan(this@OptimizerActivity, kind)
                if (refreshed.map { it.path to it.sizeBytes } != allItems.map { it.path to it.sizeBytes }) {
                    selected.clear()
                }
                allItems = refreshed
                applyFilter()
            }
        }
    }

    private fun applyFilter() {
        val edges = if (kind == OptimizerKind.PHOTO) listOf(1_000_000L, 5_000_000L, 10_000_000L, Long.MAX_VALUE)
            else listOf(5_000_000L, 10_000_000L, 50_000_000L, Long.MAX_VALUE)
        val min = if (filterIndex == 0) 0L else edges[filterIndex - 1]
        val max = if (filterIndex == 0) Long.MAX_VALUE else edges[filterIndex]
        items = allItems.filter { it.sizeBytes >= min && it.sizeBytes < max }
        selected.retainAll(items.map { it.path }.toSet())
        val formatter = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault())
        var offset = 0
        groupStarts = buildMap {
            items.groupBy { formatter.format(Date(it.added)) }.forEach { (date, group) ->
                put(offset, date to group.map { it.path }.toSet())
                offset += group.size
            }
        }
        adapter.notifyDataSetChanged()
        renderSelection()
    }

    private fun renderSelection() {
        binding.tvCount.text = getString(R.string.port_found_selected,
            getString(R.string.port_found_files, items.size), selected.size)
        binding.btnCompress.isEnabled = selected.isNotEmpty() && !compressing
        binding.btnCompress.alpha = if (binding.btnCompress.isEnabled) 1f else .5f
        binding.btnDelete.isEnabled = selected.isNotEmpty() && !compressing && !deleting
        binding.btnDelete.alpha = if (binding.btnDelete.isEnabled) 1f else .5f
    }

    private fun confirmDelete() {
        if (selected.isEmpty() || deleting) return
        DeleteDialog(this, getString(R.string.port_delete_confirmation),
            getString(R.string.port_delete_confirmation_message)) { deleteSelected() }.show()
    }

    private fun deleteSelected() {
        if (deleting) return
        val chosen = allItems.filter { it.path in selected }
        if (chosen.isEmpty()) return
        deleting = true
        renderSelection()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val pending = MediaStore.createDeleteRequest(contentResolver, chosen.map { it.uri })
            deleteLauncher.launch(IntentSenderRequest.Builder(pending.intentSender).build())
        } else {
            lifecycleScope.launch {
                chosen.forEach { runCatching { contentResolver.delete(it.uri, null, null) } }
                afterDelete()
                deleting = false
                renderSelection()
            }
        }
    }

    private fun afterDelete() {
        val deleted = allItems.filter { it.path in selected && !java.io.File(it.path).exists() }
        if (deleted.isEmpty()) return
        selected.clear()
        startActivity(Intent(this, FeatureDeletedActivity::class.java))
        finish()
    }

    private inner class ItemAdapter : RecyclerView.Adapter<ItemAdapter.Holder>() {
        inner class Holder(val binding: ItemPortOptimizerThumbBinding) : RecyclerView.ViewHolder(binding.root)
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = Holder(
            ItemPortOptimizerThumbBinding.inflate(LayoutInflater.from(parent.context), parent, false))
        override fun getItemCount() = items.size
        override fun onBindViewHolder(holder: Holder, position: Int) {
            val item = items[position]
            holder.binding.tvName.text = item.name
            holder.binding.tvSize.text = Formatter.formatFileSize(this@OptimizerActivity, item.sizeBytes)
            Glide.with(holder.binding.ivThumb).load(item.uri).centerCrop().into(holder.binding.ivThumb)
            holder.binding.checkBox.setOnCheckedChangeListener(null)
            holder.binding.checkBox.isChecked = item.path in selected
            holder.binding.checkBox.setOnCheckedChangeListener { _, checked ->
                if (checked) selected.add(item.path) else selected.remove(item.path)
                adapter.notifyDataSetChanged()
                renderSelection()
            }
            val group = groupStarts[position]
            holder.binding.groupHeader.visibility = if (group == null) android.view.View.GONE else android.view.View.VISIBLE
            if (group != null) {
                holder.binding.tvGroupDate.text = group.first
                holder.binding.ivGroupCheck.setImageResource(if (selected.containsAll(group.second))
                    R.drawable.ic_check_box_checked else R.drawable.ic_check_box_blank)
                holder.binding.groupHeader.setOnClickListener {
                    if (selected.containsAll(group.second)) selected.removeAll(group.second)
                    else selected.addAll(group.second)
                    adapter.notifyDataSetChanged()
                    renderSelection()
                }
            }
            holder.binding.ivThumb.setOnClickListener {
                startActivity(Intent(this@OptimizerActivity, OptimizerInfoActivity::class.java)
                    .putExtra(OptimizerInfoActivity.EXTRA_PATH, item.path))
            }
        }
    }

    companion object { const val EXTRA_VIDEO = "EXTRA_OPTIMIZER_VIDEO" }
}
