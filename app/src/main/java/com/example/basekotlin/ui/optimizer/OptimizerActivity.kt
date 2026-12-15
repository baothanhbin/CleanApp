package com.example.basekotlin.ui.optimizer

import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.text.SpannableString
import android.text.Spanned
import android.text.format.Formatter
import android.text.style.ForegroundColorSpan
import android.view.View
import android.view.ViewGroup
import android.widget.PopupWindow
import android.widget.TextView
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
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
import com.example.basekotlin.data.optimizer.OptimizerItem
import com.example.basekotlin.data.optimizer.OptimizerKind
import com.example.basekotlin.data.optimizer.OptimizerScanner
import com.example.basekotlin.databinding.ActivityOptimizerBinding
import com.example.basekotlin.dialog.delete.DeleteDialog
import com.example.basekotlin.ui.deleted_activity.DeletedActivity
import com.example.basekotlin.ui.optimizer.adapter.OptimizerAdapter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class OptimizerActivity :
    BaseActivity<ActivityOptimizerBinding>(ActivityOptimizerBinding::inflate) {

    private var kind = OptimizerKind.PHOTO
    private var items: List<OptimizerItem> = emptyList()
    private var allItems: List<OptimizerItem> = emptyList()
    private var filterIndex = 0
    private val selected = mutableSetOf<String>()
    private lateinit var adapter: OptimizerAdapter
    private lateinit var glide: RequestManager
    private lateinit var thumbOptions: RequestOptions
    private var compressing = false
    private var deleting = false
    private var openedPreview = false
    private var filterJob: Job? = null
    private var filterPopup: PopupWindow? = null

    private val deleteLauncher =
        registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
            if (result.resultCode == RESULT_OK) {
                lifecycleScope.launch {
                    afterDelete()
                    deleting = false
                    renderSelection()
                }
            } else {
                deleting = false
                renderSelection()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        kind = if (intent.getBooleanExtra(
                EXTRA_VIDEO, false
            )
        ) OptimizerKind.VIDEO else OptimizerKind.PHOTO
        binding.tvTitle.setText(if (kind == OptimizerKind.PHOTO) R.string.optimizer_photos else R.string.optimizer_videos)
        binding.ivBack.tap { finish() }
        binding.chipFilter.tap { anchor ->
            val labels = if (kind == OptimizerKind.PHOTO) listOf(
                R.string.ui_all_size, R.string.filter_1mb, R.string.filter_5mb, R.string.filter_10mb
            ).map(::getString)
            else listOf(
                R.string.ui_all_size,
                R.string.filter_5mb,
                R.string.filter_10mb,
                R.string.filter_50mb
            ).map(::getString)
            showFilterPopup(anchor ?: binding.chipFilter, labels)
        }
        glide = Glide.with(this)
        val thumbSizePx = (resources.displayMetrics.widthPixels / 3).coerceIn(180, 360)
        thumbOptions = RequestOptions()
            .override(thumbSizePx, thumbSizePx)
            .centerCrop()
            .format(DecodeFormat.PREFER_RGB_565)
            .diskCacheStrategy(DiskCacheStrategy.RESOURCE)
            .dontAnimate()
            .let { opts -> if (kind == OptimizerKind.VIDEO) opts.frame(0L) else opts }

        adapter = OptimizerAdapter(
            glide = glide,
            thumbOptions = thumbOptions,
            selected = selected,
            onItemClick = { item ->
                startActivity(
                    Intent(this, OptimizerInfoActivity::class.java).putExtra(
                        OptimizerInfoActivity.EXTRA_PATH,
                        item.path
                    )
                )
            },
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
        binding.mediaList.apply {
            layoutManager = gridLayoutManager
            itemAnimator = null
            setHasFixedSize(true)
            setItemViewCacheSize(24)
            recycledViewPool.setMaxRecycledViews(OptimizerAdapter.TYPE_MEDIA, 36)
            recycledViewPool.setMaxRecycledViews(OptimizerAdapter.TYPE_HEADER, 12)
            this.adapter = this@OptimizerActivity.adapter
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
            val allPaths = items.map { it.path }.toSet()
            if (allPaths.isEmpty()) return@tap
            if (selected.containsAll(allPaths)) selected.removeAll(allPaths)
            else selected.addAll(allPaths)
            adapter.notifySelectionChanged()
            renderSelection()
        }
        binding.btnCompress.tap {
            if (selected.isEmpty()) return@tap
            OptimizerSelection.kind = kind
            OptimizerSelection.items = allItems.filter { it.path in selected }
            openedPreview = true
            startActivity(Intent(this, OptimizerCompressActivity::class.java))
        }
        binding.btnDelete.tap { confirmDelete() }
        binding.btnCompress.isEnabled = false
        lifecycleScope.launch {
            allItems = if (OptimizerScanResults.kind == kind) OptimizerScanResults.items
            else OptimizerScanner.scan(this@OptimizerActivity, kind).also {
                OptimizerScanResults.kind = kind
                OptimizerScanResults.items = it
            }
            applyFilter()
        }
    }

    override fun onResume() {
        super.onResume()
        if (openedPreview) {
            openedPreview = false
            lifecycleScope.launch {
                val refreshed = OptimizerScanner.scan(this@OptimizerActivity, kind)
                if (refreshed.map { it.path to it.sizeBytes } != allItems.map { it.path to it.sizeBytes }) {
                    selected.clear()
                }
                allItems = refreshed
                OptimizerScanResults.kind = kind
                OptimizerScanResults.items = refreshed
                applyFilter()
            }
        }
    }

    override fun onDestroy() {
        filterPopup?.dismiss()
        filterPopup = null
        super.onDestroy()
    }

    private fun showFilterPopup(anchor: View, labels: List<String>) {
        if (filterPopup?.isShowing == true) {
            filterPopup?.dismiss()
            return
        }
        val popupView = layoutInflater.inflate(R.layout.popup_optimizer_filter, null)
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
                binding.ivDownUp.setImageResource(R.drawable.ic_arrow_down)
                binding.tvFilter.text = labels.getOrElse(filterIndex) { getString(R.string.ui_all_size) }
                filterPopup = null
            }
        }

        val optionViews = listOf<TextView>(
            popupView.findViewById(R.id.tvOption0),
            popupView.findViewById(R.id.tvOption1),
            popupView.findViewById(R.id.tvOption2),
            popupView.findViewById(R.id.tvOption3)
        )

        optionViews.forEachIndexed { index, itemView ->
            val label = labels.getOrNull(index) ?: return@forEachIndexed
            val selectedItem = index == filterIndex
            itemView.text = label
            itemView.setTextColor(if (selectedItem) activeColor else normalColor)
            itemView.typeface = if (selectedItem) activeFont else normalFont
            itemView.setOnClickListener {
                if (filterIndex != index) {
                    filterIndex = index
                    applyFilter()
                }
                popup.dismiss()
            }
        }

        filterPopup = popup
        binding.tvFilter.setText(R.string.select_size)
        binding.ivDownUp.setImageResource(R.drawable.ic_arrow_up)
        popup.showAsDropDown(anchor, -(12 * density).toInt(), -(4 * density).toInt())
    }

    private fun applyFilter() {
        val snapshot = allItems
        val currentFilter = filterIndex
        val currentKind = kind
        filterJob?.cancel()
        filterJob = lifecycleScope.launch {
            val (filtered, gridRows) = withContext(Dispatchers.Default) {
                val edges = if (currentKind == OptimizerKind.PHOTO) {
                    listOf(1_000_000L, 5_000_000L, 10_000_000L, Long.MAX_VALUE)
                } else {
                    listOf(5_000_000L, 10_000_000L, 50_000_000L, Long.MAX_VALUE)
                }
                val min = if (currentFilter == 0) 0L else edges[currentFilter - 1]
                val max = if (currentFilter == 0) Long.MAX_VALUE else edges[currentFilter]
                val filteredItems = snapshot.filter { it.sizeBytes >= min && it.sizeBytes < max }
                val formatter = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault())
                val builtRows = ArrayList<OptimizerAdapter.GridRow>(filteredItems.size + 16)
                filteredItems.groupBy { formatter.format(Date(it.added)) }
                    .forEach { (date, group) ->
                        val headerIndex = builtRows.size
                        builtRows.add(OptimizerAdapter.GridRow.Header(date, group.map { it.path }.toSet()))
                        group.forEach { media ->
                            builtRows.add(
                                OptimizerAdapter.GridRow.Media(
                                    media,
                                    headerIndex,
                                    Formatter.formatFileSize(this@OptimizerActivity, media.sizeBytes)
                                )
                            )
                        }
                    }
                filteredItems to builtRows
            }
            items = filtered
            (binding.mediaList.layoutManager as? GridLayoutManager)?.spanSizeLookup?.apply {
                invalidateSpanIndexCache()
                invalidateSpanGroupIndexCache()
            }
            selected.retainAll(filtered.map { it.path }.toSet())
            adapter.submitRows(gridRows)
            renderSelection()
        }
    }

    private fun renderSelection() {
        val countStr = items.size.toString()
        val selectAllLabel = getString(R.string.select_all_count, items.size)
        binding.tvSelectAll.text = SpannableString(selectAllLabel).apply {
            val start = selectAllLabel.lastIndexOf(countStr)
            if (start >= 0) {
                setSpan(
                    ForegroundColorSpan(ContextCompat.getColor(this@OptimizerActivity, R.color.orange_normal)),
                    start,
                    start + countStr.length,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )
            }
        }
        val allSelected = items.isNotEmpty() && items.all { it.path in selected }
        binding.ivSelectAll.setImageResource(
            if (allSelected) R.drawable.ic_opt_checkbox_checked else R.drawable.ic_opt_checkbox_blank
        )

        val selectedBytes = items.sumOf { if (it.path in selected) it.sizeBytes else 0L }
        binding.btnCompress.text = if (selected.isNotEmpty()) {
            getString(R.string.compress_with_size, Formatter.formatFileSize(this, selectedBytes))
        } else {
            getString(R.string.compress)
        }
        binding.btnCompress.isEnabled = selected.isNotEmpty() && !compressing
        binding.btnDelete.isEnabled = selected.isNotEmpty() && !compressing && !deleting
        binding.btnDelete.alpha = if (binding.btnDelete.isEnabled) 1f else .5f
    }

    private fun confirmDelete() {
        if (selected.isEmpty() || deleting) return
        DeleteDialog(this) { deleteSelected() }.show()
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
                withContext(Dispatchers.IO) {
                    chosen.forEach { runCatching { contentResolver.delete(it.uri, null, null) } }
                }
                afterDelete()
                deleting = false
                renderSelection()
            }
        }
    }

    private suspend fun afterDelete() {
        val selectedSnapshot = selected.toSet()
        val itemsSnapshot = allItems
        val deleted = withContext(Dispatchers.IO) {
            itemsSnapshot.filter { it.path in selectedSnapshot && !File(it.path).exists() }
        }
        if (deleted.isEmpty()) return
        selected.clear()
        startActivity(Intent(this, DeletedActivity::class.java))
        finish()
    }

    companion object {
        const val EXTRA_VIDEO = "EXTRA_OPTIMIZER_VIDEO"
    }
}
