package com.example.basekotlin.ui.similar

import android.content.Intent
import android.media.MediaScannerConnection
import android.os.Bundle
import android.os.Environment
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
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
import com.example.basekotlin.databinding.ActivitySimilarPhotosBinding
import com.example.basekotlin.dialog.delete.DeleteDialog
import com.example.basekotlin.ui.result.FeatureResultActivity
import com.example.basekotlin.ui.similar.adapter.SimilarPhotosAdapter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class SimilarPhotosActivity :
    BaseActivity<ActivitySimilarPhotosBinding>(ActivitySimilarPhotosBinding::inflate) {

    private var allPaths: Set<String> = emptySet()
    private var totalPhotos = 0
    private val selected = mutableSetOf<String>()
    private var deleting = false
    private lateinit var adapter: SimilarPhotosAdapter
    private lateinit var glide: RequestManager
    private lateinit var thumbOptions: RequestOptions

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding.tvTitle.setText(R.string.similar_photos)
        binding.ivBack.tap { finish() }

        glide = Glide.with(this)
        val thumbSizePx = (resources.displayMetrics.widthPixels / 3).coerceIn(180, 360)
        thumbOptions = RequestOptions()
            .override(thumbSizePx, thumbSizePx)
            .centerCrop()
            .format(DecodeFormat.PREFER_RGB_565)
            .diskCacheStrategy(DiskCacheStrategy.RESOURCE)
            .dontAnimate()

        adapter = SimilarPhotosAdapter(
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
            recycledViewPool.setMaxRecycledViews(SimilarPhotosAdapter.TYPE_PHOTO, 36)
            recycledViewPool.setMaxRecycledViews(SimilarPhotosAdapter.TYPE_HEADER, 12)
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
            adapter.notifySelectionChanged()
            renderSelection()
        }
        binding.btnDelete.tap { confirmDelete() }
        binding.btnDelete.isEnabled = false

        lifecycleScope.launch {
            val (builtRows, paths, count) = withContext(Dispatchers.Default) {
                val built = ArrayList<SimilarPhotosAdapter.GridRow>()
                val pathSet = HashSet<String>()
                var photoCount = 0
                var groupIdx = 0
                SimilarPhotoResults.similarGroups.forEach { group ->
                    if (group.isEmpty()) return@forEach
                    val headerIndex = built.size
                    val groupPaths = group.map { it.path }.toSet()
                    pathSet.addAll(groupPaths)
                    built.add(
                        SimilarPhotosAdapter.GridRow.Header(
                            groupId = groupIdx++,
                            label = getString(R.string.select_all),
                            paths = groupPaths
                        )
                    )
                    group.forEachIndexed { idx, file ->
                        built.add(
                            SimilarPhotosAdapter.GridRow.Photo(
                                file = file,
                                isBest = idx == 0,
                                headerIndex = headerIndex
                            )
                        )
                    }
                    photoCount += group.size
                }
                Triple(built, pathSet, photoCount)
            }
            allPaths = paths
            totalPhotos = count
            (binding.rcvGroups.layoutManager as? GridLayoutManager)?.spanSizeLookup?.apply {
                invalidateSpanIndexCache()
                invalidateSpanGroupIndexCache()
            }
            adapter.submitRows(builtRows)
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
                    ForegroundColorSpan(
                        ContextCompat.getColor(this@SimilarPhotosActivity, R.color.orange_normal)
                    ),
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
            SimilarPhotoResults.similar = emptyList()
            SimilarPhotoResults.similarGroups = emptyList()
            startActivity(
                Intent(this@SimilarPhotosActivity, FeatureResultActivity::class.java)
                    .putExtra(FeatureResultActivity.EXTRA_SOURCE, FeatureResultActivity.SOURCE_SIMILAR)
                    .putExtra(FeatureResultActivity.EXTRA_FREED_BYTES, deleted.sumOf { it.second })
            )
            finish()
        }
    }

}
