package com.example.basekotlin.ui.main.cleanup

import android.app.AppOpsManager
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Build
import android.os.Process
import android.provider.MediaStore
import android.provider.Settings
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import com.bumptech.glide.Glide
import com.example.basekotlin.R
import com.example.basekotlin.base.BaseFragment
import com.example.basekotlin.databinding.FragmentCleanupBinding
import com.example.basekotlin.databinding.ItemPortCleanupPillBinding
import com.example.basekotlin.databinding.ItemPortCleanupRowBinding
import com.example.basekotlin.databinding.ItemPortCleanupTileBinding
import com.example.basekotlin.permission.StorageAccess
import com.example.basekotlin.ui.main.home.FileScanActivity
import com.example.basekotlin.ui.main.home.OptimizerActivity
import com.example.basekotlin.ui.main.home.OptimizerScanActivity
import com.example.basekotlin.ui.main.home.RarelyUsedScanActivity
import com.example.basekotlin.ui.main.home.SystemShortcut
import com.example.basekotlin.ui.main.home.openSystemShortcut
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class CleanupFragment : BaseFragment<FragmentCleanupBinding>() {
    private var pendingStorageAction: (() -> Unit)? = null
    private val legacyStorageLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()) {
        if (StorageAccess.hasAccess(requireContext()))
            pendingStorageAction?.also { pendingStorageAction = null; it() }
    }
    private var pendingUsageAction: (() -> Unit)? = null

    override fun setBinding(inflater: LayoutInflater?, container: ViewGroup?, saveInstanceState: Bundle?) =
        FragmentCleanupBinding.inflate(requireNotNull(inflater), container, false)

    override fun initView() {
        Glide.with(this).load("file:///android_asset/ui/cleanup/img_folder.webp").into(binding.ivFolder)
        setTile(binding.tilePhotos, R.drawable.ic_cleanup_photos, R.string.port_photos)
        setTile(binding.tileVideos, R.drawable.ic_cleanup_videos, R.string.port_videos)
        setPill(binding.pillSimilar, R.drawable.ic_cleanup_similar, R.string.port_similar_photos)
        setPill(binding.pillDuplicate, R.drawable.ic_cleanup_duplicate, R.string.port_duplicate_files)
        setPill(binding.pillLarge, R.drawable.ic_home_large_files, R.string.port_large_files)
        setPill(binding.pillScreenshot, R.drawable.ic_cleanup_screenshot, R.string.port_screenshots)
        setRow(binding.rowRarelyUsed, R.drawable.ic_cleanup_rarely_used,
            R.string.port_home_rarely_used, R.string.port_rarely_desc)
        setRow(binding.rowAppsList, R.drawable.ic_cleanup_list,
            R.string.port_apps, R.string.port_apps_desc)
    }

    override fun bindView() {
        binding.tilePhotos.root.setOnClickListener { withStorageAccess { openOptimizer(false) } }
        binding.tileVideos.root.setOnClickListener { withStorageAccess { openOptimizer(true) } }
        binding.pillSimilar.root.setOnClickListener { withStorageAccess { openScan(FileScanActivity.SIMILAR) } }
        binding.pillDuplicate.root.setOnClickListener { withStorageAccess { openScan(FileScanActivity.DUPLICATE) } }
        binding.pillLarge.root.setOnClickListener { withStorageAccess { openScan(FileScanActivity.LARGE) } }
        binding.pillScreenshot.root.setOnClickListener { withStorageAccess { openScan(FileScanActivity.SCREENSHOT) } }
        binding.rowRarelyUsed.root.setOnClickListener { withUsageAccess {
            startActivity(Intent(requireContext(), RarelyUsedScanActivity::class.java))
        } }
        binding.rowAppsList.root.setOnClickListener { requireActivity().openSystemShortcut(SystemShortcut.APP_LIST) }
    }

    override fun onResume() {
        super.onResume()
        if (view == null) return
        if (StorageAccess.hasAccess(requireContext())) {
            pendingStorageAction?.also { pendingStorageAction = null; it() }
            renderCounts()
        } else {
            binding.tilePhotos.tvCount.setText(R.string.port_permission_required)
            binding.tileVideos.tvCount.setText(R.string.port_permission_required)
        }
        if (hasUsageAccess()) pendingUsageAction?.also { pendingUsageAction = null; it() }
    }

    private fun renderCounts() {
        viewLifecycleOwner.lifecycleScope.launch {
            val photos = mediaCount(MediaStore.Images.Media.EXTERNAL_CONTENT_URI)
            val videos = mediaCount(MediaStore.Video.Media.EXTERNAL_CONTENT_URI)
            binding.tilePhotos.tvCount.text = getString(R.string.port_photos_count, photos)
            binding.tileVideos.tvCount.text = getString(R.string.port_videos_count, videos)
        }
    }

    private suspend fun mediaCount(uri: Uri) = withContext(Dispatchers.IO) {
        requireContext().contentResolver.query(uri, arrayOf(MediaStore.MediaColumns._ID), null, null, null)
            ?.use { it.count } ?: 0
    }

    private fun setTile(tile: ItemPortCleanupTileBinding, icon: Int, title: Int) {
        tile.ivIcon.setImageResource(icon)
        tile.tvTitle.setText(title)
    }
    private fun setPill(pill: ItemPortCleanupPillBinding, icon: Int, title: Int) {
        pill.ivIcon.setImageResource(icon)
        pill.tvTitle.setText(title)
    }
    private fun setRow(row: ItemPortCleanupRowBinding, icon: Int, title: Int, desc: Int) {
        row.ivIcon.setImageResource(icon)
        row.tvTitle.setText(title)
        row.tvDesc.setText(desc)
    }
    private fun openScan(mode: String) {
        startActivity(Intent(requireContext(), FileScanActivity::class.java).putExtra(FileScanActivity.EXTRA_MODE, mode))
    }
    private fun openOptimizer(video: Boolean) {
        startActivity(Intent(requireContext(), OptimizerScanActivity::class.java).putExtra(OptimizerActivity.EXTRA_VIDEO, video))
    }
    private fun withStorageAccess(action: () -> Unit) {
        if (StorageAccess.hasAccess(requireContext())) action() else {
            pendingStorageAction = action
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R)
                startActivity(StorageAccess.settingsIntent(requireContext()))
            else legacyStorageLauncher.launch(StorageAccess.legacyPermissions)
        }
    }
    private fun hasUsageAccess(): Boolean {
        val ops = requireContext().getSystemService(AppOpsManager::class.java)
        return ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(),
            requireContext().packageName) == AppOpsManager.MODE_ALLOWED
    }
    private fun withUsageAccess(action: () -> Unit) {
        if (hasUsageAccess()) action() else {
            pendingUsageAction = action
            startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
        }
    }
}
