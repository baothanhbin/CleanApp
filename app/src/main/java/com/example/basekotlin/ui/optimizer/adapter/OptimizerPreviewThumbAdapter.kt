package com.example.basekotlin.ui.optimizer.adapter
import android.content.Context
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.example.basekotlin.R
import com.example.basekotlin.base.tap
import com.example.basekotlin.data.optimizer.OptimizerItem
import com.example.basekotlin.databinding.ItemOptimizerPreviewThumbBinding

class OptimizerPreviewThumbAdapter(
    context: Context,
    private val items: List<OptimizerItem>,
    private val excluded: Set<String> = emptySet(),
    private val onThumbClick: (Int) -> Unit
) : RecyclerView.Adapter<OptimizerPreviewThumbAdapter.Holder>() {

    private var activeIndex = 0

    private val activeStrokeColor = ContextCompat.getColor(context, R.color.orange_normal)
    private val inactiveStrokeColor = 0x330D0D0D
    private val activeStrokeWidthPx = (1.5f * context.resources.displayMetrics.density).toInt().coerceAtLeast(1)
    private val inactiveStrokeWidthPx = (1f * context.resources.displayMetrics.density).toInt().coerceAtLeast(1)

    fun setActiveIndex(position: Int) {
        if (activeIndex == position) return
        val prev = activeIndex
        activeIndex = position
        notifyItemChanged(prev, PAYLOAD_STATE)
        notifyItemChanged(position, PAYLOAD_STATE)
    }

    fun notifyItemExcludedChanged(position: Int) {
        notifyItemChanged(position, PAYLOAD_STATE)
    }

    class Holder(val b: ItemOptimizerPreviewThumbBinding) : RecyclerView.ViewHolder(b.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = Holder(
        ItemOptimizerPreviewThumbBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
    )

    override fun getItemCount() = items.size

    override fun onBindViewHolder(holder: Holder, position: Int, payloads: MutableList<Any>) {
        if (payloads.isEmpty()) {
            onBindViewHolder(holder, position)
            return
        }
        bindThumbState(holder, position)
    }

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val item = items[position]
        Glide.with(holder.b.ivThumb).load(item.uri).centerCrop().into(holder.b.ivThumb)
        bindThumbState(holder, position)
        holder.b.cardThumb.tap {
            val pos = holder.bindingAdapterPosition
            if (pos != RecyclerView.NO_POSITION) {
                onThumbClick(pos)
            }
        }
    }

    private fun bindThumbState(holder: Holder, position: Int) {
        val item = items[position]
        val isActive = position == activeIndex
        holder.b.cardThumb.strokeColor = if (isActive) activeStrokeColor else inactiveStrokeColor
        holder.b.cardThumb.strokeWidth = if (isActive) activeStrokeWidthPx else inactiveStrokeWidthPx
        holder.b.ivThumb.alpha = if (item.path in excluded) 0.45f else 1f
    }

    companion object {
        private const val PAYLOAD_STATE = "state"
    }
}
