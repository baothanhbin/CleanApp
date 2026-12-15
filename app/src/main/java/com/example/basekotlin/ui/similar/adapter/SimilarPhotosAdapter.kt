package com.example.basekotlin.ui.similar.adapter
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.RequestManager
import com.bumptech.glide.request.RequestOptions
import com.example.basekotlin.R
import com.example.basekotlin.base.tap
import com.example.basekotlin.data.files.StorageFile
import com.example.basekotlin.databinding.ItemSimilarGroupBinding
import com.example.basekotlin.databinding.ItemSimilarPhotoBinding

class SimilarPhotosAdapter(
    private val glide: RequestManager,
    private val thumbOptions: RequestOptions,
    private val selected: MutableSet<String>,
    private val onSelectionChanged: () -> Unit
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    sealed class GridRow {
        data class Header(val groupId: Int, val label: String, val paths: Set<String>) : GridRow()
        data class Photo(val file: StorageFile, val isBest: Boolean, val headerIndex: Int) : GridRow()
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
            notifyItemRangeChanged(0, rows.size, PAYLOAD_SELECTION)
        }
    }

    fun getSpanSize(position: Int): Int {
        return when (rows.getOrNull(position)) {
            is GridRow.Header -> 3
            else -> 1
        }
    }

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
                onSelectionChanged()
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
                onSelectionChanged()
            }
        }
    }

    override fun getItemId(position: Int): Long {
        return when (val row = rows[position]) {
            is GridRow.Header -> ("H:" + row.groupId).hashCode().toLong()
            is GridRow.Photo -> row.file.path.hashCode().toLong()
        }
    }

    override fun getItemViewType(position: Int): Int {
        return when (rows[position]) {
            is GridRow.Header -> TYPE_HEADER
            is GridRow.Photo -> TYPE_PHOTO
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return when (viewType) {
            TYPE_HEADER -> HeaderHolder(ItemSimilarGroupBinding.inflate(inflater, parent, false))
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

    companion object {
        private const val PAYLOAD_SELECTION = "selection"
        const val TYPE_HEADER = 0
        const val TYPE_PHOTO = 1
    }
}
