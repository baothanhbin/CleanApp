package com.example.basekotlin.ui.main.home

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.text.SpannableString
import android.text.Spanned
import android.text.format.Formatter
import android.text.style.ForegroundColorSpan
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.example.basekotlin.R
import com.example.basekotlin.base.BaseActivity
import com.example.basekotlin.base.tap
import com.example.basekotlin.data.optimizer.OptimizerKind
import com.example.basekotlin.data.optimizer.OptimizerQuality
import com.example.basekotlin.data.optimizer.OptimizerResolution
import com.example.basekotlin.data.optimizer.OptimizerSaveMode
import com.example.basekotlin.databinding.ActivityOptimizerCompressBinding
import com.example.basekotlin.databinding.ItemOptimizerPreviewThumbBinding
import com.example.basekotlin.dialog.delete.DeleteDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class OptimizerCompressActivity :
    BaseActivity<ActivityOptimizerCompressBinding>(ActivityOptimizerCompressBinding::inflate) {
    private val b get() = binding
    private val excluded = mutableSetOf<String>()
    private var currentPreviewIndex = 0
    private var deleting = false
    private var deletingPaths: Set<String> = emptySet()

    private val deleteLauncher =
        registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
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
        if (OptimizerSelection.items.isEmpty()) return finish()
        Glide.with(this).load("file:///android_asset/ui/common/bg_main.webp").into(b.ivBg)
        Glide.with(this).load("file:///android_asset/ui/cleanup/quality_balanced.webp")
            .into(b.ivQualityBalanced)
        Glide.with(this).load("file:///android_asset/ui/cleanup/quality_best.webp")
            .into(b.ivQualityBest)
        Glide.with(this).load("file:///android_asset/ui/cleanup/quality_small.webp")
            .into(b.ivQualitySmall)

        b.tvTitle.setText(
            if (OptimizerSelection.kind == OptimizerKind.VIDEO) R.string.optimizer_videos
            else R.string.optimizer_photos
        )
        renderSelection()
        showPreview(0)

        b.ivPreviewCheck.tap {
            val item = OptimizerSelection.items.getOrNull(currentPreviewIndex) ?: return@tap
            if (!excluded.add(item.path)) excluded.remove(item.path)
            showPreview(currentPreviewIndex)
            b.rcvThumbs.adapter?.notifyItemChanged(currentPreviewIndex, PAYLOAD_CHECK)
            renderSelection()
        }

        b.rcvThumbs.layoutManager = LinearLayoutManager(this, RecyclerView.HORIZONTAL, false)
        b.rcvThumbs.itemAnimator = null
        b.rcvThumbs.adapter = object : RecyclerView.Adapter<ThumbHolder>() {
            override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = ThumbHolder(
                ItemOptimizerPreviewThumbBinding.inflate(
                    LayoutInflater.from(parent.context),
                    parent,
                    false
                )
            )

            override fun getItemCount() = OptimizerSelection.items.size

            override fun onBindViewHolder(holder: ThumbHolder, position: Int, payloads: MutableList<Any>) {
                if (payloads.isEmpty()) {
                    onBindViewHolder(holder, position)
                    return
                }
                val item = OptimizerSelection.items[position]
                holder.b.ivCheck.setImageResource(
                    if (item.path in excluded) R.drawable.ic_opt_checkbox_blank
                    else R.drawable.ic_opt_checkbox_checked
                )
            }

            override fun onBindViewHolder(holder: ThumbHolder, position: Int) {
                val item = OptimizerSelection.items[position]
                Glide.with(holder.b.ivThumb).load(item.uri).centerCrop().into(holder.b.ivThumb)
                holder.b.ivCheck.setImageResource(
                    if (item.path in excluded) R.drawable.ic_opt_checkbox_blank
                    else R.drawable.ic_opt_checkbox_checked
                )
                holder.b.ivThumb.tap {
                    val pos = holder.bindingAdapterPosition
                    if (pos != RecyclerView.NO_POSITION) showPreview(pos)
                }
                holder.b.ivCheck.tap {
                    val pos = holder.bindingAdapterPosition
                    if (pos == RecyclerView.NO_POSITION) return@tap
                    val clicked = OptimizerSelection.items.getOrNull(pos) ?: return@tap
                    if (!excluded.add(clicked.path)) excluded.remove(clicked.path)
                    notifyItemChanged(pos, PAYLOAD_CHECK)
                    if (pos == currentPreviewIndex) showPreview(pos)
                    renderSelection()
                }
            }
        }

        val resolutionTabs = listOf<View>(b.tab4k, b.tab1080, b.tab720, b.tab480)
        val qualityCards = listOf<View>(b.cardBalanced, b.cardBest, b.cardSmall)
        val saveTabs = listOf<View>(b.tabReplace, b.tabCopy)
        resolutionTabs.forEachIndexed { index, tab ->
            tab.tap {
                OptimizerSelection.resolution = OptimizerResolution.entries[index]
                highlight(resolutionTabs, index)
            }
        }
        qualityCards.forEachIndexed { index, card ->
            card.tap {
                OptimizerSelection.quality = OptimizerQuality.entries[index]
                OptimizerSelection.qualityPercent = OptimizerSelection.quality.percent
                highlight(qualityCards, index)
            }
        }
        saveTabs.forEachIndexed { index, tab ->
            tab.tap {
                OptimizerSelection.saveMode = OptimizerSaveMode.entries[index]
                highlight(saveTabs, index)
            }
        }
        highlight(resolutionTabs, OptimizerSelection.resolution.ordinal)
        highlight(qualityCards, OptimizerSelection.quality.ordinal)
        highlight(saveTabs, OptimizerSelection.saveMode.ordinal)

        b.ivBack.tap { finish() }
        b.btnCompress.tap {
            val chosen = chosen()
            if (chosen.isEmpty() || deleting) return@tap
            OptimizerSelection.items = chosen
            startActivity(Intent(this, OptimizerPreviewActivity::class.java))
            finish()
        }
        b.btnDelete.tap {
            DeleteDialog(
                this,
                getString(R.string.delete_confirmation),
                getString(R.string.delete_confirmation_message)
            ) { deleteSelected() }.show()
        }
    }

    private fun showPreview(index: Int) {
        val item = OptimizerSelection.items.getOrNull(index) ?: return
        currentPreviewIndex = index
        Glide.with(this).load(item.uri).centerCrop().into(b.ivPreview)
        b.tvPreviewName.text = item.name
        b.ivPreviewCheck.setImageResource(
            if (item.path in excluded) R.drawable.ic_opt_checkbox_blank
            else R.drawable.ic_opt_checkbox_checked
        )
    }

    private fun highlight(views: List<View>, selected: Int) = views.forEachIndexed { index, view ->
        view.isSelected = index == selected
    }

    private fun chosen() = OptimizerSelection.items.filterNot { it.path in excluded }

    private fun renderSelection() {
        val items = chosen()
        val countStr = items.size.toString()
        val selectedLabel = getString(
            if (OptimizerSelection.kind == OptimizerKind.VIDEO) R.string.selected_videos_count
            else R.string.selected_photos_count,
            items.size
        )
        b.tvSelected.text = SpannableString(selectedLabel).apply {
            val start = selectedLabel.lastIndexOf(countStr)
            if (start >= 0) {
                setSpan(
                    ForegroundColorSpan(
                        ContextCompat.getColor(this@OptimizerCompressActivity, R.color.orange_normal)
                    ),
                    start,
                    start + countStr.length,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )
            }
        }
        b.btnCompress.text = getString(
            R.string.compress_with_size,
            Formatter.formatFileSize(this, items.sumOf { it.sizeBytes })
        )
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
            lifecycleScope.launch {
                withContext(Dispatchers.IO) {
                    items.forEach { runCatching { contentResolver.delete(it.uri, null, null) } }
                }
                afterDelete()
                deleting = false
                renderSelection()
            }
        }
    }

    private suspend fun afterDelete() {
        val pathsSnapshot = deletingPaths
        val anyDeleted = withContext(Dispatchers.IO) {
            pathsSnapshot.any { !File(it).exists() }
        }
        if (!anyDeleted) return
        startActivity(Intent(this, FeatureDeletedActivity::class.java))
        finish()
    }

    private class ThumbHolder(val b: ItemOptimizerPreviewThumbBinding) :
        RecyclerView.ViewHolder(b.root)

    companion object {
        private const val PAYLOAD_CHECK = "check"
    }
}
