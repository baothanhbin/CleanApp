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

    override fun bindView() {
        binding.tilePhotos.tap { withStorageAccess { openOptimizer(false) } }
        binding.tileVideos.tap { withStorageAccess { openOptimizer(true) } }
        binding.pillSimilar.tap { withStorageAccess { openScan(FileScanActivity.SIMILAR) } }
        binding.pillDuplicate.tap { withStorageAccess { openScan(FileScanActivity.DUPLICATE) } }
        binding.pillLarge.tap { withStorageAccess { openScan(FileScanActivity.LARGE) } }
        binding.pillScreenshot.tap { withStorageAccess { openScan(FileScanActivity.SCREENSHOT) } }
        binding.rowRarelyUsed.tap {
            withUsageAccess {
                startActivity(Intent(requireContext(), RarelyUsedScanActivity::class.java))
            }
        }
        binding.rowAppsList.tap { requireActivity().openSystemShortcut(SystemShortcut.APP_LIST) }
    }

    override fun onResume() {
        super.onResume()
        if (view == null || isHidden) return
        permissionGate.refresh()
        if (StorageAccess.hasAccess(requireContext())) {
            renderCounts()
        } else {
            binding.tvPhotosCount.setText(R.string.permission_required)
            binding.tvVideosCount.setText(R.string.permission_required)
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
                binding.tvPhotosCount.setText(R.string.permission_required)
                binding.tvVideosCount.setText(R.string.permission_required)
            }
        }
    }

    private fun renderCounts() {
        countJob?.cancel()
        countJob = viewLifecycleOwner.lifecycleScope.launch {
            val photos = mediaCount(MediaStore.Images.Media.EXTERNAL_CONTENT_URI)
            val videos = mediaCount(MediaStore.Video.Media.EXTERNAL_CONTENT_URI)
            binding.tvPhotosCount.text = getString(R.string.photos_count, photos)
            binding.tvVideosCount.text = getString(R.string.videos_count, videos)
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
