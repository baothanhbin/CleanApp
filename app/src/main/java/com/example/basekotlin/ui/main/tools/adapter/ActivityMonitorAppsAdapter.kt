package com.example.basekotlin.ui.main.tools.adapter
import android.content.Context
import android.text.format.DateFormat
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.example.basekotlin.R
import com.example.basekotlin.base.tap
import com.example.basekotlin.databinding.ItemAppRowBinding
import com.example.basekotlin.ui.main.tools.MonitoredApp
import com.example.basekotlin.util.AppIconLoader
import kotlinx.coroutines.CoroutineScope
import java.util.Date
import java.util.Locale

internal class ActivityMonitorAppsAdapter(
    context: Context,
    private val scope: CoroutineScope,
    private val onAppClick: (MonitoredApp) -> Unit
) : RecyclerView.Adapter<ActivityMonitorAppsAdapter.Holder>() {

    private var apps: List<MonitoredApp> = emptyList()
    private val dateFormatter = DateFormat.getMediumDateFormat(context)

    fun submitApps(newApps: List<MonitoredApp>) {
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
        val minutes = app.foregroundMs / 60_000.0
        val duration = if (minutes < 60.0) {
            context.getString(
                R.string.duration_minutes,
                String.format(Locale.getDefault(), "%.1f", minutes)
            )
        } else {
            context.getString(
                R.string.duration_hours,
                String.format(Locale.getDefault(), "%.1f", minutes / 60.0)
            )
        }
        holder.b.tvDetails.text = context.getString(
            R.string.activity_details,
            dateFormatter.format(Date(app.lastLaunch)),
            duration,
            app.launches
        )
        holder.b.tvLastUsed.visibility = View.GONE
        AppIconLoader.load(scope, holder.b.ivIcon, app.packageName)
        holder.b.root.tap { onAppClick(app) }
    }
}
