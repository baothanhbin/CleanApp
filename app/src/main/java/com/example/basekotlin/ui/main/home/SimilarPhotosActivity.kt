package com.example.basekotlin.ui.main.home

import android.content.Intent
import android.media.MediaScannerConnection
import android.os.Bundle
import android.os.Environment
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.example.basekotlin.R
import com.example.basekotlin.data.files.StorageFile
import com.example.basekotlin.data.similar.ImageScanResults
import com.example.basekotlin.databinding.ActivitySimilarPhotosBinding
import com.example.basekotlin.databinding.ItemPortSimilarGroupBinding
import com.example.basekotlin.databinding.ItemPortSimilarPhotoBinding
import com.example.basekotlin.dialog.delete.DeleteDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class SimilarPhotosActivity : AppCompatActivity() {
    private lateinit var b: ActivitySimilarPhotosBinding
    private var groups: List<List<StorageFile>> = emptyList()
    private var labels: List<String> = emptyList()
    private var screenshotMode = false
    private val selected = mutableSetOf<String>()
    private var deleting = false
    private lateinit var adapter: GroupAdapter
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivitySimilarPhotosBinding.inflate(layoutInflater)
        setContentView(b.root)
        Glide.with(this).load("file:///android_asset/ui/common/bg_main.webp").into(b.ivBg)
        screenshotMode = intent.getStringExtra(FileScanActivity.EXTRA_MODE) == FileScanActivity.SCREENSHOT
        b.tvTitle.setText(if (screenshotMode) com.example.basekotlin.R.string.port_screenshots
            else com.example.basekotlin.R.string.port_similar_photos)
        if (screenshotMode) {
            val formatter = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault())
            val byDate = ImageScanResults.screenshots.groupBy { formatter.format(Date(it.modified)) }
            labels = byDate.keys.toList()
            groups = byDate.values.toList()
        } else {
            groups = ImageScanResults.similarGroups
            labels = groups.indices.map { getString(R.string.port_select_all_photos, groups[it].size) }
        }
        b.btnBack.setOnClickListener { finish() }
        adapter = GroupAdapter()
        b.rcvGroups.layoutManager = LinearLayoutManager(this)
        b.rcvGroups.adapter = adapter
        b.btnSelectAll.setOnClickListener {
            val all = groups.flatten().map { it.path }.toSet()
            if (selected.containsAll(all)) selected.clear() else selected.addAll(all)
            adapter.notifyDataSetChanged()
            renderSelection()
        }
        b.btnDelete.setOnClickListener { confirmDelete() }
        renderSelection()
    }
    private fun renderSelection() {
        val count = groups.sumOf { it.size }
        b.tvSelectAll.text = getString(com.example.basekotlin.R.string.port_select_all_count, count)
        b.tvFound.text = getString(R.string.port_found_photos, count)
        b.ivSelectAll.setImageResource(if (count > 0 && selected.size == count) R.drawable.ic_check_box_checked else R.drawable.ic_check_box_blank)
        b.btnDelete.isEnabled = selected.isNotEmpty() && !deleting
        b.btnDelete.alpha = if (b.btnDelete.isEnabled) 1f else .5f
        b.btnDelete.text = if (selected.isEmpty()) getString(R.string.delete)
            else getString(R.string.port_delete_count, selected.size)
    }
    private fun confirmDelete() {
        if (selected.isEmpty() || deleting) return
        DeleteDialog(this, getString(R.string.port_delete_confirmation),
            getString(R.string.port_delete_confirmation_message)) { deleteSelected() }.show()
    }
    private fun deleteSelected() {
        if (deleting) return
        deleting = true
        renderSelection()
        val paths = selected.toSet()
        lifecycleScope.launch {
            val deleted = withContext(Dispatchers.IO) {
                val root = Environment.getExternalStorageDirectory().canonicalFile
                paths.mapNotNull { path ->
                    val file = runCatching { File(path).canonicalFile }.getOrNull()
                    if (file != null && file.path.startsWith(root.path + File.separator) && file.isFile) {
                        val bytes = file.length()
                        if (file.delete()) file.path to bytes else null
                    } else null
                }
            }
            if (deleted.isEmpty()) {
                deleting = false
                renderSelection()
                return@launch
            }
            MediaScannerConnection.scanFile(this@SimilarPhotosActivity, deleted.map { it.first }.toTypedArray(), null, null)
            if (screenshotMode) ImageScanResults.screenshots = emptyList()
            else {
                ImageScanResults.similar = emptyList()
                ImageScanResults.similarGroups = emptyList()
            }
            startActivity(Intent(this@SimilarPhotosActivity, FeatureDeletedActivity::class.java)
                .putExtra(FeatureResultActivity.EXTRA_SOURCE, if (screenshotMode) FileScanActivity.SCREENSHOT else FileScanActivity.SIMILAR)
                .putExtra(FeatureResultActivity.EXTRA_FREED_BYTES, deleted.sumOf { it.second }))
            finish()
        }
    }
    private inner class GroupAdapter : RecyclerView.Adapter<GroupAdapter.Holder>() {
        inner class Holder(val b: ItemPortSimilarGroupBinding) : RecyclerView.ViewHolder(b.root)
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = Holder(
            ItemPortSimilarGroupBinding.inflate(LayoutInflater.from(parent.context), parent, false))
        override fun getItemCount() = groups.size
        override fun onBindViewHolder(holder: Holder, position: Int) {
            val group = groups[position]
            holder.b.tvGroup.text = if (screenshotMode) getString(R.string.port_select_all_group, labels[position])
                else labels[position]
            holder.b.ivSelectGroup.setImageResource(if (group.all { it.path in selected }) R.drawable.ic_check_box_checked else R.drawable.ic_check_box_blank)
            holder.b.btnSelectGroup.setOnClickListener {
                if (group.all { it.path in selected }) selected.removeAll(group.map { it.path }.toSet())
                else selected.addAll(group.map { it.path })
                notifyItemChanged(position)
                renderSelection()
            }
            holder.b.rcvPhotos.layoutManager = GridLayoutManager(this@SimilarPhotosActivity, 3)
            holder.b.rcvPhotos.adapter = PhotoAdapter(group, position)
        }
    }
    private inner class PhotoAdapter(val group: List<StorageFile>, val groupIndex: Int) : RecyclerView.Adapter<PhotoAdapter.Holder>() {
        inner class Holder(val b: ItemPortSimilarPhotoBinding) : RecyclerView.ViewHolder(b.root)
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = Holder(
            ItemPortSimilarPhotoBinding.inflate(LayoutInflater.from(parent.context), parent, false))
        override fun getItemCount() = group.size
        override fun onBindViewHolder(holder: Holder, position: Int) {
            val file = group[position]
            Glide.with(holder.b.ivPhoto).load(file.file).centerCrop().into(holder.b.ivPhoto)
            holder.b.tvBadge.visibility = if (!screenshotMode && position == 0) android.view.View.VISIBLE else android.view.View.GONE
            holder.b.ivCheck.setImageResource(if (file.path in selected) R.drawable.ic_check_box_checked else R.drawable.ic_check_box_blank)
            holder.b.root.setOnClickListener {
                if (!selected.add(file.path)) selected.remove(file.path)
                notifyItemChanged(position)
                adapter.notifyItemChanged(groupIndex)
                renderSelection()
            }
        }
    }
}
