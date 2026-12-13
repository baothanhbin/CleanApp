package com.example.basekotlin.ui.main.home

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.text.SpannableString
import android.text.Spanned
import android.text.format.Formatter
import android.text.style.ForegroundColorSpan
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.PopupMenu
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.example.basekotlin.R
import com.example.basekotlin.base.BaseActivity
import com.example.basekotlin.base.tap
import com.example.basekotlin.data.optimizer.OptimizerItem
import com.example.basekotlin.data.optimizer.OptimizerKind
import com.example.basekotlin.data.optimizer.OptimizerScanner
import com.example.basekotlin.databinding.ActivityOptimizerSelectBinding
import com.example.basekotlin.databinding.ItemOptimizerGroupHeaderBinding
import com.example.basekotlin.databinding.ItemOptimizerThumbBinding
import com.example.basekotlin.dialog.delete.DeleteDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class OptimizerActivity :
    BaseActivity<ActivityOptimizerSelectBinding>(ActivityOptimizerSelectBinding::inflate) {

    private sealed class GridRow {
        data class Header(val date: String, val paths: Set<String>) : GridRow()
        data class Media(val item: OptimizerItem, val groupHeaderIndex: Int) : GridRow()
    }

    private var kind = OptimizerKind.PHOTO
    private var items: List<OptimizerItem> = emptyList()
    private var allItems: List<OptimizerItem> = emptyList()
    private var rows: List<GridRow> = emptyList()
    private var filterIndex = 0
    private val selected = mutableSetOf<String>()
    private lateinit var adapter: ItemAdapter
    private var compressing = false
    private var deleting = false
    private var openedPreview = false
    private var filterJob: Job? = null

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
        Glide.with(this).load("file:///android_asset/ui/common/bg_main.webp").into(binding.ivBg)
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
            PopupMenu(this, anchor).apply {
                labels.forEachIndexed { index, label -> menu.add(0, index, index, label) }
                setOnMenuItemClickListener { item ->
                    filterIndex = item.itemId
                    binding.tvFilter.text = labels[filterIndex]
                    applyFilter()
                    true
                }
                show()
            }
        }
        adapter = ItemAdapter()
        val gridLayoutManager = GridLayoutManager(this, 3).apply {
            spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
                override fun getSpanSize(position: Int): Int {
                    return if (rows.getOrNull(position) is GridRow.Header) 3 else 1
                }
            }
        }
        binding.mediaList.layoutManager = gridLayoutManager
        binding.mediaList.itemAnimator = null
        binding.mediaList.adapter = adapter
        binding.btnSelectAll.tap {
            val allPaths = items.map { it.path }.toSet()
            if (allPaths.isEmpty()) return@tap
            if (selected.containsAll(allPaths)) selected.removeAll(allPaths)
            else selected.addAll(allPaths)
            adapter.notifyItemRangeChanged(0, rows.size, PAYLOAD_CHECK)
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
            else OptimizerScanner.scan(this@OptimizerActivity, kind)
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
                applyFilter()
            }
        }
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
                val builtRows = ArrayList<GridRow>(filteredItems.size + 16)
                filteredItems.groupBy { formatter.format(Date(it.added)) }
                    .forEach { (date, group) ->
                        val headerIndex = builtRows.size
                        builtRows.add(GridRow.Header(date, group.map { it.path }.toSet()))
                        group.forEach { media ->
                            builtRows.add(GridRow.Media(media, headerIndex))
                        }
                    }
                filteredItems to builtRows
            }
            items = filtered
            rows = gridRows
            selected.retainAll(filtered.map { it.path }.toSet())
            adapter.notifyDataSetChanged()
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
        binding.btnCompress.alpha = if (binding.btnCompress.isEnabled) 1f else .5f
        binding.btnDelete.isEnabled = selected.isNotEmpty() && !compressing && !deleting
        binding.btnDelete.alpha = if (binding.btnDelete.isEnabled) 1f else .5f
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
        startActivity(Intent(this, FeatureDeletedActivity::class.java))
        finish()
    }

    private inner class ItemAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

        inner class HeaderHolder(val binding: ItemOptimizerGroupHeaderBinding) :
            RecyclerView.ViewHolder(binding.root)

        inner class MediaHolder(val binding: ItemOptimizerThumbBinding) :
            RecyclerView.ViewHolder(binding.root)

        override fun getItemViewType(position: Int): Int {
            return if (rows[position] is GridRow.Header) TYPE_HEADER else TYPE_MEDIA
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val inflater = LayoutInflater.from(parent.context)
            return if (viewType == TYPE_HEADER) {
                HeaderHolder(ItemOptimizerGroupHeaderBinding.inflate(inflater, parent, false))
            } else {
                MediaHolder(ItemOptimizerThumbBinding.inflate(inflater, parent, false))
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
                is GridRow.Media -> bindMediaCheck(holder as MediaHolder, row)
            }
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            when (val row = rows[position]) {
                is GridRow.Header -> {
                    val h = holder as HeaderHolder
                    h.binding.tvGroupDate.text = row.date
                    bindHeaderCheck(h, row)
                    h.binding.btnSelectGroup.tap {
                        val pos = h.bindingAdapterPosition
                        if (pos == RecyclerView.NO_POSITION) return@tap
                        val currentHeader = rows.getOrNull(pos) as? GridRow.Header ?: return@tap
                        if (selected.containsAll(currentHeader.paths)) {
                            selected.removeAll(currentHeader.paths)
                        } else {
                            selected.addAll(currentHeader.paths)
                        }
                        notifyItemRangeChanged(pos, currentHeader.paths.size + 1, PAYLOAD_CHECK)
                        renderSelection()
                    }
                }

                is GridRow.Media -> {
                    val m = holder as MediaHolder
                    val item = row.item
                    m.binding.tvSize.text =
                        Formatter.formatFileSize(this@OptimizerActivity, item.sizeBytes)
                    Glide.with(m.binding.ivThumb).load(item.uri).centerCrop()
                        .into(m.binding.ivThumb)
                    bindMediaCheck(m, row)
                    m.binding.ivThumb.tap {
                        startActivity(
                            Intent(this@OptimizerActivity, OptimizerInfoActivity::class.java).putExtra(
                                OptimizerInfoActivity.EXTRA_PATH,
                                item.path
                            )
                        )
                    }
                    m.binding.ivCheck.tap {
                        val pos = m.bindingAdapterPosition
                        if (pos == RecyclerView.NO_POSITION) return@tap
                        val currentRow = rows.getOrNull(pos) as? GridRow.Media ?: return@tap
                        val path = currentRow.item.path
                        if (!selected.add(path)) selected.remove(path)
                        notifyItemChanged(pos, PAYLOAD_CHECK)
                        notifyItemChanged(currentRow.groupHeaderIndex, PAYLOAD_CHECK)
                        renderSelection()
                    }
                }
            }
        }

        private fun bindHeaderCheck(holder: HeaderHolder, header: GridRow.Header) {
            val checked = header.paths.isNotEmpty() && selected.containsAll(header.paths)
            holder.binding.ivGroupCheck.setImageResource(
                if (checked) R.drawable.ic_opt_checkbox_checked else R.drawable.ic_opt_checkbox_blank
            )
        }

        private fun bindMediaCheck(holder: MediaHolder, media: GridRow.Media) {
            val checked = media.item.path in selected
            holder.binding.ivCheck.setImageResource(
                if (checked) R.drawable.ic_opt_checkbox_checked else R.drawable.ic_opt_checkbox_blank
            )
        }
    }

    companion object {
        const val EXTRA_VIDEO = "EXTRA_OPTIMIZER_VIDEO"
        private const val PAYLOAD_CHECK = "check"
        private const val TYPE_HEADER = 0
        private const val TYPE_MEDIA = 1
    }
}
