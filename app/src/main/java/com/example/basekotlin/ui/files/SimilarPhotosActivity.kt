package com.example.basekotlin.ui.main.home

import android.content.Intent
import android.media.MediaScannerConnection
import android.os.Bundle
import android.os.Environment
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.example.basekotlin.R
import com.example.basekotlin.base.BaseActivity
import com.example.basekotlin.base.tap
import com.example.basekotlin.data.files.StorageFile
import com.example.basekotlin.data.similar.ImageScanResults
import com.example.basekotlin.databinding.ActivitySimilarPhotosBinding
import com.example.basekotlin.databinding.ItemSimilarGroupBinding
import com.example.basekotlin.databinding.ItemSimilarPhotoBinding
import com.example.basekotlin.dialog.delete.DeleteDialog
import com.example.basekotlin.ui.files.FileScanActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class SimilarPhotosActivity : BaseActivity<ActivitySimilarPhotosBinding>(ActivitySimilarPhotosBinding::inflate) {
    private val b get() = binding
    private var groups: List<List<StorageFile>> = emptyList()
    private var labels: List<String> = emptyList()
    private var screenshotMode = false
    private val selected = mutableSetOf<String>()
    private var deleting = false
    private lateinit var adapter: GroupAdapter
    private val sharedPhotoPool = RecyclerView.RecycledViewPool()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Glide.with(this).load("file:///android_asset/ui/common/bg_main.webp").into(b.ivBg)
        screenshotMode = intent.getStringExtra(FileScanActivity.EXTRA_MODE) == FileScanActivity.SCREENSHOT
        b.tvTitle.setText(if (screenshotMode) R.string.screenshots else R.string.similar_photos)
        b.ivBack.tap { finish() }
        adapter = GroupAdapter()
        b.rcvGroups.layoutManager = LinearLayoutManager(this)
        b.rcvGroups.adapter = adapter
        b.btnSelectAll.tap {
            val all = groups.flatten().map { it.path }.toSet()
            if (selected.containsAll(all)) selected.clear() else selected.addAll(all)
            adapter.notifyItemRangeChanged(0, groups.size, PAYLOAD_SELECTION)
            renderSelection()
        }
        b.btnDelete.tap { confirmDelete() }

        lifecycleScope.launch {
            val (loadedGroups, loadedLabels) = withContext(Dispatchers.Default) {
                if (screenshotMode) {
                    val formatter = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault())
                    val byDate = ImageScanResults.screenshots.groupBy { formatter.format(Date(it.modified)) }
                    byDate.values.toList() to byDate.keys.toList()
                } else {
                    val sim = ImageScanResults.similarGroups
                    sim to sim.indices.map { getString(R.string.select_all_photos, sim[it].size) }
                }
            }
            groups = loadedGroups
            labels = loadedLabels
            adapter.notifyDataSetChanged()
            renderSelection()
        }
    }

    private fun renderSelection() {
        val count = groups.sumOf { it.size }
        b.tvSelectAll.text = getString(R.string.select_all_count, count)
        b.tvFound.text = getString(R.string.found_photos, count)
        b.ivSelectAll.setImageResource(
            if (count > 0 && selected.size == count) R.drawable.ic_check_box_checked
            else R.drawable.ic_check_box_blank
        )
        b.btnDelete.isEnabled = selected.isNotEmpty() && !deleting
        b.btnDelete.alpha = if (b.btnDelete.isEnabled) 1f else .5f
        b.btnDelete.text = if (selected.isEmpty()) getString(R.string.delete)
            else getString(R.string.delete_count, selected.size)
    }

    private fun confirmDelete() {
        if (selected.isEmpty() || deleting) return
        DeleteDialog(this, getString(R.string.delete_confirmation),
            getString(R.string.delete_confirmation_message)) { deleteSelected() }.show()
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
            MediaScannerConnection.scanFile(
                this@SimilarPhotosActivity,
                deleted.map { it.first }.toTypedArray(),
                null,
                null
            )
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
        inner class Holder(val b: ItemSimilarGroupBinding) : RecyclerView.ViewHolder(b.root) {
            val photoAdapter = PhotoAdapter()

            init {
                b.rcvPhotos.layoutManager = GridLayoutManager(this@SimilarPhotosActivity, 3)
                b.rcvPhotos.setRecycledViewPool(sharedPhotoPool)
                b.rcvPhotos.itemAnimator = null
                b.rcvPhotos.adapter = photoAdapter
            }
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = Holder(
            ItemSimilarGroupBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        )

        override fun getItemCount() = groups.size

        override fun onBindViewHolder(holder: Holder, position: Int, payloads: MutableList<Any>) {
            if (payloads.isEmpty()) {
                onBindViewHolder(holder, position)
                return
            }
            val group = groups[position]
            holder.b.ivSelectGroup.setImageResource(
                if (group.all { it.path in selected }) R.drawable.ic_check_box_checked
                else R.drawable.ic_check_box_blank
            )
            if (PAYLOAD_SELECTION in payloads) {
                holder.photoAdapter.notifyItemRangeChanged(0, group.size, PAYLOAD_SELECTION)
            }
        }

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val group = groups[position]
            holder.b.tvGroup.text = if (screenshotMode) {
                getString(R.string.select_all_group, labels[position])
            } else {
                labels[position]
            }
            holder.b.ivSelectGroup.setImageResource(
                if (group.all { it.path in selected }) R.drawable.ic_check_box_checked
                else R.drawable.ic_check_box_blank
            )
            holder.b.btnSelectGroup.tap {
                val pos = holder.bindingAdapterPosition
                if (pos == RecyclerView.NO_POSITION) return@tap
                val currentGroup = groups[pos]
                if (currentGroup.all { it.path in selected }) {
                    selected.removeAll(currentGroup.map { it.path }.toSet())
                } else {
                    selected.addAll(currentGroup.map { it.path })
                }
                notifyItemChanged(pos, PAYLOAD_SELECTION)
                renderSelection()
            }
            holder.photoAdapter.bindGroup(group, position)
        }
    }

    private inner class PhotoAdapter : RecyclerView.Adapter<PhotoAdapter.Holder>() {
        private var group: List<StorageFile> = emptyList()
        private var groupIndex: Int = 0

        fun bindGroup(newGroup: List<StorageFile>, newGroupIndex: Int) {
            group = newGroup
            groupIndex = newGroupIndex
            notifyDataSetChanged()
        }

        inner class Holder(val b: ItemSimilarPhotoBinding) : RecyclerView.ViewHolder(b.root)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = Holder(
            ItemSimilarPhotoBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        )

        override fun getItemCount() = group.size

        override fun onBindViewHolder(holder: Holder, position: Int, payloads: MutableList<Any>) {
            if (payloads.isEmpty()) {
                onBindViewHolder(holder, position)
                return
            }
            val file = group[position]
            holder.b.ivCheck.setImageResource(
                if (file.path in selected) R.drawable.ic_check_box_checked
                else R.drawable.ic_check_box_blank
            )
        }

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val file = group[position]
            Glide.with(holder.b.ivPhoto).load(file.file).centerCrop().into(holder.b.ivPhoto)
            holder.b.tvBadge.visibility = if (!screenshotMode && position == 0) View.VISIBLE else View.GONE
            holder.b.ivCheck.setImageResource(
                if (file.path in selected) R.drawable.ic_check_box_checked
                else R.drawable.ic_check_box_blank
            )
            holder.b.root.tap {
                val pos = holder.bindingAdapterPosition
                if (pos == RecyclerView.NO_POSITION) return@tap
                val clicked = group[pos]
                if (!selected.add(clicked.path)) selected.remove(clicked.path)
                notifyItemChanged(pos, PAYLOAD_SELECTION)
                adapter.notifyItemChanged(groupIndex, PAYLOAD_HEADER_ONLY)
                renderSelection()
            }
        }
    }

    companion object {
        private const val PAYLOAD_SELECTION = "selection"
        private const val PAYLOAD_HEADER_ONLY = "header_only"
    }
}
