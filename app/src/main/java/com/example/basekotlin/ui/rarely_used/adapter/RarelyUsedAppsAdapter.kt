package com.example.basekotlin.ui.rarely_used.adapter
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.example.basekotlin.R
import com.example.basekotlin.base.tap
import com.example.basekotlin.databinding.ItemAppRowBinding
import com.example.basekotlin.ui.rarely_used.RarelyUsedApp
import com.example.basekotlin.util.AppIconLoader
import kotlinx.coroutines.CoroutineScope

internal class RarelyUsedAppsAdapter(
    private val scope: CoroutineScope,
    private val onAppClick: (RarelyUsedApp) -> Unit
) : RecyclerView.Adapter<RarelyUsedAppsAdapter.Holder>() {

    private var apps: List<RarelyUsedApp> = emptyList()

    fun submitApps(newApps: List<RarelyUsedApp>) {
        apps = newApps
        notifyDataSetChanged()
    }

    class Holder(val b: ItemAppRowBinding) : RecyclerView.ViewHolder(b.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = Holder(
        ItemAppRowBinding.inflate(LayoutInflater.from(parent.context), parent, false)
    )

    override fun getItemCount() = apps.size

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val context = holder.itemView.context
        val app = apps[position]
        holder.b.tvName.text = app.label
        val daysStr = app.unusedDays.toString()
        val detailsText = context.getString(R.string.unused_days_last, app.unusedDays)
        holder.b.tvDetails.text = SpannableString(detailsText).apply {
            val start = detailsText.indexOf(daysStr)
            if (start >= 0) {
                setSpan(
                    ForegroundColorSpan(ContextCompat.getColor(context, R.color.orange_normal)),
                    start,
                    start + daysStr.length,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )
            }
        }
        AppIconLoader.load(scope, holder.b.ivIcon, app.packageName)
        holder.b.root.tap { onAppClick(app) }
    }
}
