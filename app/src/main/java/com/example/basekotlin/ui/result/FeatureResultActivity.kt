package com.example.basekotlin.ui.result

import android.content.Intent
import android.os.Bundle
import android.text.format.Formatter
import androidx.core.view.isVisible
import com.example.basekotlin.base.BaseActivity
import com.example.basekotlin.base.tap
import com.example.basekotlin.databinding.ActivityFeatureResultBinding
import com.example.basekotlin.dialog.permission.FeaturePermissionGate
import com.example.basekotlin.ui.duplicate.DuplicateFileScanActivity
import com.example.basekotlin.ui.largefile.LargeFileScanActivity
import com.example.basekotlin.ui.optimizer.OptimizerActivity
import com.example.basekotlin.ui.optimizer.OptimizerScanActivity
import com.example.basekotlin.ui.screenshot.ScreenshotCleanerScanActivity
import com.example.basekotlin.ui.similar.SimilarPhotoScanActivity

class FeatureResultActivity :
    BaseActivity<ActivityFeatureResultBinding>(ActivityFeatureResultBinding::inflate) {

    private val permissionGate = FeaturePermissionGate(this)

    private enum class Suggestion {
        LARGE, SIMILAR, DUPLICATE, SCREENSHOTS, PHOTO, VIDEO
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding.ringDone.sweep = 360f
        val compress = intent.getBooleanExtra(EXTRA_COMPRESS, false)
        val freed = intent.getLongExtra(EXTRA_FREED_BYTES, 0)
        val originalBytes = intent.getLongExtra(EXTRA_ORIGINAL_BYTES, 0)
        val compressedBytes = intent.getLongExtra(EXTRA_COMPRESSED_BYTES, 0)
        binding.tvHeadingCompress.isVisible = compress
        binding.tvHeadingReleased.isVisible = !compress
        val showCompressSizes = compress && originalBytes > 0 && compressedBytes > 0
        binding.layoutCompressSize.isVisible = showCompressSizes
        binding.tvReleased.isVisible = !showCompressSizes
        if (showCompressSizes) {
            binding.tvOriginalSize.text = Formatter.formatFileSize(this, originalBytes)
            binding.tvCompressedSize.text = Formatter.formatFileSize(this, compressedBytes)
        } else {
            binding.tvReleased.text = Formatter.formatFileSize(this, freed)
        }

        val source = intent.getStringExtra(EXTRA_SOURCE).orEmpty()
        val (hero, rows) = when (source) {
            SOURCE_SIMILAR -> Suggestion.LARGE to listOf(
                Suggestion.SCREENSHOTS, Suggestion.DUPLICATE
            )

            SOURCE_DUPLICATE -> Suggestion.SIMILAR to listOf(
                Suggestion.DUPLICATE, Suggestion.SCREENSHOTS
            )

            SOURCE_SCREENSHOT -> Suggestion.DUPLICATE to listOf(Suggestion.PHOTO, Suggestion.LARGE)
            "photo" -> Suggestion.LARGE to listOf(Suggestion.VIDEO, Suggestion.DUPLICATE)
            "video" -> Suggestion.LARGE to listOf(Suggestion.PHOTO, Suggestion.DUPLICATE)
            else -> Suggestion.SIMILAR to listOf(Suggestion.DUPLICATE, Suggestion.SCREENSHOTS)
        }

        binding.heroCardSimilar.isVisible = hero == Suggestion.SIMILAR
        binding.heroCardLarge.isVisible = hero == Suggestion.LARGE
        binding.heroCardDuplicate.isVisible = hero == Suggestion.DUPLICATE

        binding.rowPhoto.isVisible = Suggestion.PHOTO in rows
        binding.rowVideo.isVisible = Suggestion.VIDEO in rows
        binding.rowLarge.isVisible = Suggestion.LARGE in rows
        binding.rowDuplicate.isVisible = Suggestion.DUPLICATE in rows
        binding.rowScreenshots.isVisible = Suggestion.SCREENSHOTS in rows

        rows.forEach { suggestion ->
            when (suggestion) {
                Suggestion.PHOTO -> binding.rowPhoto
                Suggestion.VIDEO -> binding.rowVideo
                Suggestion.LARGE -> binding.rowLarge
                Suggestion.DUPLICATE -> binding.rowDuplicate
                Suggestion.SCREENSHOTS -> binding.rowScreenshots
                Suggestion.SIMILAR -> null
            }?.bringToFront()
        }

        binding.heroCardSimilar.tap { open(Suggestion.SIMILAR) }
        binding.btnClearNowSimilar.tap { open(Suggestion.SIMILAR) }
        binding.heroCardLarge.tap { open(Suggestion.LARGE) }
        binding.btnClearNowLarge.tap { open(Suggestion.LARGE) }
        binding.heroCardDuplicate.tap { open(Suggestion.DUPLICATE) }
        binding.btnClearNowDuplicate.tap { open(Suggestion.DUPLICATE) }

        binding.rowPhoto.tap { open(Suggestion.PHOTO) }
        binding.rowVideo.tap { open(Suggestion.VIDEO) }
        binding.rowLarge.tap { open(Suggestion.LARGE) }
        binding.rowDuplicate.tap { open(Suggestion.DUPLICATE) }
        binding.rowScreenshots.tap { open(Suggestion.SCREENSHOTS) }

        binding.ivBack.tap { finish() }
    }

    private fun open(suggestion: Suggestion) {
        permissionGate.runWithAccess { openGranted(suggestion) }
    }

    private fun openGranted(suggestion: Suggestion) {
        when (suggestion) {
            Suggestion.PHOTO, Suggestion.VIDEO -> startActivity(
                Intent(
                    this,
                    OptimizerScanActivity::class.java
                ).putExtra(OptimizerActivity.EXTRA_VIDEO, suggestion == Suggestion.VIDEO)
            )

            Suggestion.SIMILAR -> startActivity(Intent(this, SimilarPhotoScanActivity::class.java))
            Suggestion.DUPLICATE -> startActivity(
                Intent(
                    this, DuplicateFileScanActivity::class.java
                )
            )

            Suggestion.SCREENSHOTS -> startActivity(
                Intent(
                    this, ScreenshotCleanerScanActivity::class.java
                )
            )

            Suggestion.LARGE -> startActivity(Intent(this, LargeFileScanActivity::class.java))
        }
        finish()
    }

    override fun onResume() {
        super.onResume()
        permissionGate.refresh()
    }

    companion object {
        const val EXTRA_SOURCE = "EXTRA_SOURCE"
        const val EXTRA_FREED_BYTES = "EXTRA_FREED_BYTES"
        const val EXTRA_COMPRESS = "EXTRA_COMPRESS"
        const val EXTRA_ORIGINAL_BYTES = "EXTRA_ORIGINAL_BYTES"
        const val EXTRA_COMPRESSED_BYTES = "EXTRA_COMPRESSED_BYTES"

        const val SOURCE_LARGE = "large"
        const val SOURCE_DUPLICATE = "duplicate"
        const val SOURCE_SIMILAR = "similar"
        const val SOURCE_SCREENSHOT = "screenshot"
    }
}
