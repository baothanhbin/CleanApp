package com.example.basekotlin.ui.optimizer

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
import androidx.viewpager2.widget.ViewPager2
import com.bumptech.glide.Glide
import com.example.basekotlin.R
import com.example.basekotlin.base.BaseActivity
import com.example.basekotlin.base.tap
import com.example.basekotlin.data.optimizer.OptimizerKind
import com.example.basekotlin.data.optimizer.OptimizerQuality
import com.example.basekotlin.data.optimizer.OptimizerResolution
import com.example.basekotlin.data.optimizer.OptimizerSaveMode
import com.example.basekotlin.databinding.ActivityOptimizerCompressBinding
import com.example.basekotlin.databinding.ItemOptimizerPreviewCarouselBinding
import com.example.basekotlin.databinding.ItemOptimizerPreviewThumbBinding
import com.example.basekotlin.dialog.delete.DeleteDialog
import com.example.basekotlin.ui.deleted_activity.DeletedActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs

class OptimizerCompressActivity :
    BaseActivity<ActivityOptimizerCompressBinding>(ActivityOptimizerCompressBinding::inflate) {
    private val excluded = mutableSetOf<String>()
    private var currentPreviewIndex = 0
    private var deleting = false
    private var deletingPaths: Set<String> = emptySet()

    private val activeStrokeColor by lazy { ContextCompat.getColor(this, R.color.orange_normal) }
    private val inactiveStrokeColor = 0x330D0D0D
    private val activeStrokeWidthPx by lazy { (1.5f * resources.displayMetrics.density).toInt().coerceAtLeast(1) }
    private val inactiveStrokeWidthPx by lazy { (1f * resources.displayMetrics.density).toInt().coerceAtLeast(1) }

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

        val isVideo = OptimizerSelection.kind == OptimizerKind.VIDEO
        binding.tvTitle.setText(
            if (isVideo) R.string.optimizer_videos
            else R.string.optimizer_photos
        )
        if (isVideo) {
            binding.btnDelete.visibility = View.GONE
            (binding.btnCompress.layoutParams as? ViewGroup.MarginLayoutParams)?.let { lp ->
                lp.marginStart = 0
                binding.btnCompress.layoutParams = lp
            }
            binding.btnCompress.contentDescription = getString(R.string.ui_preview)
        }
        renderSelection()
        setupPreviewCarousel()
        if (OptimizerSelection.items.size <= 1) {
            binding.layoutThumbs.visibility = View.GONE
        } else {
            binding.layoutThumbs.visibility = View.VISIBLE
            setupThumbsStrip()
        }

        val resolutionTabs = listOf<View>(binding.tab4k, binding.tab1080, binding.tab720, binding.tab480)
        val qualityCards = listOf<View>(binding.cardBalanced, binding.cardBest, binding.cardSmall)
        val saveTabs = listOf<View>(binding.tabReplace, binding.tabCopy)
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

        binding.ivBack.tap { finish() }
        binding.btnCompress.tap {
            val chosen = chosen()
            if (chosen.isEmpty() || deleting) return@tap
            OptimizerSelection.items = chosen
            startActivity(Intent(this, OptimizerPreviewActivity::class.java))
            finish()
        }
        binding.btnDelete.tap {
            DeleteDialog(this) { deleteSelected() }.show()
        }
    }

    private fun setupPreviewCarousel() {
        binding.vpPreview.offscreenPageLimit = 2
        (binding.vpPreview.getChildAt(0) as? RecyclerView)?.apply {
            clipToPadding = false
            clipChildren = false
            overScrollMode = RecyclerView.OVER_SCROLL_NEVER
        }

        val desiredSpacingPx = 221f * resources.displayMetrics.density
        binding.vpPreview.setPageTransformer { page, position ->
            val clamped = abs(position).coerceAtMost(1f)
            val pageWidth = page.width.toFloat()
            page.translationX = -position * (pageWidth - desiredSpacingPx)
            page.translationZ = 1f - clamped

            val card = page.findViewById<View>(R.id.cardPreview)
            val namePill = page.findViewById<View>(R.id.tvPreviewName)
            val scale = 1f - 0.333f * clamped
            card?.apply {
                scaleX = scale
                scaleY = scale
                rotation = position.coerceIn(-1f, 1f) * 4f
            }
            namePill?.alpha = (1f - clamped * 2f).coerceIn(0f, 1f)
        }

        binding.vpPreview.adapter = object : RecyclerView.Adapter<CarouselHolder>() {
            override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = CarouselHolder(
                ItemOptimizerPreviewCarouselBinding.inflate(
                    LayoutInflater.from(parent.context),
                    parent,
                    false
                )
            )

            override fun getItemCount() = OptimizerSelection.items.size

            override fun onBindViewHolder(
                holder: CarouselHolder,
                position: Int,
                payloads: MutableList<Any>
            ) {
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

            override fun onBindViewHolder(holder: CarouselHolder, position: Int) {
                val item = OptimizerSelection.items[position]
                Glide.with(holder.b.ivPreview).load(item.uri).centerCrop().into(holder.b.ivPreview)
                holder.b.tvPreviewName.text = item.name
                holder.b.ivCheck.setImageResource(
                    if (item.path in excluded) R.drawable.ic_opt_checkbox_blank
                    else R.drawable.ic_opt_checkbox_checked
                )
                holder.b.cardPreview.tap {
                    val pos = holder.bindingAdapterPosition
                    if (pos == RecyclerView.NO_POSITION) return@tap
                    if (pos != currentPreviewIndex) {
                        binding.vpPreview.setCurrentItem(pos, true)
                    } else if (!deleting) {
                        val clicked = OptimizerSelection.items.getOrNull(pos) ?: return@tap
                        startActivity(
                            Intent(this@OptimizerCompressActivity, OptimizerInfoActivity::class.java)
                                .putExtra(OptimizerInfoActivity.EXTRA_PATH, clicked.path)
                        )
                    }
                }
                holder.b.ivCheck.tap {
                    val pos = holder.bindingAdapterPosition
                    if (pos == RecyclerView.NO_POSITION) return@tap
                    val clicked = OptimizerSelection.items.getOrNull(pos) ?: return@tap
                    if (!excluded.add(clicked.path)) excluded.remove(clicked.path)
                    notifyItemChanged(pos, PAYLOAD_CHECK)
                    binding.rcvThumbs.adapter?.notifyItemChanged(pos, PAYLOAD_CHECK)
                    renderSelection()
                }
            }
        }

        binding.vpPreview.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                val prev = currentPreviewIndex
                if (prev == position) return
                currentPreviewIndex = position
                binding.rcvThumbs.adapter?.notifyItemChanged(prev, PAYLOAD_ACTIVE)
                binding.rcvThumbs.adapter?.notifyItemChanged(position, PAYLOAD_ACTIVE)
                scrollThumbToCenter(position)
            }
        })
    }

    private fun setupThumbsStrip() {
        binding.rcvThumbs.layoutManager = LinearLayoutManager(this, RecyclerView.HORIZONTAL, false)
        binding.rcvThumbs.itemAnimator = null
        binding.rcvThumbs.adapter = object : RecyclerView.Adapter<ThumbHolder>() {
            override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = ThumbHolder(
                ItemOptimizerPreviewThumbBinding.inflate(
                    LayoutInflater.from(parent.context),
                    parent,
                    false
                )
            )

            override fun getItemCount() = OptimizerSelection.items.size

            override fun onBindViewHolder(
                holder: ThumbHolder,
                position: Int,
                payloads: MutableList<Any>
            ) {
                if (payloads.isEmpty()) {
                    onBindViewHolder(holder, position)
                    return
                }
                bindThumbState(holder, position)
            }

            override fun onBindViewHolder(holder: ThumbHolder, position: Int) {
                val item = OptimizerSelection.items[position]
                Glide.with(holder.b.ivThumb).load(item.uri).centerCrop().into(holder.b.ivThumb)
                bindThumbState(holder, position)
                holder.b.cardThumb.tap {
                    val pos = holder.bindingAdapterPosition
                    if (pos != RecyclerView.NO_POSITION) {
                        binding.vpPreview.setCurrentItem(pos, true)
                    }
                }
            }

            private fun bindThumbState(holder: ThumbHolder, position: Int) {
                val item = OptimizerSelection.items[position]
                val isActive = position == currentPreviewIndex
                holder.b.cardThumb.strokeColor = if (isActive) activeStrokeColor else inactiveStrokeColor
                holder.b.cardThumb.strokeWidth = if (isActive) activeStrokeWidthPx else inactiveStrokeWidthPx
                holder.b.ivThumb.alpha = if (item.path in excluded) 0.45f else 1f
            }
        }
    }

    private fun scrollThumbToCenter(position: Int) {
        binding.rcvThumbs.post {
            val lm = binding.rcvThumbs.layoutManager as? LinearLayoutManager ?: return@post
            val thumbWidthPx = (80 * resources.displayMetrics.density).toInt()
            val offset = (binding.rcvThumbs.width - thumbWidthPx) / 2
            lm.scrollToPositionWithOffset(position, offset.coerceAtLeast(0))
        }
    }

    private fun highlight(views: List<View>, selected: Int) = views.forEachIndexed { index, view ->
        view.isSelected = index == selected
    }

    private fun chosen() = OptimizerSelection.items.filterNot { it.path in excluded }

    private fun renderSelection() {
        val items = chosen()
        if (OptimizerSelection.items.size <= 1) {
            binding.tvSelected.setText(
                if (OptimizerSelection.kind == OptimizerKind.VIDEO) R.string.selected_video
                else R.string.selected_photo
            )
        } else {
            val countStr = items.size.toString()
            val selectedLabel = getString(
                if (OptimizerSelection.kind == OptimizerKind.VIDEO) R.string.selected_videos_count
                else R.string.selected_photos_count,
                items.size
            )
            binding.tvSelected.text = SpannableString(selectedLabel).apply {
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
        }
        if (OptimizerSelection.kind == OptimizerKind.VIDEO) {
            binding.btnCompress.setText(R.string.ui_preview)
        } else {
            binding.btnCompress.text = getString(
                R.string.compress_with_size,
                Formatter.formatFileSize(this, items.sumOf { it.sizeBytes })
            )
        }
        val enabled = items.isNotEmpty() && !deleting
        binding.btnDelete.isEnabled = enabled
        binding.btnCompress.isEnabled = enabled
        binding.btnDelete.alpha = if (enabled) 1f else .5f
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
        startActivity(Intent(this, DeletedActivity::class.java))
        finish()
    }

    private class CarouselHolder(val b: ItemOptimizerPreviewCarouselBinding) :
        RecyclerView.ViewHolder(b.root)

    private class ThumbHolder(val b: ItemOptimizerPreviewThumbBinding) :
        RecyclerView.ViewHolder(b.root)

    companion object {
        private const val PAYLOAD_CHECK = "check"
        private const val PAYLOAD_ACTIVE = "active"
    }
}
