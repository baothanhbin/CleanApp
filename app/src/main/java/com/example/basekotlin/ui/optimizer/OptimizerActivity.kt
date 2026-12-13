package com.example.basekotlin.ui.main.home

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.text.format.Formatter
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.PopupMenu
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.example.basekotlin.R
import com.example.basekotlin.base.BaseActivity
import com.example.basekotlin.base.tap
import com.example.basekotlin.data.optimizer.OptimizerItem
import com.example.basekotlin.data.optimizer.OptimizerKind
import com.example.basekotlin.data.optimizer.OptimizerScanner
import com.example.basekotlin.databinding.ActivityOptimizerSelectBinding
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

class OptimizerActivity : BaseActivity<ActivityOptimizerSelectBinding>(ActivityOptimizerSelectBinding::inflate) {

    private var kind = OptimizerKind.PHOTO
    private var items: List<OptimizerItem> = emptyList()
    private var allItems: List<OptimizerItem> = emptyList()
    private var groupStarts: Map<Int, Pair<String, Set<String>>> = emptyMap()
    private var itemToGroupStart: Map<Int, Int> = emptyMap()
    private var filterIndex = 0
    private val selected = mutableSetOf<String>()
    private lateinit var adapter: ItemAdapter
    private var compressing = false
    private var deleting = false
    private var openedPreview = false
    private var filterJob: Job? = null

    private val deleteLauncher = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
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
        kind = if (intent.getBooleanExtra(EXTRA_VIDEO, false)) OptimizerKind.VIDEO else OptimizerKind.PHOTO
        Glide.with(this).load("file:///android_asset/ui/common/bg_main.webp").into(binding.ivBg)
        binding.tvTitle.setText(if (kind == OptimizerKind.PHOTO) R.string.optimizer_photos else R.string.optimizer_videos)
        binding.ivBack.tap { finish() }
        binding.chipFilter.tap { anchor ->
            val labels = if (kind == OptimizerKind.PHOTO)
                listOf(R.string.ui_all_size, R.string.filter_1mb, R.string.filter_5mb, R.string.filter_10mb).map(::getString)
            else listOf(R.string.ui_all_size, R.string.filter_5mb, R.string.filter_10mb, R.string.filter_50mb).map(::getString)
            PopupMenu(this, anchor).apply {
                labels.forEachIndexed { index, label -> menu.add(0, index, index, label) }
                setOnMenuItemClickListener { item ->
                    filterIndex = item.itemId
                    binding.chipFilter.text = labels[filterIndex]
                    applyFilter()
                    true
                }
                show()
            }
        }
        adapter = ItemAdapter()
        binding.mediaList.layoutManager = LinearLayoutManager(this)
        binding.mediaList.itemAnimator = null
        binding.mediaList.adapter = adapter
        binding.btnSelectAll.tap {
            val allPaths = items.map { it.path }.toSet()
            if (selected.containsAll(allPaths)) selected.removeAll(allPaths)
            else selected.addAll(allPaths)
            adapter.notifyItemRangeChanged(0, items.size, PAYLOAD_CHECK)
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
        binding.tvCount.setText(R.string.home_scanning)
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
            val (filtered, starts, itemToStart) = withContext(Dispatchers.Default) {
                val edges = if (currentKind == OptimizerKind.PHOTO) {
                    listOf(1_000_000L, 5_000_000L, 10_000_000L, Long.MAX_VALUE)
                } else {
                    listOf(5_000_000L, 10_000_000L, 50_000_000L, Long.MAX_VALUE)
                }
                val min = if (currentFilter == 0) 0L else edges[currentFilter - 1]
                val max = if (currentFilter == 0) Long.MAX_VALUE else edges[currentFilter]
                val filteredItems = snapshot.filter { it.sizeBytes >= min && it.sizeBytes < max }
                val formatter = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault())
                var offset = 0
                val groupMap = LinkedHashMap<Int, Pair<String, Set<String>>>()
                val parentMap = HashMap<Int, Int>(filteredItems.size)
                filteredItems.groupBy { formatter.format(Date(it.added)) }.forEach { (date, group) ->
                    groupMap[offset] = date to group.map { it.path }.toSet()
                    for (i in offset until offset + group.size) {
                        parentMap[i] = offset
                    }
                    offset += group.size
                }
                Triple(filteredItems, groupMap, parentMap)
            }
            items = filtered
            selected.retainAll(filtered.map { it.path }.toSet())
            groupStarts = starts
            itemToGroupStart = itemToStart
            adapter.notifyDataSetChanged()
            renderSelection()
        }
    }

    private fun renderSelection() {
        binding.tvCount.text = getString(
            R.string.found_selected,
            getString(R.string.found_files, items.size),
            selected.size
        )
        binding.btnCompress.isEnabled = selected.isNotEmpty() && !compressing
        binding.btnCompress.alpha = if (binding.btnCompress.isEnabled) 1f else .5f
        binding.btnDelete.isEnabled = selected.isNotEmpty() && !compressing && !deleting
        binding.btnDelete.alpha = if (binding.btnDelete.isEnabled) 1f else .5f
    }

    private fun confirmDelete() {
        if (selected.isEmpty() || deleting) return
        DeleteDialog(this, getString(R.string.delete_confirmation),
            getString(R.string.delete_confirmation_message)) { deleteSelected() }.show()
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

    private inner class ItemAdapter : RecyclerView.Adapter<ItemAdapter.Holder>() {
        inner class Holder(val binding: ItemOptimizerThumbBinding) : RecyclerView.ViewHolder(binding.root)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = Holder(
            ItemOptimizerThumbBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        )

        override fun getItemCount() = items.size

        override fun onBindViewHolder(holder: Holder, position: Int, payloads: MutableList<Any>) {
            if (payloads.isEmpty()) {
                onBindViewHolder(holder, position)
                return
            }
            val item = items[position]
            bindCheckState(holder, position, item)
        }

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val item = items[position]
            holder.binding.tvName.text = item.name
            holder.binding.tvSize.text = Formatter.formatFileSize(this@OptimizerActivity, item.sizeBytes)
            Glide.with(holder.binding.ivThumb).load(item.uri).centerCrop().into(holder.binding.ivThumb)
            bindCheckState(holder, position, item)
            holder.binding.ivThumb.tap {
                startActivity(Intent(this@OptimizerActivity, OptimizerInfoActivity::class.java)
                    .putExtra(OptimizerInfoActivity.EXTRA_PATH, item.path))
            }
        }

        private fun bindCheckState(holder: Holder, position: Int, item: OptimizerItem) {
            holder.binding.checkBox.setOnCheckedChangeListener(null)
            holder.binding.checkBox.isChecked = item.path in selected
            holder.binding.checkBox.setOnCheckedChangeListener { _, checked ->
                val row = holder.bindingAdapterPosition
                if (row == RecyclerView.NO_POSITION) return@setOnCheckedChangeListener
                val currentItem = items[row]
                if (checked) selected.add(currentItem.path) else selected.remove(currentItem.path)
                val headerPos = itemToGroupStart[row]
                if (headerPos != null && headerPos != row) {
                    notifyItemChanged(headerPos, PAYLOAD_CHECK)
                } else if (headerPos == row) {
                    val group = groupStarts[row]
                    if (group != null) {
                        holder.binding.ivGroupCheck.setImageResource(
                            if (selected.containsAll(group.second)) R.drawable.ic_check_box_checked
                            else R.drawable.ic_check_box_blank
                        )
                    }
                }
                renderSelection()
            }

            val group = groupStarts[position]
            holder.binding.groupHeader.visibility = if (group == null) View.GONE else View.VISIBLE
            if (group != null) {
                holder.binding.tvGroupDate.text = group.first
                holder.binding.ivGroupCheck.setImageResource(
                    if (selected.containsAll(group.second)) R.drawable.ic_check_box_checked
                    else R.drawable.ic_check_box_blank
                )
                holder.binding.groupHeader.tap {
                    val startPos = holder.bindingAdapterPosition
                    if (startPos == RecyclerView.NO_POSITION) return@tap
                    val currentGroup = groupStarts[startPos] ?: return@tap
                    if (selected.containsAll(currentGroup.second)) selected.removeAll(currentGroup.second)
                    else selected.addAll(currentGroup.second)
                    notifyItemRangeChanged(startPos, currentGroup.second.size, PAYLOAD_CHECK)
                    renderSelection()
                }
            }
        }
    }

    companion object {
        const val EXTRA_VIDEO = "EXTRA_OPTIMIZER_VIDEO"
        private const val PAYLOAD_CHECK = "check"
    }
}
