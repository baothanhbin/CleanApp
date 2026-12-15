package com.example.basekotlin.ui.largefile

import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.media.MediaScannerConnection
import android.os.Bundle
import android.os.Environment
import android.view.View
import android.view.ViewGroup
import android.widget.PopupWindow
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.basekotlin.R
import com.example.basekotlin.base.BaseActivity
import com.example.basekotlin.base.tap
import com.example.basekotlin.data.files.StorageFile
import com.example.basekotlin.databinding.ActivityFileListBinding
import com.example.basekotlin.dialog.delete.DeleteDialog
import com.example.basekotlin.ui.deleted_activity.DeletedActivity
import com.example.basekotlin.ui.largefile.adapter.LargeFilesAdapter
import com.example.basekotlin.ui.result.FeatureResultActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class LargeFilesActivity :
    BaseActivity<ActivityFileListBinding>(ActivityFileListBinding::inflate) {

    private var files: List<StorageFile> = emptyList()
    private var allFiles: List<StorageFile> = emptyList()
    private var typeIndex = 0
    private var sizeIndex = 0
    private var timeIndex = 0
    private val typeLabels by lazy {
        listOf(
            R.string.ui_all_types, R.string.filter_photo, R.string.filter_video,
            R.string.filter_audio, R.string.filter_app, R.string.filter_other
        ).map(::getString)
    }
    private val sizeLabels by lazy {
        listOf(
            R.string.ui_all_size, R.string.filter_10mb, R.string.filter_50mb,
            R.string.filter_100mb, R.string.filter_1gb
        ).map(::getString)
    }
    private val timeLabels by lazy {
        listOf(
            R.string.ui_all_time, R.string.filter_last_7_days, R.string.filter_last_30_days,
            R.string.filter_last_3_months, R.string.filter_last_6_months, R.string.filter_last_1_year
        ).map(::getString)
    }
    private val selected = mutableSetOf<String>()
    private var deleting = false
    private var filterJob: Job? = null
    private var filterPopup: PopupWindow? = null
    private lateinit var adapter: LargeFilesAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding.tvTitle.setText(R.string.large_files_title)
        binding.tvCount.visibility = View.GONE
        binding.btnSelectAll.visibility = View.GONE
        binding.layoutFilters.visibility = View.VISIBLE

        allFiles = LargeFileResults.largeFiles
        files = allFiles

        adapter = LargeFilesAdapter(this, selected, ::renderState)
        binding.fileList.layoutManager = LinearLayoutManager(this)
        binding.fileList.itemAnimator = null
        binding.fileList.adapter = adapter

        bindFilter(binding.chipType, typeLabels, { typeIndex }) { typeIndex = it; applyFilters() }
        bindFilter(binding.chipSize, sizeLabels, { sizeIndex }) { sizeIndex = it; applyFilters() }
        bindFilter(binding.chipTime, timeLabels, { timeIndex }) { timeIndex = it; applyFilters() }
        applyFilters()

        binding.ivBack.tap { finish() }
        binding.btnDelete.tap { confirmDelete() }
    }

    private fun renderState() {
        binding.tvNoData.visibility = if (files.isEmpty()) View.VISIBLE else View.GONE
        binding.btnDelete.isEnabled = selected.isNotEmpty() && !deleting
        binding.btnDelete.text = if (selected.isEmpty()) getString(R.string.delete)
        else getString(R.string.delete_count, selected.size)
    }

    override fun onDestroy() {
        filterPopup?.dismiss()
        filterPopup = null
        super.onDestroy()
    }

    private fun bindFilter(
        chip: TextView,
        labels: List<String>,
        currentIndex: () -> Int,
        onSelected: (Int) -> Unit
    ) {
        chip.tap {
            showFilterPopup(chip, labels, currentIndex(), onSelected)
        }
    }

    private fun showFilterPopup(
        chip: TextView,
        labels: List<String>,
        selectedIndex: Int,
        onSelected: (Int) -> Unit
    ) {
        if (filterPopup?.isShowing == true) {
            filterPopup?.dismiss()
            return
        }
        val popupView = layoutInflater.inflate(R.layout.popup_large_filter, null)
        val density = resources.displayMetrics.density
        val activeColor = ContextCompat.getColor(this, R.color.orange_normal)
        val normalColor = 0xFF2C2830.toInt()
        val activeFont = ResourcesCompat.getFont(this, R.font.plus_jakarta_sans_semibold)
        val normalFont = ResourcesCompat.getFont(this, R.font.plus_jakarta_sans_medium)

        val popup = PopupWindow(
            popupView,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            true
        ).apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            isOutsideTouchable = true
            setOnDismissListener {
                chip.setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, R.drawable.ic_arrow_down, 0)
                filterPopup = null
            }
        }

        val optionViews = listOf<TextView>(
            popupView.findViewById(R.id.tvOption0),
            popupView.findViewById(R.id.tvOption1),
            popupView.findViewById(R.id.tvOption2),
            popupView.findViewById(R.id.tvOption3),
            popupView.findViewById(R.id.tvOption4),
            popupView.findViewById(R.id.tvOption5)
        )
        val dividers = listOf<View>(
            popupView.findViewById(R.id.divider1),
            popupView.findViewById(R.id.divider2),
            popupView.findViewById(R.id.divider3),
            popupView.findViewById(R.id.divider4),
            popupView.findViewById(R.id.divider5)
        )

        optionViews.forEachIndexed { index, itemView ->
            val label = labels.getOrNull(index)
            if (label == null) {
                itemView.visibility = View.GONE
                if (index > 0) dividers[index - 1].visibility = View.GONE
                return@forEachIndexed
            }
            itemView.visibility = View.VISIBLE
            if (index > 0) dividers[index - 1].visibility = View.VISIBLE
            val selectedItem = index == selectedIndex
            itemView.text = label
            itemView.setTextColor(if (selectedItem) activeColor else normalColor)
            itemView.typeface = if (selectedItem) activeFont else normalFont
            itemView.setOnClickListener {
                chip.text = label
                if (selectedIndex != index) {
                    onSelected(index)
                }
                popup.dismiss()
            }
        }

        filterPopup = popup
        chip.setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, R.drawable.ic_arrow_up, 0)
        popup.showAsDropDown(chip, -(12 * density).toInt(), -(4 * density).toInt())
    }

    private fun applyFilters() {
        val snapshot = allFiles
        val currentType = typeIndex
        val currentSize = sizeIndex
        val currentTime = timeIndex
        filterJob?.cancel()
        filterJob = lifecycleScope.launch {
            val (filtered, visiblePaths) = withContext(Dispatchers.Default) {
                val now = System.currentTimeMillis()
                val minSize = listOf(0L, 10_000_000L, 50_000_000L, 100_000_000L, 1_000_000_000L)[currentSize]
                val days = listOf<Long?>(null, 7, 30, 90, 180, 365)[currentTime]
                val result = snapshot.filter { file ->
                    val ext = file.name.substringAfterLast('.', "").lowercase()
                    val kind = when (ext) {
                        in LargeFilesAdapter.PHOTO_EXTENSIONS -> 1
                        in LargeFilesAdapter.VIDEO_EXTENSIONS -> 2
                        in LargeFilesAdapter.AUDIO_EXTENSIONS -> 3
                        in LargeFilesAdapter.APP_EXTENSIONS -> 4
                        else -> 5
                    }
                    (currentType == 0 || kind == currentType) && file.sizeBytes >= minSize &&
                        (days == null || now - file.modified <= days * 86_400_000L)
                }
                result to result.map { it.path }.toSet()
            }
            files = filtered
            selected.retainAll(visiblePaths)
            adapter.submitFiles(files)
            renderState()
        }
    }

    private fun confirmDelete() {
        if (selected.isEmpty() || deleting) return
        DeleteDialog(this) { deleteSelected() }.show()
    }

    private fun deleteSelected() {
        if (deleting) return
        deleting = true
        val paths = selected.toSet()
        renderState()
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
                MediaScannerConnection.scanFile(
                    this@LargeFilesActivity,
                    deletedPaths.toTypedArray(),
                    null,
                    null
                )
            }
            val deletedSet = deletedPaths.toSet()
            allFiles = allFiles.filterNot { it.path in deletedSet }
            files = files.filterNot { it.path in deletedSet }
            selected.removeAll(deletedSet)
            deleting = false
            adapter.submitFiles(files)
            renderState()
            if (deleted.isNotEmpty()) {
                LargeFileResults.largeFiles = emptyList()
                startActivity(
                    Intent(this@LargeFilesActivity, DeletedActivity::class.java)
                        .putExtra(FeatureResultActivity.EXTRA_SOURCE, FeatureResultActivity.SOURCE_LARGE)
                        .putExtra(FeatureResultActivity.EXTRA_FREED_BYTES, deleted.sumOf { it.second })
                )
                finish()
            }
        }
    }

}
