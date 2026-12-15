package com.example.basekotlin.ui.optimizer.adapter
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.example.basekotlin.R
import com.example.basekotlin.base.tap
import com.example.basekotlin.data.optimizer.OptimizerItem
import com.example.basekotlin.databinding.ItemOptimizerPreviewCarouselBinding

class OptimizerPreviewCarouselAdapter(
    private val items: List<OptimizerItem>,
    private val excluded: MutableSet<String>,
    private val onCardClick: (Int, OptimizerItem) -> Unit,
    private val onCheckToggle: (Int, OptimizerItem) -> Unit
) : RecyclerView.Adapter<OptimizerPreviewCarouselAdapter.Holder>() {

    class Holder(val b: ItemOptimizerPreviewCarouselBinding) : RecyclerView.ViewHolder(b.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = Holder(
        ItemOptimizerPreviewCarouselBinding.inflate(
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
        val item = items[position]
        holder.b.ivCheck.setImageResource(
            if (item.path in excluded) R.drawable.ic_opt_checkbox_blank
            else R.drawable.ic_opt_checkbox_checked
        )
    }

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val item = items[position]
        Glide.with(holder.b.ivPreview).load(item.uri).centerCrop().into(holder.b.ivPreview)
        holder.b.tvPreviewName.text = item.name
        holder.b.ivCheck.setImageResource(
            if (item.path in excluded) R.drawable.ic_opt_checkbox_blank
            else R.drawable.ic_opt_checkbox_checked
        )
        holder.b.cardPreview.tap {
            val pos = holder.bindingAdapterPosition
            if (pos == RecyclerView.NO_POSITION) return@tap
            val clicked = items.getOrNull(pos) ?: return@tap
            onCardClick(pos, clicked)
        }
        holder.b.ivCheck.tap {
            val pos = holder.bindingAdapterPosition
            if (pos == RecyclerView.NO_POSITION) return@tap
            val clicked = items.getOrNull(pos) ?: return@tap
            if (!excluded.add(clicked.path)) excluded.remove(clicked.path)
            notifyItemChanged(pos, PAYLOAD_CHECK)
            onCheckToggle(pos, clicked)
        }
    }

    companion object {
        private const val PAYLOAD_CHECK = "check"
    }
}
