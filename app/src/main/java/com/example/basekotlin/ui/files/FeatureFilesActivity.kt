package com.example.basekotlin.ui.main.home

import android.content.Intent
import android.media.MediaScannerConnection
import android.os.Bundle
import android.os.Environment
import android.text.format.Formatter
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.PopupMenu
import android.widget.TextView
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.example.basekotlin.R
import com.example.basekotlin.base.BaseActivity
import com.example.basekotlin.base.tap
import com.example.basekotlin.data.files.FileScanResults
import com.example.basekotlin.data.files.StorageFile
import com.example.basekotlin.data.similar.ImageScanResults
import com.example.basekotlin.databinding.ActivityFileListBinding
import com.example.basekotlin.databinding.ItemFileEntryBinding
import com.example.basekotlin.dialog.delete.DeleteDialog
import com.example.basekotlin.ui.files.FileScanActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class FeatureFilesActivity : BaseActivity<ActivityFileListBinding>(ActivityFileListBinding::inflate) {

    private var mode: String = FileScanActivity.LARGE
    private var files: List<StorageFile> = emptyList()
    private var allFiles: List<StorageFile> = emptyList()
    private var groupStarts: Map<Int, Set<String>> = emptyMap()
    private var itemToGroupStart: Map<Int, Int> = emptyMap()
    private var typeIndex = 0
    private var sizeIndex = 0
    private var timeIndex = 0
    private val typeLabels by lazy { listOf(
        R.string.ui_all_types, R.string.filter_photo, R.string.filter_video,
        R.string.filter_audio, R.string.filter_app, R.string.filter_other
    ).map(::getString) }
    private val sizeLabels by lazy { listOf(
        R.string.ui_all_size, R.string.filter_10mb, R.string.filter_50mb,
        R.string.filter_100mb, R.string.filter_1gb
    ).map(::getString) }
    private val timeLabels by lazy { listOf(
        R.string.ui_all_time, R.string.filter_last_7_days, R.string.filter_last_30_days,
        R.string.filter_last_3_months, R.string.filter_last_6_months, R.string.filter_last_1_year
    ).map(::getString) }
    private val selected = mutableSetOf<String>()
    private var deleting = false
    private var filterJob: Job? = null
    private val thumbPx by lazy { (52 * resources.displayMetrics.density).toInt().coerceAtLeast(1) }
    private val photoExtensions = setOf("jpg", "png", "jpeg", "bmp", "heic", "cr2", "eps", "tif", "tiff", "svg", "nef", "gif", "psd", "raw", "webp")
    private val videoExtensions = setOf("mp4", "mkv", "avi", "mov", "qt", "rmvb", "swf", "flv", "3gp", "ts", "mpg", "mpeg", "m4v", "m2v", "f4v", "ogv", "3g2", "webm", "divx", "mts", "vob")
    private val audioExtensions = setOf("mp3", "wav", "flac", "m4a", "opus")
    private val appExtensions = setOf("apk", "apks", "xapk")
    private lateinit var adapter: FileAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Glide.with(this).load("file:///android_asset/ui/common/bg_main.webp").into(binding.ivBg)
        mode = intent.getStringExtra(FileScanActivity.EXTRA_MODE) ?: FileScanActivity.LARGE
        binding.tvTitle.setText(when (mode) {
            FileScanActivity.DUPLICATE -> R.string.duplicate_files
            FileScanActivity.SIMILAR -> R.string.similar_photos
            FileScanActivity.SCREENSHOT -> R.string.screenshots
            else -> R.string.large_files
        })
        files = when (mode) {
            FileScanActivity.DUPLICATE -> FileScanResults.duplicates.flatten()
            FileScanActivity.SIMILAR -> ImageScanResults.similar
            FileScanActivity.SCREENSHOT -> ImageScanResults.screenshots
            else -> FileScanResults.largeFiles
        }
        allFiles = files
        adapter = FileAdapter()
        binding.fileList.layoutManager = LinearLayoutManager(this)
        binding.fileList.itemAnimator = null
        binding.fileList.adapter = adapter
        if (mode == FileScanActivity.LARGE) {
            binding.layoutFilters.visibility = View.VISIBLE
            bindFilter(binding.chipType, typeLabels) { typeIndex = it; applyFilters() }
            bindFilter(binding.chipSize, sizeLabels) { sizeIndex = it; applyFilters() }
            bindFilter(binding.chipTime, timeLabels) { timeIndex = it; applyFilters() }
            applyFilters()
        } else {
            val (starts, parentMap) = buildGroupMaps(files)
            groupStarts = starts
            itemToGroupStart = parentMap
            renderCount()
        }
        binding.ivBack.tap { finish() }
        binding.btnSelectAll.tap {
            val visiblePaths = files.map { it.path }.toSet()
            if (selected.containsAll(visiblePaths)) selected.removeAll(visiblePaths)
            else selected.addAll(visiblePaths)
            adapter.notifyItemRangeChanged(0, files.size, PAYLOAD_CHECK)
            renderCount()
        }
        binding.btnDelete.tap { confirmDelete() }
    }

    private fun buildGroupMaps(targetFiles: List<StorageFile>): Pair<Map<Int, Set<String>>, Map<Int, Int>> {
        val starts = LinkedHashMap<Int, Set<String>>()
        val parentMap = HashMap<Int, Int>(targetFiles.size)
        if (mode == FileScanActivity.DUPLICATE) {
            var offset = 0
            FileScanResults.duplicates.forEach { group ->
                if (group.isNotEmpty()) {
                    starts[offset] = group.map { it.path }.toSet()
                    for (i in offset until offset + group.size) parentMap[i] = offset
                    offset += group.size
                }
            }
        } else if (mode == FileScanActivity.LARGE && targetFiles.isNotEmpty()) {
            starts[0] = targetFiles.map { it.path }.toSet()
            for (i in targetFiles.indices) parentMap[i] = 0
        }
        return starts to parentMap
    }

    private fun rebuildGroupMaps() {
        val (starts, parentMap) = buildGroupMaps(files)
        groupStarts = starts
        itemToGroupStart = parentMap
    }

    private fun renderCount() {
        binding.tvCount.text = getString(R.string.found_files, files.size)
        binding.tvNoData.visibility = if (files.isEmpty()) View.VISIBLE else View.GONE
        binding.btnSelectAll.visibility = if (files.isEmpty()) View.GONE else View.VISIBLE
        binding.ivSelectAll.setImageResource(
            if (files.isNotEmpty() && files.all { it.path in selected }) R.drawable.ic_opt_checkbox_checked
            else R.drawable.ic_opt_checkbox_blank
        )
        binding.btnDelete.isEnabled = selected.isNotEmpty() && !deleting
        binding.btnDelete.alpha = if (binding.btnDelete.isEnabled) 1f else .5f
        binding.btnDelete.text = if (selected.isEmpty()) getString(R.string.delete)
            else getString(R.string.delete_count, selected.size)
    }

    private fun bindFilter(chip: TextView, labels: List<String>, onSelected: (Int) -> Unit) {
        chip.tap { anchor ->
            PopupMenu(this, anchor).apply {
                labels.forEachIndexed { index, label -> menu.add(0, index, index, label) }
                setOnMenuItemClickListener { item ->
                    chip.text = labels[item.itemId]
                    onSelected(item.itemId)
                    true
                }
                show()
            }
        }
    }

    private fun applyFilters() {
        val snapshot = allFiles
        val currentType = typeIndex
        val currentSize = sizeIndex
        val currentTime = timeIndex
        filterJob?.cancel()
        filterJob = lifecycleScope.launch {
            val (filtered, maps, visiblePaths) = withContext(Dispatchers.Default) {
                val now = System.currentTimeMillis()
                val minSize = listOf(0L, 10_000_000L, 50_000_000L, 100_000_000L, 1_000_000_000L)[currentSize]
                val days = listOf<Long?>(null, 7, 30, 90, 180, 365)[currentTime]
                val result = snapshot.filter { file ->
                    val ext = file.name.substringAfterLast('.', "").lowercase()
                    val kind = when (ext) {
                        in photoExtensions -> 1
                        in videoExtensions -> 2
                        in audioExtensions -> 3
                        in appExtensions -> 4
                        else -> 5
                    }
                    (currentType == 0 || kind == currentType) && file.sizeBytes >= minSize &&
                        (days == null || now - file.modified <= days * 86_400_000L)
                }
                Triple(result, buildGroupMaps(result), result.map { it.path }.toSet())
            }
            files = filtered
            groupStarts = maps.first
            itemToGroupStart = maps.second
            selected.retainAll(visiblePaths)
            adapter.notifyDataSetChanged()
            renderCount()
        }
    }

    private fun confirmDelete() {
        if (selected.isEmpty() || deleting) return
        DeleteDialog(this, getString(R.string.delete_confirmation),
            getString(R.string.delete_confirmation_message)) { deleteSelected() }.show()
    }

    private fun deleteSelected() {
        if (deleting) return
        deleting = true
        val paths = selected.toSet()
        renderCount()
        lifecycleScope.launch {
            val deleted = withContext(Dispatchers.IO) {
                val root = Environment.getExternalStorageDirectory().canonicalFile
                paths.mapNotNull { path ->
                    val file = runCatching { File(path).canonicalFile }.getOrNull()
                    if (file != null && file.path.startsWith(root.path + File.separator) && file.isFile) {
                        val bytes = file.length()
                        if (file.delete()) path to bytes else null
                    } else null
                }
            }
            val deletedPaths = deleted.map { it.first }
            if (deletedPaths.isNotEmpty()) {
                MediaScannerConnection.scanFile(this@FeatureFilesActivity, deletedPaths.toTypedArray(), null, null)
            }
            val deletedSet = deletedPaths.toSet()
            allFiles = allFiles.filterNot { it.path in deletedSet }
            files = files.filterNot { it.path in deletedSet }
            selected.removeAll(deletedSet)
            deleting = false
            rebuildGroupMaps()
            adapter.notifyDataSetChanged()
            renderCount()
            if (deleted.isNotEmpty()) {
                if (mode == FileScanActivity.DUPLICATE) FileScanResults.duplicates = emptyList()
                else FileScanResults.largeFiles = emptyList()
                startActivity(Intent(this@FeatureFilesActivity, FeatureDeletedActivity::class.java)
                    .putExtra(FeatureResultActivity.EXTRA_SOURCE, mode)
                    .putExtra(FeatureResultActivity.EXTRA_FREED_BYTES, deleted.sumOf { it.second }))
                finish()
            }
        }
    }

    private inner class FileAdapter : RecyclerView.Adapter<FileAdapter.Holder>() {
        inner class Holder(val b: ItemFileEntryBinding) : RecyclerView.ViewHolder(b.root)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder = Holder(
            ItemFileEntryBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        )

        override fun getItemCount() = files.size

        override fun onBindViewHolder(holder: Holder, position: Int, payloads: MutableList<Any>) {
            if (payloads.isEmpty()) {
                onBindViewHolder(holder, position)
                return
            }
            bindSelection(holder, position, files[position])
        }

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val file = files[position]
            val extension = file.name.substringAfterLast('.', "").lowercase()
            val icon = when (extension) {
                in photoExtensions -> R.drawable.ic_file_photo
                in videoExtensions -> R.drawable.ic_file_video
                in audioExtensions -> R.drawable.ic_file_audio
                in appExtensions -> R.drawable.ic_file_app
                else -> R.drawable.ic_file_other
            }
            holder.b.ivIcon.setImageResource(icon)
            val showThumb = icon == R.drawable.ic_file_photo || icon == R.drawable.ic_file_video
            holder.b.ivThumb.visibility = if (showThumb) View.VISIBLE else View.GONE
            if (showThumb) {
                Glide.with(holder.b.ivThumb)
                    .load(file.file)
                    .override(thumbPx, thumbPx)
                    .diskCacheStrategy(DiskCacheStrategy.RESOURCE)
                    .centerCrop()
                    .into(holder.b.ivThumb)
            } else {
                Glide.with(holder.b.ivThumb).clear(holder.b.ivThumb)
            }
            holder.b.tvName.text = file.name
            holder.b.tvSize.text = Formatter.formatFileSize(this@FeatureFilesActivity, file.sizeBytes)
            bindSelection(holder, position, file)
            holder.b.groupHeader.tap {
                val startPos = holder.bindingAdapterPosition
                if (startPos == RecyclerView.NO_POSITION) return@tap
                val paths = groupStarts[startPos] ?: return@tap
                if (selected.containsAll(paths)) selected.removeAll(paths) else selected.addAll(paths)
                notifyItemRangeChanged(startPos, paths.size, PAYLOAD_CHECK)
                renderCount()
            }
            holder.b.fileCard.tap {
                val row = holder.bindingAdapterPosition
                if (row == RecyclerView.NO_POSITION) return@tap
                val clicked = files[row]
                if (!selected.add(clicked.path)) selected.remove(clicked.path)
                notifyItemChanged(row, PAYLOAD_CHECK)
                val headerPos = itemToGroupStart[row]
                if (headerPos != null && headerPos != row) {
                    notifyItemChanged(headerPos, PAYLOAD_CHECK)
                }
                renderCount()
            }
        }

        private fun bindSelection(holder: Holder, position: Int, file: StorageFile) {
            holder.b.ivCheck.setImageResource(
                if (file.path in selected) R.drawable.ic_opt_checkbox_checked
                else R.drawable.ic_opt_checkbox_blank
            )
            val groupPaths = groupStarts[position]
            holder.b.groupHeader.visibility = if (groupPaths == null) View.GONE else View.VISIBLE
            holder.b.ivGroupCheck.setImageResource(
                if (groupPaths != null && selected.containsAll(groupPaths)) R.drawable.ic_opt_checkbox_checked
                else R.drawable.ic_opt_checkbox_blank
            )
        }
    }

    companion object {
        private const val PAYLOAD_CHECK = "check"
    }
}
