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

    private sealed class GridRow {
        data class Header(val label: String, val paths: Set<String>) : GridRow()
        data class Photo(val file: StorageFile, val isBest: Boolean, val headerIndex: Int) : GridRow()
    }

    private val b get() = binding
    private var rows: List<GridRow> = emptyList()
    private var allPaths: Set<String> = emptySet()
    private var totalPhotos = 0
    private var screenshotMode = false
    private val selected = mutableSetOf<String>()
    private var deleting = false
    private lateinit var adapter: FlatGridAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Glide.with(this).load("file:///android_asset/ui/common/bg_main.webp").into(b.ivBg)
        screenshotMode = intent.getStringExtra(FileScanActivity.EXTRA_MODE) == FileScanActivity.SCREENSHOT
        b.tvTitle.setText(if (screenshotMode) R.string.screenshots else R.string.similar_photos)
        b.ivBack.tap { finish() }

        adapter = FlatGridAdapter()
        val gridLayoutManager = GridLayoutManager(this, 3).apply {
            spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
                override fun getSpanSize(position: Int): Int {
                    return if (rows.getOrNull(position) is GridRow.Header) 3 else 1
                }
            }
        }
        b.rcvGroups.layoutManager = gridLayoutManager
        b.rcvGroups.itemAnimator = null
        b.rcvGroups.adapter = adapter

        b.btnSelectAll.tap {
            if (allPaths.isEmpty()) return@tap
            if (selected.containsAll(allPaths)) selected.clear() else selected.addAll(allPaths)
            adapter.notifyItemRangeChanged(0, rows.size, PAYLOAD_SELECTION)
            renderSelection()
        }
        b.btnDelete.tap { confirmDelete() }

        lifecycleScope.launch {
            val (builtRows, paths, count) = withContext(Dispatchers.Default) {
                val built = ArrayList<GridRow>()
                val pathSet = HashSet<String>()
                var photoCount = 0
                if (screenshotMode) {
                    val formatter = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault())
                    val byDate = ImageScanResults.screenshots.groupBy { formatter.format(Date(it.modified)) }
                    byDate.forEach { (date, group) ->
                        if (group.isEmpty()) return@forEach
                        val headerIndex = built.size
                        val groupPaths = group.map { it.path }.toSet()
                        pathSet.addAll(groupPaths)
                        built.add(GridRow.Header(getString(R.string.select_all_group, date), groupPaths))
                        group.forEach { file ->
                            built.add(GridRow.Photo(file, isBest = false, headerIndex = headerIndex))
                        }
                        photoCount += group.size
                    }
                } else {
                    ImageScanResults.similarGroups.forEach { group ->
                        if (group.isEmpty()) return@forEach
                        val headerIndex = built.size
                        val groupPaths = group.map { it.path }.toSet()
                        pathSet.addAll(groupPaths)
                        built.add(GridRow.Header(getString(R.string.select_all_photos, group.size), groupPaths))
                        group.forEachIndexed { idx, file ->
                            built.add(GridRow.Photo(file, isBest = idx == 0, headerIndex = headerIndex))
                        }
                        photoCount += group.size
                    }
                }
                Triple(built, pathSet, photoCount)
            }
            rows = builtRows
            allPaths = paths
            totalPhotos = count
            adapter.notifyDataSetChanged()
            renderSelection()
        }
    }

    private fun renderSelection() {
        b.tvSelectAll.text = getString(R.string.select_all_count, totalPhotos)
        b.tvFound.text = getString(R.string.found_photos, totalPhotos)
        b.ivSelectAll.setImageResource(
            if (totalPhotos > 0 && selected.size == totalPhotos) R.drawable.ic_opt_checkbox_checked
            else R.drawable.ic_opt_checkbox_blank
        )
        b.btnDelete.isEnabled = selected.isNotEmpty() && !deleting
        b.btnDelete.alpha = if (b.btnDelete.isEnabled) 1f else .5f
        b.btnDelete.text = if (selected.isEmpty()) getString(R.string.delete)
        else getString(R.string.delete_count, selected.size)
    }

    private fun confirmDelete() {
        if (selected.isEmpty() || deleting) return
        DeleteDialog(
            this,
            getString(R.string.delete_confirmation),
            getString(R.string.delete_confirmation_message)
        ) { deleteSelected() }.show()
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
            startActivity(
                Intent(this@SimilarPhotosActivity, FeatureDeletedActivity::class.java)
                    .putExtra(
                        FeatureResultActivity.EXTRA_SOURCE,
                        if (screenshotMode) FileScanActivity.SCREENSHOT else FileScanActivity.SIMILAR
                    )
                    .putExtra(FeatureResultActivity.EXTRA_FREED_BYTES, deleted.sumOf { it.second })
            )
            finish()
        }
    }

    private inner class FlatGridAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

        inner class HeaderHolder(val b: ItemSimilarGroupBinding) : RecyclerView.ViewHolder(b.root)
        inner class PhotoHolder(val b: ItemSimilarPhotoBinding) : RecyclerView.ViewHolder(b.root)

        override fun getItemViewType(position: Int): Int {
            return if (rows[position] is GridRow.Header) TYPE_HEADER else TYPE_PHOTO
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val inflater = LayoutInflater.from(parent.context)
            return if (viewType == TYPE_HEADER) {
                HeaderHolder(ItemSimilarGroupBinding.inflate(inflater, parent, false))
            } else {
                PhotoHolder(ItemSimilarPhotoBinding.inflate(inflater, parent, false))
            }
        }

        override fun getItemCount() = rows.size

        override fun onBindViewHolder(
            holder: RecyclerView.ViewHolder,
            position: Int,
            payloads: MutableList<Any>
        ) {
            if (payloads.isEmpty()) {
                onBindViewHolder(holder, position)
                return
            }
            when (val row = rows[position]) {
                is GridRow.Header -> bindHeaderCheck(holder as HeaderHolder, row)
                is GridRow.Photo -> bindPhotoCheck(holder as PhotoHolder, row)
            }
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            when (val row = rows[position]) {
                is GridRow.Header -> {
                    val h = holder as HeaderHolder
                    h.b.tvGroup.text = row.label
                    bindHeaderCheck(h, row)
                    h.b.btnSelectGroup.tap {
                        val pos = h.bindingAdapterPosition
                        if (pos == RecyclerView.NO_POSITION) return@tap
                        val currentHeader = rows.getOrNull(pos) as? GridRow.Header ?: return@tap
                        if (selected.containsAll(currentHeader.paths)) {
                            selected.removeAll(currentHeader.paths)
                        } else {
                            selected.addAll(currentHeader.paths)
                        }
                        notifyItemRangeChanged(pos, currentHeader.paths.size + 1, PAYLOAD_SELECTION)
                        renderSelection()
                    }
                }

                is GridRow.Photo -> {
                    val p = holder as PhotoHolder
                    Glide.with(p.b.ivPhoto).load(row.file.file).centerCrop().into(p.b.ivPhoto)
                    p.b.tvBadge.visibility = if (row.isBest) View.VISIBLE else View.GONE
                    bindPhotoCheck(p, row)
                    p.b.root.tap {
                        val pos = p.bindingAdapterPosition
                        if (pos == RecyclerView.NO_POSITION) return@tap
                        val currentRow = rows.getOrNull(pos) as? GridRow.Photo ?: return@tap
                        val path = currentRow.file.path
                        if (!selected.add(path)) selected.remove(path)
                        notifyItemChanged(pos, PAYLOAD_SELECTION)
                        notifyItemChanged(currentRow.headerIndex, PAYLOAD_SELECTION)
                        renderSelection()
                    }
                }
            }
        }

        private fun bindHeaderCheck(holder: HeaderHolder, header: GridRow.Header) {
            holder.b.ivSelectGroup.setImageResource(
                if (header.paths.isNotEmpty() && selected.containsAll(header.paths)) R.drawable.ic_opt_checkbox_checked
                else R.drawable.ic_opt_checkbox_blank
            )
        }

        private fun bindPhotoCheck(holder: PhotoHolder, photo: GridRow.Photo) {
            holder.b.ivCheck.setImageResource(
                if (photo.file.path in selected) R.drawable.ic_opt_checkbox_checked
                else R.drawable.ic_opt_checkbox_blank
            )
        }
    }

    companion object {
        private const val PAYLOAD_SELECTION = "selection"
        private const val TYPE_HEADER = 0
        private const val TYPE_PHOTO = 1
    }
}
