package com.example.basekotlin.ui.main.home

import android.os.Bundle
import android.content.Intent
import android.text.format.Formatter
import android.view.LayoutInflater
import androidx.appcompat.app.AppCompatActivity
import androidx.activity.OnBackPressedCallback
import androidx.lifecycle.lifecycleScope
import com.bumptech.glide.Glide
import com.example.basekotlin.R
import com.example.basekotlin.data.junk.JunkRepository
import com.example.basekotlin.data.junk.JunkResult
import com.example.basekotlin.data.junk.JunkScanner
import com.example.basekotlin.data.junk.JunkType
import com.example.basekotlin.databinding.ActivityTrashCleanupBinding
import com.example.basekotlin.databinding.ItemPortJunkCategoryBinding
import kotlinx.coroutines.launch

class TrashCleanupActivity : AppCompatActivity() {
    private lateinit var binding: ActivityTrashCleanupBinding
    private var result: JunkResult? = null
    private val selected = mutableSetOf<JunkType>()
    private var cleaning = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityTrashCleanupBinding.inflate(layoutInflater)
        setContentView(binding.root)
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (!cleaning) finish()
            }
        })
        Glide.with(this).load("file:///android_asset/ui/common/bg_main.webp").into(binding.ivBg)
        binding.btnBack.setOnClickListener { if (!cleaning) finish() }
        binding.btnCleanUp.setOnClickListener { clean() }
        val cached = JunkRepository.lastResult
        if (cached != null) showResult(cached) else scan()
    }

    private fun scan() {
        binding.tvJunkSize.setText(R.string.port_home_scanning)
        binding.btnCleanUp.isEnabled = false
        binding.ringScan.sweep = 0f
        lifecycleScope.launch { showResult(JunkScanner.scan()) }
    }

    private fun showResult(value: JunkResult) {
        result = value
        selected.clear()
        binding.categoryList.removeAllViews()
        for (type in JunkType.entries) {
            val group = value.group(type)
            if (group.bytes > 0) selected.add(type)
            val row = ItemPortJunkCategoryBinding.inflate(LayoutInflater.from(this), binding.categoryList, false)
            row.tvName.setText(when (type) {
                JunkType.TEMP -> R.string.junk_temp_files
                JunkType.AD -> R.string.junk_ad_files
                JunkType.PACKAGES -> R.string.junk_packages
                JunkType.EMPTY_FOLDERS -> R.string.junk_empty_folders
                JunkType.OTHER -> R.string.junk_other_files
            })
            row.tvSize.text = Formatter.formatFileSize(this, group.bytes)
            fun updateCheck() { row.ivCheck.setImageResource(if (type in selected) R.drawable.ic_check_box_checked else R.drawable.ic_check_box_blank) }
            updateCheck()
            row.root.setOnClickListener {
                if (group.bytes > 0 && !cleaning) {
                    if (!selected.add(type)) selected.remove(type)
                    updateCheck()
                    renderSelection()
                }
            }
            binding.categoryList.addView(row.root)
        }
        renderSelection()
    }

    private fun renderSelection() {
        val value = result ?: return
        val bytes = selected.sumOf { value.group(it).bytes }
        val total = value.totalBytes
        binding.tvJunkSize.text = Formatter.formatFileSize(this, bytes)
        binding.ringScan.sweep = if (total > 0L) bytes * 360f / total else 0f
        binding.btnCleanUp.text = getString(R.string.trash_clean_up_button, Formatter.formatFileSize(this, bytes))
        binding.btnCleanUp.isEnabled = bytes > 0L && !cleaning
        binding.btnCleanUp.alpha = if (binding.btnCleanUp.isEnabled) 1f else .5f
    }

    private fun clean() {
        val value = result ?: return
        if (selected.isEmpty() || cleaning) return
        cleaning = true
        binding.btnCleanUp.isEnabled = false
        lifecycleScope.launch {
            val freed = JunkScanner.clean(this@TrashCleanupActivity, value, selected.toSet())
            startActivity(Intent(this@TrashCleanupActivity, CleanupFinishedActivity::class.java)
                .putExtra(CleanupFinishedActivity.EXTRA_FREED_BYTES, freed))
            finish()
        }
    }

}
