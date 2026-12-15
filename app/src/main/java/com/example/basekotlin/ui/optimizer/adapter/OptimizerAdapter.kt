package com.example.basekotlin.ui.optimizer.adapter
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.RequestManager
import com.bumptech.glide.request.RequestOptions
import com.example.basekotlin.R
import com.example.basekotlin.base.tap
import com.example.basekotlin.data.optimizer.OptimizerItem
import com.example.basekotlin.databinding.ItemOptimizerGroupHeaderBinding
import com.example.basekotlin.databinding.ItemOptimizerThumbBinding

class OptimizerAdapter(
    private val glide: RequestManager,
    private val thumbOptions: RequestOptions,
    private val selected: MutableSet<String>,
    private val onItemClick: (OptimizerItem) -> Unit,
    private val onSelectionChanged: () -> Unit
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    sealed class GridRow {
        data class Header(val date: String, val paths: Set<String>) : GridRow()
        data class Media(val item: OptimizerItem, val groupHeaderIndex: Int, val sizeLabel: String) : GridRow()
    }

    private var rows: List<GridRow> = emptyList()

    init {
        setHasStableIds(true)
    }

    fun submitRows(newRows: List<GridRow>) {
        rows = newRows
        notifyDataSetChanged()
    }

    fun notifySelectionChanged() {
        if (rows.isNotEmpty()) {
            notifyItemRangeChanged(0, rows.size, PAYLOAD_CHECK)
        }
    }

    fun getSpanSize(position: Int): Int {
        return if (rows.getOrNull(position) is GridRow.Header) 3 else 1
    }

    inner class HeaderHolder(val binding: ItemOptimizerGroupHeaderBinding) :
        RecyclerView.ViewHolder(binding.root) {
        init {
            binding.btnSelectGroup.tap {
                val pos = bindingAdapterPosition
                if (pos == RecyclerView.NO_POSITION) return@tap
                val currentHeader = rows.getOrNull(pos) as? GridRow.Header ?: return@tap
                if (selected.containsAll(currentHeader.paths)) {
                    selected.removeAll(currentHeader.paths)
                } else {
                    selected.addAll(currentHeader.paths)
                }
                notifyItemRangeChanged(pos, currentHeader.paths.size + 1, PAYLOAD_CHECK)
                onSelectionChanged()
            }
        }
    }

    inner class MediaHolder(val binding: ItemOptimizerThumbBinding) :
        RecyclerView.ViewHolder(binding.root) {
        init {
            binding.root.tap {
                val pos = bindingAdapterPosition
                if (pos == RecyclerView.NO_POSITION) return@tap
                val currentRow = rows.getOrNull(pos) as? GridRow.Media ?: return@tap
                onItemClick(currentRow.item)
            }
            binding.ivCheck.tap {
                val pos = bindingAdapterPosition
                if (pos == RecyclerView.NO_POSITION) return@tap
                val currentRow = rows.getOrNull(pos) as? GridRow.Media ?: return@tap
                val path = currentRow.item.path
                if (!selected.add(path)) selected.remove(path)
                notifyItemChanged(pos, PAYLOAD_CHECK)
                notifyItemChanged(currentRow.groupHeaderIndex, PAYLOAD_CHECK)
                onSelectionChanged()
            }
        }
    }

    override fun getItemId(position: Int): Long {
        return when (val row = rows[position]) {
            is GridRow.Header -> ("H:" + row.date).hashCode().toLong()
            is GridRow.Media -> row.item.path.hashCode().toLong()
        }
    }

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
            }

            is GridRow.Media -> {
                val m = holder as MediaHolder
                m.binding.tvSize.text = row.sizeLabel
                glide.load(row.item.uri)
                    .apply(thumbOptions)
                    .into(m.binding.ivThumb)
                bindMediaCheck(m, row)
            }
        }
    }

    override fun onViewRecycled(holder: RecyclerView.ViewHolder) {
        if (holder is MediaHolder) {
            glide.clear(holder.binding.ivThumb)
        }
        super.onViewRecycled(holder)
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

    companion object {
        private const val PAYLOAD_CHECK = "check"
        const val TYPE_HEADER = 0
        const val TYPE_MEDIA = 1
    }
}
