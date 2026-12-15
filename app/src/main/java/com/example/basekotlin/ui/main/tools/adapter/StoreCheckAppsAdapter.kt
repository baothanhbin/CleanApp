package com.example.basekotlin.ui.main.tools.adapter
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.example.basekotlin.base.tap
import com.example.basekotlin.databinding.ItemStoreAppRowBinding
import com.example.basekotlin.util.AppIconLoader
import kotlinx.coroutines.CoroutineScope

class StoreCheckAppsAdapter(
    private val scope: CoroutineScope,
    private val onDetailsClick: (String) -> Unit,
    private val onIgnoreClick: (String) -> Unit
) : RecyclerView.Adapter<StoreCheckAppsAdapter.Holder>() {

    private var apps: List<Pair<String, String>> = emptyList()

    fun submitApps(newApps: List<Pair<String, String>>) {
        apps = newApps
        notifyDataSetChanged()
    }

    class Holder(val b: ItemStoreAppRowBinding) : RecyclerView.ViewHolder(b.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder = Holder(
        ItemStoreAppRowBinding.inflate(LayoutInflater.from(parent.context), parent, false)
    )

    override fun getItemCount() = apps.size

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val (label, pkg) = apps[position]
        holder.b.tvName.text = label
        AppIconLoader.load(scope, holder.b.ivIcon, pkg)
        holder.b.btnDetails.tap { onDetailsClick(pkg) }
        holder.b.btnIgnore.tap { onIgnoreClick(pkg) }
    }
}
