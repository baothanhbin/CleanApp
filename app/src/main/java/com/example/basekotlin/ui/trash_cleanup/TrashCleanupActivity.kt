package com.example.basekotlin.ui.trash_cleanup

import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextPaint
import android.text.format.Formatter
import android.text.style.AbsoluteSizeSpan
import android.text.style.MetricAffectingSpan
import android.util.TypedValue
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.core.content.res.ResourcesCompat
import androidx.lifecycle.lifecycleScope
import com.bumptech.glide.Glide
import com.example.basekotlin.R
import com.example.basekotlin.base.BaseActivity
import com.example.basekotlin.base.tap
import com.example.basekotlin.data.junk.JunkRepository
import com.example.basekotlin.data.junk.JunkResult
import com.example.basekotlin.data.junk.JunkScanner
import com.example.basekotlin.data.junk.JunkType
import com.example.basekotlin.databinding.ActivityTrashCleanupBinding
import com.example.basekotlin.ui.main.cleanup.TrashCleanupFinishedActivity
import kotlinx.coroutines.launch

class TrashCleanupActivity :
    BaseActivity<ActivityTrashCleanupBinding>(ActivityTrashCleanupBinding::inflate) {

    private var result: JunkResult? = null
    private val selected = mutableSetOf<JunkType>()
    private var cleaning = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (!cleaning) finish()
            }
        })
        Glide.with(this).load("file:///android_asset/ui/common/bg_main.webp").into(binding.ivBg)
        binding.ivBack.tap { if (!cleaning) finish() }
        binding.btnCleanUp.tap { clean() }
        binding.AroundScan.rotatingBorder = true
        binding.AroundScan.sweep = 0f
        val cached = JunkRepository.lastResult
        if (cached != null && JunkRepository.isFresh()) {
            showResult(cached)
        } else {
            binding.AroundScan.startScan()
            scan()
        }
    }

    private fun scan() {
        binding.tvJunkSize.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
        binding.tvJunkSize.setText(R.string.home_scanning)
        binding.btnCleanUp.isEnabled = false
        lifecycleScope.launch { showResult(JunkScanner.scan()) }
    }

    private fun showResult(value: JunkResult) {
        binding.AroundScan.finishScan()
        result = value
        selected.clear()
        for (type in JunkType.entries) {
            if (value.group(type).bytes > 0) selected.add(type)
        }
        showCategories(value)
        renderSelection()
    }

    private fun showCategories(value: JunkResult) {
        val rowIds = intArrayOf(
            R.id.categoryTemp, R.id.categoryAd, R.id.categoryPackages,
            R.id.categoryEmptyFolders, R.id.categoryOther
        )
        val sizeIds = intArrayOf(
            R.id.sizeTemp, R.id.sizeAd, R.id.sizePackages,
            R.id.sizeEmptyFolders, R.id.sizeOther
        )
        val checkIds = intArrayOf(
            R.id.checkTemp, R.id.checkAd, R.id.checkPackages,
            R.id.checkEmptyFolders, R.id.checkOther
        )
        for (type in JunkType.entries) {
            val row = binding.categoryList.findViewById<View>(rowIds[type.ordinal])
            val size = row.findViewById<TextView>(sizeIds[type.ordinal])
            val check = row.findViewById<ImageView>(checkIds[type.ordinal])
            val bytes = value.group(type).bytes
            size.text = Formatter.formatFileSize(this, bytes)
            fun updateCheck() {
                check.setImageResource(if (type in selected) R.drawable.ic_check_box_checked else R.drawable.ic_check_box_blank)
            }
            updateCheck()
            check.tap {
                if (bytes > 0 && !cleaning) {
                    if (!selected.add(type)) selected.remove(type)
                    updateCheck()
                    renderSelection()
                }
            }
        }
    }

    private fun renderSelection() {
        val value = result ?: return
        val bytes = selected.sumOf { value.group(it).bytes }
        val total = value.totalBytes
        val formatted = Formatter.formatFileSize(this, bytes)
        val split = formatted.lastIndexOfAny(charArrayOf(' ', '\u00A0', '\u202F'))
        val sizeValue = if (split >= 0) formatted.substring(0, split) else formatted
        val unit = if (split >= 0) formatted.substring(split + 1) else ""
        binding.tvJunkSize.setTextSize(TypedValue.COMPLEX_UNIT_SP, 57f)
        binding.tvJunkSize.text = SpannableStringBuilder(sizeValue).apply {
            if (unit.isNotEmpty()) {
                val start = length
                append(unit)
                val end = length
                setSpan(AbsoluteSizeSpan(20, true), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                ResourcesCompat.getFont(this@TrashCleanupActivity, R.font.plus_jakarta_sans_semibold)?.let {
                    setSpan(CustomTypefaceSpan(it), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
            }
        }
        binding.AroundScan.animateSweepTo(if (total > 0L) bytes * 360f / total else 0f)
        binding.btnCleanUp.text =
            getString(R.string.trash_clean_up_button, Formatter.formatFileSize(this, bytes))
        binding.btnCleanUp.isEnabled = bytes > 0L && !cleaning
        binding.btnCleanUp.setBackgroundResource(
            if (binding.btnCleanUp.isEnabled) R.drawable.bg_button_primary
            else R.drawable.bg_button_scanning
        )
        binding.btnCleanUp.setTextColor(
            if (binding.btnCleanUp.isEnabled) Color.WHITE else Color.rgb(217, 147, 103)
        )
    }

    private fun clean() {
        val value = result ?: return
        if (selected.isEmpty() || cleaning) return
        cleaning = true
        binding.btnCleanUp.isEnabled = false
        binding.btnCleanUp.setBackgroundResource(R.drawable.bg_button_scanning)
        binding.btnCleanUp.setTextColor(Color.rgb(217, 147, 103))
        lifecycleScope.launch {
            val freed = JunkScanner.clean(this@TrashCleanupActivity, value, selected.toSet())
            startActivity(
                Intent(this@TrashCleanupActivity, TrashCleanupFinishedActivity::class.java).putExtra(
                    TrashCleanupFinishedActivity.EXTRA_FREED_BYTES,
                    freed
                )
            )
            finish()
        }
    }

    override fun onDestroy() {
        binding.AroundScan.stopScan()
        super.onDestroy()
    }

    private class CustomTypefaceSpan(private val typeface: Typeface) : MetricAffectingSpan() {
        override fun updateDrawState(tp: TextPaint) {
            tp.typeface = typeface
        }

        override fun updateMeasureState(tp: TextPaint) {
            tp.typeface = typeface
        }
    }
}
