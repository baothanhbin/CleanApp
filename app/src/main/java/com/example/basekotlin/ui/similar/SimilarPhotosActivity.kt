package com.example.basekotlin.ui.similar

import android.content.Intent
import android.graphics.Typeface
import android.media.MediaScannerConnection
import android.os.Bundle
import android.os.Environment
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.bumptech.glide.RequestManager
import com.bumptech.glide.load.DecodeFormat
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.bumptech.glide.request.RequestOptions
import com.example.basekotlin.R
import com.example.basekotlin.base.BaseActivity
import com.example.basekotlin.base.tap
import com.example.basekotlin.data.files.StorageFile
import com.example.basekotlin.data.similar.ImageScanResults
import com.example.basekotlin.databinding.ActivitySimilarPhotosBinding
import com.example.basekotlin.databinding.ItemSimilarFooterBinding
import com.example.basekotlin.databinding.ItemSimilarGroupBinding
import com.example.basekotlin.databinding.ItemSimilarPhotoBinding
import com.example.basekotlin.dialog.delete.DeleteDialog
import com.example.basekotlin.ui.deleted_activity.DeletedActivity
import com.example.basekotlin.ui.files.FeatureResultActivity
import com.example.basekotlin.ui.files.FileScanActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class SimilarPhotosActivity :
    BaseActivity<ActivitySimilarPhotosBinding>(ActivitySimilarPhotosBinding::inflate) {

    private sealed class GridRow {
        data class Header(val groupId: Int, val label: String, val paths: Set<String>) : GridRow()
        data class Photo(val file: StorageFile, val isBest: Boolean, val headerIndex: Int) : GridRow()
        data class Footer(val totalCount: Int) : GridRow()
    }

    private var rows: List<GridRow> = emptyList()
    private var allPaths: Set<String> = emptySet()
    private var totalPhotos = 0
    private var screenshotMode = false
    private val selected = mutableSetOf<String>()
    private var deleting = false
    private lateinit var adapter: FlatGridAdapter
    private lateinit var glide: RequestManager
    private lateinit var thumbOptions: RequestOptions

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        screenshotMode = intent.getStringExtra(FileScanActivity.EXTRA_MODE) == FileScanActivity.SCREENSHOT
        binding.tvTitle.setText(if (screenshotMode) R.string.screenshots else R.string.similar_photos)
        binding.ivBack.tap { finish() }

        glide = Glide.with(this)
        val thumbSizePx = (resources.displayMetrics.widthPixels / 3).coerceIn(180, 360)
        thumbOptions = RequestOptions()
            .override(thumbSizePx, thumbSizePx)
            .centerCrop()
            .format(DecodeFormat.PREFER_RGB_565)
            .diskCacheStrategy(DiskCacheStrategy.RESOURCE)
            .dontAnimate()

        adapter = FlatGridAdapter().apply { setHasStableIds(true) }
        val gridLayoutManager = GridLayoutManager(this, 3).apply {
            spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
                override fun getSpanSize(position: Int): Int {
                    return when (rows.getOrNull(position)) {
                        is GridRow.Header, is GridRow.Footer -> 3
                        else -> 1
                    }
                }
            }.apply {
                isSpanIndexCacheEnabled = true
                isSpanGroupIndexCacheEnabled = true
            }
        }
        binding.rcvGroups.apply {
            layoutManager = gridLayoutManager
            itemAnimator = null
            setHasFixedSize(true)
            setItemViewCacheSize(24)
            recycledViewPool.setMaxRecycledViews(TYPE_PHOTO, 36)
            recycledViewPool.setMaxRecycledViews(TYPE_HEADER, 12)
            this.adapter = this@SimilarPhotosActivity.adapter
            addOnScrollListener(object : RecyclerView.OnScrollListener() {
                override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                    if (newState == RecyclerView.SCROLL_STATE_SETTLING) {
                        glide.pauseRequests()
                    } else if (glide.isPaused) {
                        glide.resumeRequests()
                    }
                }
            })
        }

        binding.btnSelectAll.tap {
            if (allPaths.isEmpty()) return@tap
            if (selected.containsAll(allPaths)) selected.clear() else selected.addAll(allPaths)
            adapter.notifyItemRangeChanged(0, rows.size, PAYLOAD_SELECTION)
            renderSelection()
        }
        binding.btnDelete.tap { confirmDelete() }
        binding.btnDelete.isEnabled = false

        lifecycleScope.launch {
            val (builtRows, paths, count) = withContext(Dispatchers.Default) {
                val built = ArrayList<GridRow>()
                val pathSet = HashSet<String>()
                var photoCount = 0
                var groupIdx = 0
                if (screenshotMode) {
                    val formatter = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault())
                    val byDate = ImageScanResults.screenshots.groupBy { formatter.format(Date(it.modified)) }
                    byDate.forEach { (date, group) ->
                        if (group.isEmpty()) return@forEach
                        val headerIndex = built.size
                        val groupPaths = group.map { it.path }.toSet()
                        pathSet.addAll(groupPaths)
                        built.add(
                            GridRow.Header(
                                groupId = groupIdx++,
                                label = getString(R.string.select_all_group, date),
                                paths = groupPaths
                            )
                        )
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
                        built.add(
                            GridRow.Header(
                                groupId = groupIdx++,
                                label = getString(R.string.select_all),
                                paths = groupPaths
                            )
                        )
                        group.forEachIndexed { idx, file ->
                            built.add(GridRow.Photo(file, isBest = idx == 0, headerIndex = headerIndex))
                        }
                        photoCount += group.size
                    }
                }
                if (photoCount > 0) {
                    built.add(GridRow.Footer(photoCount))
                }
                Triple(built, pathSet, photoCount)
            }
            rows = builtRows
            allPaths = paths
            totalPhotos = count
            (binding.rcvGroups.layoutManager as? GridLayoutManager)?.spanSizeLookup?.apply {
                invalidateSpanIndexCache()
                invalidateSpanGroupIndexCache()
            }
            adapter.notifyDataSetChanged()
            renderSelection()
        }
    }

    private fun renderSelection() {
        val countStr = totalPhotos.toString()
        val selectAllLabel = getString(R.string.select_all_count, totalPhotos)
        binding.tvSelectAll.text = SpannableString(selectAllLabel).apply {
            val start = selectAllLabel.lastIndexOf(countStr)
            if (start >= 0) {
                setSpan(
                    ForegroundColorSpan(ContextCompat.getColor(this@SimilarPhotosActivity, R.color.orange_normal)),
                    start,
                    start + countStr.length,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )
            }
        }
        binding.ivSelectAll.setImageResource(
            if (totalPhotos > 0 && selected.size == totalPhotos) R.drawable.ic_opt_checkbox_checked
            else R.drawable.ic_opt_checkbox_blank
        )
        binding.btnDelete.isEnabled = selected.isNotEmpty() && !deleting
        binding.btnDelete.text = if (selected.isEmpty()) getString(R.string.delete)
        else getString(R.string.delete_count, selected.size)
    }

    private fun confirmDelete() {
        if (selected.isEmpty() || deleting) return
        DeleteDialog(this) { deleteSelected() }.show()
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
                Intent(this@SimilarPhotosActivity, DeletedActivity::class.java)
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

        inner class HeaderHolder(val b: ItemSimilarGroupBinding) : RecyclerView.ViewHolder(b.root) {
            init {
                b.btnSelectGroup.tap {
                    val pos = bindingAdapterPosition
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
        }

        inner class PhotoHolder(val b: ItemSimilarPhotoBinding) : RecyclerView.ViewHolder(b.root) {
            init {
                b.root.tap {
                    val pos = bindingAdapterPosition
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

        inner class FooterHolder(val b: ItemSimilarFooterBinding) : RecyclerView.ViewHolder(b.root)

        override fun getItemId(position: Int): Long {
            return when (val row = rows[position]) {
                is GridRow.Header -> ("H:" + row.groupId).hashCode().toLong()
                is GridRow.Photo -> row.file.path.hashCode().toLong()
                is GridRow.Footer -> -1L
            }
        }

        override fun getItemViewType(position: Int): Int {
            return when (rows[position]) {
                is GridRow.Header -> TYPE_HEADER
                is GridRow.Photo -> TYPE_PHOTO
                is GridRow.Footer -> TYPE_FOOTER
            }
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val inflater = LayoutInflater.from(parent.context)
            return when (viewType) {
                TYPE_HEADER -> HeaderHolder(ItemSimilarGroupBinding.inflate(inflater, parent, false))
                TYPE_FOOTER -> FooterHolder(ItemSimilarFooterBinding.inflate(inflater, parent, false))
                else -> PhotoHolder(ItemSimilarPhotoBinding.inflate(inflater, parent, false))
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
                is GridRow.Footer -> Unit
            }
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            when (val row = rows[position]) {
                is GridRow.Header -> {
                    val h = holder as HeaderHolder
                    h.b.tvGroup.text = row.label
                    bindHeaderCheck(h, row)
                }

                is GridRow.Photo -> {
                    val p = holder as PhotoHolder
                    glide.load(row.file.file)
                        .apply(thumbOptions)
                        .into(p.b.ivPhoto)
                    p.b.tvBadge.visibility = if (row.isBest) View.VISIBLE else View.GONE
                    bindPhotoCheck(p, row)
                }

                is GridRow.Footer -> {
                    val f = holder as FooterHolder
                    val countStr = row.totalCount.toString()
                    val label = getString(R.string.found_photo_files, row.totalCount)
                    f.b.tvFound.text = SpannableString(label).apply {
                        val start = label.indexOf(countStr)
                        if (start >= 0) {
                            val end = start + countStr.length
                            setSpan(
                                ForegroundColorSpan(
                                    ContextCompat.getColor(this@SimilarPhotosActivity, R.color.orange_normal)
                                ),
                                start,
                                end,
                                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                            )
                            setSpan(StyleSpan(Typeface.BOLD), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                            setSpan(RelativeSizeSpan(1.14f), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                        }
                    }
                }
            }
        }

        override fun onViewRecycled(holder: RecyclerView.ViewHolder) {
            if (holder is PhotoHolder) {
                glide.clear(holder.b.ivPhoto)
            }
            super.onViewRecycled(holder)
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
        private const val TYPE_FOOTER = 2
    }
}
