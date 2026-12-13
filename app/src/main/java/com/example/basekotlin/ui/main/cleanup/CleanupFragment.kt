package com.example.basekotlin.ui.main.cleanup

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.lifecycle.lifecycleScope
import com.bumptech.glide.Glide
import com.example.basekotlin.R
import com.example.basekotlin.base.BaseFragment
import com.example.basekotlin.databinding.FragmentCleanupBinding
import com.example.basekotlin.databinding.ItemCleanupPillBinding
import com.example.basekotlin.databinding.ItemCleanupRowBinding
import com.example.basekotlin.databinding.ItemCleanupTileBinding
import com.example.basekotlin.permission.StorageAccess
import com.example.basekotlin.dialog.permission.FeaturePermissionGate
import com.example.basekotlin.ui.files.FileScanActivity
import com.example.basekotlin.ui.main.home.OptimizerActivity
import com.example.basekotlin.ui.main.home.OptimizerScanActivity
import com.example.basekotlin.ui.main.home.RarelyUsedScanActivity
import com.example.basekotlin.ui.main.home.SystemShortcut
import com.example.basekotlin.ui.main.home.openSystemShortcut
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.example.basekotlin.base.tap

class CleanupFragment : BaseFragment<FragmentCleanupBinding>() {
    private val permissionGate = FeaturePermissionGate(this).apply { continueAfterGrant = true }
    private var countJob: Job? = null

    override fun setBinding(
        inflater: LayoutInflater?, container: ViewGroup?, saveInstanceState: Bundle?
    ) = FragmentCleanupBinding.inflate(requireNotNull(inflater), container, false)

    override fun initView() {
        Glide.with(this).load("file:///android_asset/ui/cleanup/img_folder_orange.png")
            .into(binding.ivFolder)
        setTile(binding.tilePhotos, R.drawable.ic_cleanup_photos, R.string.photos)
        setTile(binding.tileVideos, R.drawable.ic_cleanup_videos, R.string.videos)
        setPill(binding.pillSimilar, R.drawable.ic_cleanup_similar, R.string.similar_photos)
        setPill(binding.pillDuplicate, R.drawable.ic_cleanup_duplicate, R.string.duplicate_files)
        setPill(binding.pillLarge, R.drawable.ic_home_large_files, R.string.large_files)
        setPill(binding.pillScreenshot, R.drawable.ic_cleanup_screenshot, R.string.screenshots)
        setRow(
            binding.rowRarelyUsed,
            R.drawable.ic_cleanup_rarely_used,
            R.string.home_rarely_used,
            R.string.rarely_desc
        )
        setRow(
            binding.rowAppsList, R.drawable.ic_cleanup_list, R.string.apps, R.string.apps_desc
        )
    }

    override fun bindView() {
        binding.tilePhotos.root.tap { withStorageAccess { openOptimizer(false) } }
        binding.tileVideos.root.tap { withStorageAccess { openOptimizer(true) } }
        binding.pillSimilar.root.tap { withStorageAccess { openScan(FileScanActivity.SIMILAR) } }
        binding.pillDuplicate.root.tap { withStorageAccess { openScan(FileScanActivity.DUPLICATE) } }
        binding.pillLarge.root.tap { withStorageAccess { openScan(FileScanActivity.LARGE) } }
        binding.pillScreenshot.root.tap { withStorageAccess { openScan(FileScanActivity.SCREENSHOT) } }
        binding.rowRarelyUsed.root.tap {
            withUsageAccess {
                startActivity(Intent(requireContext(), RarelyUsedScanActivity::class.java))
            }
        }
        binding.rowAppsList.root.tap { requireActivity().openSystemShortcut(SystemShortcut.APP_LIST) }
    }

    override fun onResume() {
        super.onResume()
        if (view == null || isHidden) return
        permissionGate.refresh()
        if (StorageAccess.hasAccess(requireContext())) {
            renderCounts()
        } else {
            binding.tilePhotos.tvCount.setText(R.string.permission_required)
            binding.tileVideos.tvCount.setText(R.string.permission_required)
        }
    }

    override fun onPause() {
        countJob?.cancel()
        super.onPause()
    }

    override fun onHiddenChanged(hidden: Boolean) {
        super.onHiddenChanged(hidden)
        if (hidden) {
            countJob?.cancel()
        } else if (isResumed && view != null) {
            if (StorageAccess.hasAccess(requireContext())) renderCounts()
            else {
                binding.tilePhotos.tvCount.setText(R.string.permission_required)
                binding.tileVideos.tvCount.setText(R.string.permission_required)
            }
        }
    }

    private fun renderCounts() {
        countJob?.cancel()
        countJob = viewLifecycleOwner.lifecycleScope.launch {
            val photos = mediaCount(MediaStore.Images.Media.EXTERNAL_CONTENT_URI)
            val videos = mediaCount(MediaStore.Video.Media.EXTERNAL_CONTENT_URI)
            binding.tilePhotos.tvCount.text = getString(R.string.photos_count, photos)
            binding.tileVideos.tvCount.text = getString(R.string.videos_count, videos)
        }
    }

    override fun onDestroyView() {
        countJob?.cancel()
        countJob = null
        super.onDestroyView()
    }

    private suspend fun mediaCount(uri: Uri) = withContext(Dispatchers.IO) {
        requireContext().contentResolver.query(
            uri, arrayOf(MediaStore.MediaColumns._ID), null, null, null
        )?.use { it.count } ?: 0
    }

    private fun setTile(tile: ItemCleanupTileBinding, icon: Int, title: Int) {
        tile.ivIcon.setImageResource(icon)
        tile.tvTitle.setText(title)
    }

    private fun setPill(pill: ItemCleanupPillBinding, icon: Int, title: Int) {
        pill.ivIcon.setImageResource(icon)
        pill.tvTitle.setText(title)
    }

    private fun setRow(row: ItemCleanupRowBinding, icon: Int, title: Int, desc: Int) {
        row.ivIcon.setImageResource(icon)
        row.tvTitle.setText(title)
        row.tvDesc.setText(desc)
    }

    private fun openScan(mode: String) {
        startActivity(
            Intent(requireContext(), FileScanActivity::class.java).putExtra(
                FileScanActivity.EXTRA_MODE, mode
            )
        )
    }

    private fun openOptimizer(video: Boolean) {
        startActivity(
            Intent(requireContext(), OptimizerScanActivity::class.java).putExtra(
                OptimizerActivity.EXTRA_VIDEO, video
            )
        )
    }

    private fun withStorageAccess(action: () -> Unit) {
        permissionGate.runWithAccess(action)
    }

    private fun withUsageAccess(action: () -> Unit) {
        permissionGate.runWithUsageAccess(action)
    }
}
