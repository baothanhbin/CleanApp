package com.example.basekotlin.ui.main.home

import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import android.text.format.Formatter
import androidx.appcompat.app.AppCompatActivity
import com.bumptech.glide.Glide
import com.example.basekotlin.R
import com.example.basekotlin.databinding.ActivityFeatureResultBinding
import com.example.basekotlin.permission.StorageAccess

class FeatureResultActivity : AppCompatActivity() {
    private lateinit var binding: ActivityFeatureResultBinding
    private var pending: Suggestion? = null
    private val legacyStorageLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()) {
        if (StorageAccess.hasAccess(this)) pending?.let { open(it) }
    }
    private enum class Suggestion(val titleRes: Int, val descRes: Int, val icon: Int) {
        LARGE(R.string.port_ui_large_files, R.string.port_ui_find_files_taking_up_space, R.drawable.ic_home_large_files),
        SIMILAR(R.string.port_ui_similar_photos, R.string.port_ui_find_and_remove_repeated_photos, R.drawable.ic_cleanup_similar),
        DUPLICATE(R.string.port_suggestion_duplicate, R.string.port_suggestion_remove_duplicates, R.drawable.ic_cleanup_duplicate),
        SCREENSHOTS(R.string.port_filter_screenshots, R.string.port_ui_find_old_screenshots, R.drawable.ic_home_screenshot),
        PHOTO(R.string.port_optimizer_photos, R.string.port_suggestion_compress_photos, R.drawable.ic_cleanup_photos),
        VIDEO(R.string.port_optimizer_videos, R.string.port_suggestion_compress_videos, R.drawable.ic_cleanup_videos)
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityFeatureResultBinding.inflate(layoutInflater)
        setContentView(binding.root)
        Glide.with(this).load("file:///android_asset/ui/common/bg_main.webp").into(binding.ivBg)
        binding.ringDone.sweep = 360f
        val compress = intent.getBooleanExtra(EXTRA_COMPRESS, false)
        val freed = intent.getLongExtra(EXTRA_FREED_BYTES, 0)
        binding.tvHeading.setText(if (compress) R.string.port_compression_complete else R.string.port_ui_released_space)
        binding.tvReleased.text = Formatter.formatFileSize(this, freed)
        val source = intent.getStringExtra(EXTRA_SOURCE).orEmpty()
        val suggestions = when (source) {
            FileScanActivity.SIMILAR -> listOf(Suggestion.LARGE, Suggestion.SCREENSHOTS, Suggestion.DUPLICATE)
            FileScanActivity.DUPLICATE -> listOf(Suggestion.SIMILAR, Suggestion.DUPLICATE, Suggestion.SCREENSHOTS)
            FileScanActivity.SCREENSHOT -> listOf(Suggestion.DUPLICATE, Suggestion.PHOTO, Suggestion.LARGE)
            "photo" -> listOf(Suggestion.LARGE, Suggestion.VIDEO, Suggestion.DUPLICATE)
            "video" -> listOf(Suggestion.LARGE, Suggestion.PHOTO, Suggestion.DUPLICATE)
            else -> listOf(Suggestion.SIMILAR, Suggestion.DUPLICATE, Suggestion.SCREENSHOTS)
        }
        val hero = suggestions[0]
        binding.ivHero.setImageResource(hero.icon)
        binding.tvHeroTitle.setText(hero.titleRes)
        binding.tvHeroDesc.setText(hero.descRes)
        binding.btnClearNow.setOnClickListener { open(hero) }
        binding.heroCard.setOnClickListener { open(hero) }
        binding.ivFirst.setImageResource(suggestions[1].icon)
        binding.tvFirst.setText(suggestions[1].titleRes)
        binding.tvFirstDesc.setText(suggestions[1].descRes)
        binding.rowFirst.setOnClickListener { open(suggestions[1]) }
        binding.ivSecond.setImageResource(suggestions[2].icon)
        binding.tvSecond.setText(suggestions[2].titleRes)
        binding.tvSecondDesc.setText(suggestions[2].descRes)
        binding.rowSecond.setOnClickListener { open(suggestions[2]) }
        binding.btnBack.setOnClickListener { finish() }
    }

    private fun open(suggestion: Suggestion) {
        if (!StorageAccess.hasAccess(this)) {
            pending = suggestion
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R)
                startActivity(StorageAccess.settingsIntent(this))
            else legacyStorageLauncher.launch(StorageAccess.legacyPermissions)
            return
        }
        pending = null
        when (suggestion) {
            Suggestion.PHOTO, Suggestion.VIDEO -> startActivity(Intent(this, OptimizerScanActivity::class.java)
                .putExtra(OptimizerActivity.EXTRA_VIDEO, suggestion == Suggestion.VIDEO))
            else -> startActivity(Intent(this, FileScanActivity::class.java).putExtra(FileScanActivity.EXTRA_MODE,
                when (suggestion) {
                    Suggestion.SIMILAR -> FileScanActivity.SIMILAR
                    Suggestion.DUPLICATE -> FileScanActivity.DUPLICATE
                    Suggestion.SCREENSHOTS -> FileScanActivity.SCREENSHOT
                    else -> FileScanActivity.LARGE
                }))
        }
    }
    override fun onResume() {
        super.onResume()
        if (StorageAccess.hasAccess(this)) pending?.let { open(it) }
    }
    companion object {
        const val EXTRA_SOURCE = "EXTRA_SOURCE"
        const val EXTRA_FREED_BYTES = "EXTRA_FREED_BYTES"
        const val EXTRA_COMPRESS = "EXTRA_COMPRESS"
        const val EXTRA_ORIGINAL_BYTES = "EXTRA_ORIGINAL_BYTES"
        const val EXTRA_COMPRESSED_BYTES = "EXTRA_COMPRESSED_BYTES"
    }
}
