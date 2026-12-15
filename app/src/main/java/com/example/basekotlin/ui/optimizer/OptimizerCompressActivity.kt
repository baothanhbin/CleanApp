package com.example.basekotlin.ui.optimizer

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.text.SpannableString
import android.text.Spanned
import android.text.format.Formatter
import android.text.style.ForegroundColorSpan
import android.view.View
import android.view.ViewGroup
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import com.example.basekotlin.R
import com.example.basekotlin.base.BaseActivity
import com.example.basekotlin.base.tap
import com.example.basekotlin.data.optimizer.OptimizerKind
import com.example.basekotlin.data.optimizer.OptimizerQuality
import com.example.basekotlin.data.optimizer.OptimizerResolution
import com.example.basekotlin.data.optimizer.OptimizerSaveMode
import com.example.basekotlin.databinding.ActivityOptimizerCompressBinding
import com.example.basekotlin.dialog.delete.DeleteDialog
import com.example.basekotlin.ui.deleted_activity.DeletedActivity
import com.example.basekotlin.ui.optimizer.adapter.OptimizerPreviewCarouselAdapter
import com.example.basekotlin.ui.optimizer.adapter.OptimizerPreviewThumbAdapter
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
    private var thumbAdapter: OptimizerPreviewThumbAdapter? = null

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

        binding.vpPreview.adapter = OptimizerPreviewCarouselAdapter(
            items = OptimizerSelection.items,
            excluded = excluded,
            onCardClick = { pos, clicked ->
                if (pos != currentPreviewIndex) {
                    binding.vpPreview.setCurrentItem(pos, true)
                } else if (!deleting) {
                    startActivity(
                        Intent(this, OptimizerInfoActivity::class.java)
                            .putExtra(OptimizerInfoActivity.EXTRA_PATH, clicked.path)
                    )
                }
            },
            onCheckToggle = { pos, _ ->
                thumbAdapter?.notifyItemExcludedChanged(pos)
                renderSelection()
            }
        )

        binding.vpPreview.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                if (currentPreviewIndex == position) return
                currentPreviewIndex = position
                thumbAdapter?.setActiveIndex(position)
                scrollThumbToCenter(position)
            }
        })
    }

    private fun setupThumbsStrip() {
        binding.rcvThumbs.layoutManager = LinearLayoutManager(this, RecyclerView.HORIZONTAL, false)
        binding.rcvThumbs.itemAnimator = null
        thumbAdapter = OptimizerPreviewThumbAdapter(
            context = this,
            items = OptimizerSelection.items,
            excluded = excluded,
            onThumbClick = { pos -> binding.vpPreview.setCurrentItem(pos, true) }
        )
        binding.rcvThumbs.adapter = thumbAdapter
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

}
