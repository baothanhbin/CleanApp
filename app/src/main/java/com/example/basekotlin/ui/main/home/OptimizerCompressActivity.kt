package com.example.basekotlin.ui.main.home

import android.app.Activity
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.text.format.Formatter
import android.view.ViewGroup
import android.view.LayoutInflater
import android.widget.TextView
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.example.basekotlin.data.optimizer.OptimizerQuality
import com.example.basekotlin.data.optimizer.OptimizerResolution
import com.example.basekotlin.data.optimizer.OptimizerSaveMode
import com.example.basekotlin.databinding.ActivityOptimizerCompressBinding
import com.example.basekotlin.databinding.ItemPortOptimizerPreviewThumbBinding
import com.example.basekotlin.dialog.delete.DeleteDialog

class OptimizerCompressActivity : AppCompatActivity() {
    private lateinit var b: ActivityOptimizerCompressBinding
    private val excluded = mutableSetOf<String>()
    private var deleting = false
    private var deletingPaths: Set<String> = emptySet()
    private val deleteLauncher = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) afterDelete()
        deleting = false
        renderSelection()
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityOptimizerCompressBinding.inflate(layoutInflater)
        setContentView(b.root)
        if (OptimizerSelection.items.isEmpty()) return finish()
        Glide.with(this).load("file:///android_asset/ui/common/bg_main.webp").into(b.ivBg)
        renderSelection()
        Glide.with(this).load(OptimizerSelection.items.first().uri).fitCenter().into(b.ivPreview)
        b.rcvThumbs.layoutManager = LinearLayoutManager(this, RecyclerView.HORIZONTAL, false)
        b.rcvThumbs.adapter = object : RecyclerView.Adapter<ThumbHolder>() {
            override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = ThumbHolder(
                ItemPortOptimizerPreviewThumbBinding.inflate(LayoutInflater.from(parent.context), parent, false))
            override fun getItemCount() = OptimizerSelection.items.size
            override fun onBindViewHolder(holder: ThumbHolder, position: Int) {
                val item = OptimizerSelection.items[position]
                Glide.with(holder.b.ivThumb).load(item.uri).centerCrop().into(holder.b.ivThumb)
                holder.b.ivCheck.setImageResource(if (item.path in excluded)
                    com.example.basekotlin.R.drawable.ic_check_box_blank else com.example.basekotlin.R.drawable.ic_check_box_checked)
                holder.b.ivThumb.setOnClickListener {
                    Glide.with(this@OptimizerCompressActivity).load(item.uri).fitCenter().into(b.ivPreview)
                }
                holder.b.ivCheck.setOnClickListener {
                    if (!excluded.add(item.path)) excluded.remove(item.path)
                    notifyItemChanged(position)
                    renderSelection()
                }
            }
        }
        val resolutionTabs = listOf(b.tab4k, b.tab1080, b.tab720, b.tab480)
        val qualityCards = listOf(b.cardBalanced, b.cardBest, b.cardSmall)
        val saveTabs = listOf(b.tabReplace, b.tabCopy)
        resolutionTabs.forEachIndexed { index, tab -> tab.setOnClickListener {
            OptimizerSelection.resolution = OptimizerResolution.entries[index]
            highlight(resolutionTabs, index)
        } }
        qualityCards.forEachIndexed { index, card -> card.setOnClickListener {
            OptimizerSelection.quality = OptimizerQuality.entries[index]
            OptimizerSelection.qualityPercent = OptimizerSelection.quality.percent
            highlight(qualityCards, index)
        } }
        saveTabs.forEachIndexed { index, tab -> tab.setOnClickListener {
            OptimizerSelection.saveMode = OptimizerSaveMode.entries[index]
            highlight(saveTabs, index)
        } }
        highlight(resolutionTabs, OptimizerSelection.resolution.ordinal)
        highlight(qualityCards, OptimizerSelection.quality.ordinal)
        highlight(saveTabs, OptimizerSelection.saveMode.ordinal)
        b.btnBack.setOnClickListener { finish() }
        b.btnCompress.setOnClickListener {
            val chosen = chosen()
            if (chosen.isEmpty() || deleting) return@setOnClickListener
            OptimizerSelection.items = chosen
            startActivity(Intent(this, OptimizerPreviewActivity::class.java))
            finish()
        }
        b.btnDelete.setOnClickListener {
            DeleteDialog(this, getString(com.example.basekotlin.R.string.port_delete_confirmation),
                getString(com.example.basekotlin.R.string.port_delete_confirmation_message)) { deleteSelected() }.show()
        }
    }
    private fun highlight(views: List<TextView>, selected: Int) = views.forEachIndexed { index, view ->
        view.alpha = if (index == selected) 1f else .55f
        view.isSelected = index == selected
    }
    private fun chosen() = OptimizerSelection.items.filterNot { it.path in excluded }

    private fun renderSelection() {
        if (!::b.isInitialized) return
        val items = chosen()
        b.tvSelected.text = getString(com.example.basekotlin.R.string.port_selected_count, items.size)
        b.btnCompress.text = getString(com.example.basekotlin.R.string.port_compress_size,
            Formatter.formatFileSize(this, items.sumOf { it.sizeBytes }))
        val enabled = items.isNotEmpty() && !deleting
        b.btnDelete.isEnabled = enabled
        b.btnCompress.isEnabled = enabled
        b.btnDelete.alpha = if (enabled) 1f else .5f
        b.btnCompress.alpha = if (enabled) 1f else .5f
    }

    private fun deleteSelected() {
        if (deleting) return
        val items = chosen()
        if (items.isEmpty()) return
        deleting = true
        deletingPaths = items.map { it.path }.toSet()
        renderSelection()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val request = MediaStore.createDeleteRequest(contentResolver, items.map { it.uri })
            deleteLauncher.launch(IntentSenderRequest.Builder(request.intentSender).build())
        } else {
            items.forEach { runCatching { contentResolver.delete(it.uri, null, null) } }
            afterDelete()
            deleting = false
            renderSelection()
        }
    }
    private fun afterDelete() {
        if (deletingPaths.none { !java.io.File(it).exists() }) return
        startActivity(Intent(this, FeatureDeletedActivity::class.java))
        finish()
    }
    private class ThumbHolder(val b: ItemPortOptimizerPreviewThumbBinding) : RecyclerView.ViewHolder(b.root)
}
