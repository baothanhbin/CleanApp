package com.example.basekotlin.ui.main.home

import android.app.Activity
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.example.basekotlin.data.optimizer.OptimizerQuality
import com.example.basekotlin.data.optimizer.OptimizerResolution
import com.example.basekotlin.data.optimizer.OptimizerSaveMode
import com.example.basekotlin.databinding.ActivityOptimizerCompressBinding

class OptimizerCompressActivity : AppCompatActivity() {
    private lateinit var b: ActivityOptimizerCompressBinding
    private val deleteLauncher = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) afterDelete()
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityOptimizerCompressBinding.inflate(layoutInflater)
        setContentView(b.root)
        if (OptimizerSelection.items.isEmpty()) return finish()
        Glide.with(this).load("file:///android_asset/ui/common/bg_main.webp").into(b.ivBg)
        b.tvSelected.text = getString(com.example.basekotlin.R.string.port_selected_count, OptimizerSelection.items.size)
        Glide.with(this).load(OptimizerSelection.items.first().uri).fitCenter().into(b.ivPreview)
        b.rcvThumbs.layoutManager = LinearLayoutManager(this, RecyclerView.HORIZONTAL, false)
        b.rcvThumbs.adapter = object : RecyclerView.Adapter<ThumbHolder>() {
            override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = ThumbHolder(ImageView(parent.context).apply {
                layoutParams = ViewGroup.MarginLayoutParams(76.dp, 76.dp).apply { marginEnd = 8.dp }
                scaleType = ImageView.ScaleType.CENTER_CROP
            })
            override fun getItemCount() = OptimizerSelection.items.size
            override fun onBindViewHolder(holder: ThumbHolder, position: Int) {
                val item = OptimizerSelection.items[position]
                Glide.with(holder.view).load(item.uri).centerCrop().into(holder.view)
                holder.view.setOnClickListener { Glide.with(this@OptimizerCompressActivity).load(item.uri).fitCenter().into(b.ivPreview) }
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
        b.btnCompress.setOnClickListener { startActivity(Intent(this, OptimizerPreviewActivity::class.java)); finish() }
        b.btnDelete.setOnClickListener {
            AlertDialog.Builder(this).setTitle(com.example.basekotlin.R.string.port_delete_selected_files)
                .setNegativeButton(com.example.basekotlin.R.string.cancel, null)
                .setPositiveButton(com.example.basekotlin.R.string.delete) { _, _ -> deleteSelected() }.show()
        }
    }
    private fun highlight(views: List<TextView>, selected: Int) = views.forEachIndexed { index, view ->
        view.alpha = if (index == selected) 1f else .55f
        view.isSelected = index == selected
    }
    private fun deleteSelected() {
        val items = OptimizerSelection.items
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val request = MediaStore.createDeleteRequest(contentResolver, items.map { it.uri })
            deleteLauncher.launch(IntentSenderRequest.Builder(request.intentSender).build())
        } else {
            items.forEach { runCatching { contentResolver.delete(it.uri, null, null) } }
            afterDelete()
        }
    }
    private fun afterDelete() {
        if (OptimizerSelection.items.none { !java.io.File(it.path).exists() }) return
        startActivity(Intent(this, FeatureDeletedActivity::class.java))
        finish()
    }
    private class ThumbHolder(val view: ImageView) : RecyclerView.ViewHolder(view)
    private val Int.dp: Int get() = (this * resources.displayMetrics.density).toInt()
}
