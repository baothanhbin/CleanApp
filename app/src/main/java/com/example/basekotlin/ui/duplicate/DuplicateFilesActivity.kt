package com.example.basekotlin.ui.duplicate

import android.content.Intent
import android.media.MediaScannerConnection
import android.os.Bundle
import android.os.Environment
import android.view.View
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.basekotlin.R
import com.example.basekotlin.base.BaseActivity
import com.example.basekotlin.base.tap
import com.example.basekotlin.data.files.StorageFile
import com.example.basekotlin.databinding.ActivityFileListBinding
import com.example.basekotlin.dialog.delete.DeleteDialog
import com.example.basekotlin.ui.deleted_activity.DeletedActivity
import com.example.basekotlin.ui.duplicate.adapter.DuplicateFilesAdapter
import com.example.basekotlin.ui.result.FeatureResultActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class DuplicateFilesActivity :
    BaseActivity<ActivityFileListBinding>(ActivityFileListBinding::inflate) {

    private var groups: List<List<StorageFile>> = emptyList()
    private var files: List<StorageFile> = emptyList()
    private val selected = mutableSetOf<String>()
    private var deleting = false
    private lateinit var adapter: DuplicateFilesAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding.tvTitle.setText(R.string.duplicate_files)
        binding.tvCount.visibility = View.GONE
        binding.btnSelectAll.visibility = View.GONE
        binding.layoutFilters.visibility = View.GONE

        groups = DuplicateFileResults.duplicates
            .filter { it.isNotEmpty() }
            .sortedWith(
                compareBy<List<StorageFile>> { groupPriority(it) }
                    .thenByDescending { group -> group.sumOf { it.sizeBytes } }
            )
        files = groups.flatten()

        adapter = DuplicateFilesAdapter(this, selected, ::renderState)
        binding.fileList.layoutManager = LinearLayoutManager(this)
        binding.fileList.itemAnimator = null
        binding.fileList.adapter = adapter
        submitAdapterData()
        renderState()

        binding.ivBack.tap { finish() }
        binding.btnDelete.tap { confirmDelete() }
    }

    private fun groupPriority(group: List<StorageFile>): Int {
        val ext = group.firstOrNull()?.name?.substringAfterLast('.', "")?.lowercase().orEmpty()
        return when (ext) {
            in DuplicateFilesAdapter.AUDIO_EXTENSIONS -> 0
            in DuplicateFilesAdapter.APP_EXTENSIONS -> 1
            else -> 2
        }
    }

    private fun submitAdapterData() {
        val starts = LinkedHashMap<Int, Set<String>>()
        val parentMap = HashMap<Int, Int>(files.size)
        var offset = 0
        groups.forEach { group ->
            if (group.isNotEmpty()) {
                starts[offset] = group.map { it.path }.toSet()
                for (i in offset until offset + group.size) parentMap[i] = offset
                offset += group.size
            }
        }
        adapter.submitData(files, starts, parentMap)
    }

    private fun renderState() {
        binding.tvNoData.visibility = if (files.isEmpty()) View.VISIBLE else View.GONE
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
                    this@DuplicateFilesActivity, deletedPaths.toTypedArray(), null, null
                )
            }
            val deletedSet = deletedPaths.toSet()
            groups = groups.map { group -> group.filterNot { it.path in deletedSet } }
                .filter { it.isNotEmpty() }
            files = groups.flatten()
            selected.removeAll(deletedSet)
            deleting = false
            submitAdapterData()
            renderState()
            if (deleted.isNotEmpty()) {
                DuplicateFileResults.duplicates = emptyList()
                startActivity(
                    Intent(this@DuplicateFilesActivity, DeletedActivity::class.java).putExtra(
                            FeatureResultActivity.EXTRA_SOURCE,
                            FeatureResultActivity.SOURCE_DUPLICATE
                        ).putExtra(
                            FeatureResultActivity.EXTRA_FREED_BYTES, deleted.sumOf { it.second })
                )
                finish()
            }
        }
    }

}
