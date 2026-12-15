package com.example.basekotlin.ui.screenshot

import android.content.Intent
import android.media.MediaScannerConnection
import android.os.Bundle
import android.os.Environment
import android.view.View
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
import com.example.basekotlin.databinding.ActivitySimilarPhotosBinding
import com.example.basekotlin.dialog.delete.DeleteDialog
import com.example.basekotlin.ui.deleted_activity.DeletedActivity
import com.example.basekotlin.ui.screenshot.adapter.ScreenshotCleanerAdapter
import com.example.basekotlin.ui.result.FeatureResultActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ScreenshotCleanerActivity :
    BaseActivity<ActivitySimilarPhotosBinding>(ActivitySimilarPhotosBinding::inflate) {

    private val selected = mutableSetOf<String>()
    private var deleting = false
    private lateinit var adapter: ScreenshotCleanerAdapter
    private lateinit var glide: RequestManager
    private lateinit var thumbOptions: RequestOptions

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding.tvTitle.setText(R.string.screenshots)
        binding.btnSelectAll.visibility = View.GONE
        binding.ivBack.tap { finish() }

        glide = Glide.with(this)
        val thumbSizePx = (resources.displayMetrics.widthPixels / 3).coerceIn(180, 360)
        thumbOptions = RequestOptions()
            .override(thumbSizePx, thumbSizePx)
            .centerCrop()
            .format(DecodeFormat.PREFER_RGB_565)
            .diskCacheStrategy(DiskCacheStrategy.RESOURCE)
            .dontAnimate()

        adapter = ScreenshotCleanerAdapter(
            glide = glide,
            thumbOptions = thumbOptions,
            selected = selected,
            onSelectionChanged = ::renderSelection
        )
        val gridLayoutManager = GridLayoutManager(this, 3).apply {
            spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
                override fun getSpanSize(position: Int): Int = adapter.getSpanSize(position)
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
            recycledViewPool.setMaxRecycledViews(ScreenshotCleanerAdapter.TYPE_PHOTO, 36)
            recycledViewPool.setMaxRecycledViews(ScreenshotCleanerAdapter.TYPE_HEADER, 12)
            this.adapter = this@ScreenshotCleanerActivity.adapter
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

        binding.btnDelete.tap { confirmDelete() }
        binding.btnDelete.isEnabled = false

        lifecycleScope.launch {
            val builtRows = withContext(Dispatchers.Default) {
                val built = ArrayList<ScreenshotCleanerAdapter.GridRow>()
                val formatter = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault())
                var groupIdx = 0
                val byDate = ScreenshotScanResults.screenshots.groupBy { formatter.format(Date(it.modified)) }
                byDate.forEach { (date, group) ->
                    if (group.isEmpty()) return@forEach
                    val headerIndex = built.size
                    val groupPaths = group.map { it.path }.toSet()
                    built.add(
                        ScreenshotCleanerAdapter.GridRow.Header(
                            groupId = groupIdx++,
                            dateLabel = date,
                            paths = groupPaths
                        )
                    )
                    group.forEach { file ->
                        built.add(ScreenshotCleanerAdapter.GridRow.Photo(file, headerIndex = headerIndex))
                    }
                }
                built
            }
            (binding.rcvGroups.layoutManager as? GridLayoutManager)?.spanSizeLookup?.apply {
                invalidateSpanIndexCache()
                invalidateSpanGroupIndexCache()
            }
            adapter.submitRows(builtRows)
            renderSelection()
        }
    }

    private fun renderSelection() {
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
                this@ScreenshotCleanerActivity,
                deleted.map { it.first }.toTypedArray(),
                null,
                null
            )
            ScreenshotScanResults.screenshots = emptyList()
            startActivity(
                Intent(this@ScreenshotCleanerActivity, DeletedActivity::class.java)
                    .putExtra(FeatureResultActivity.EXTRA_SOURCE, FeatureResultActivity.SOURCE_SCREENSHOT)
                    .putExtra(FeatureResultActivity.EXTRA_FREED_BYTES, deleted.sumOf { it.second })
            )
            finish()
        }
    }

}
