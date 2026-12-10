package com.example.basekotlin.ui.main.home

import android.content.Intent
import android.app.AppOpsManager
import android.os.Bundle
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.Process
import android.provider.Settings
import android.view.LayoutInflater
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import com.example.basekotlin.R
import com.example.basekotlin.base.BaseFragment
import com.example.basekotlin.data.junk.JunkRepository
import com.example.basekotlin.data.junk.JunkScanner
import com.example.basekotlin.permission.StorageAccess
import com.example.basekotlin.databinding.FragmentHomeBinding
import com.example.basekotlin.databinding.ItemPortHomeFeatureBinding
import com.example.basekotlin.databinding.ItemPortHomeShortcutBinding
import com.example.basekotlin.databinding.ItemPortHomeTileBinding
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

class HomeFragment : BaseFragment<FragmentHomeBinding>() {
    private var scanJob: Job? = null
    private var pendingStorageAction: (() -> Unit)? = null
    private val legacyStorageLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()) {
        if (StorageAccess.hasAccess(requireContext())) {
            pendingStorageAction?.also { pendingStorageAction = null; it() }
            scanJunk()
        }
    }
    private var pendingUsageAction: (() -> Unit)? = null
    override fun setBinding(inflater: LayoutInflater?, container: android.view.ViewGroup?, saveInstanceState: Bundle?): FragmentHomeBinding =
        FragmentHomeBinding.inflate(requireNotNull(inflater), container, false)

    override fun initView() {
        setFeature(binding.cardLargeFiles, R.drawable.ic_home_large_files, R.string.port_large_files)
        setFeature(binding.cardRarelyUsed, R.drawable.ic_home_rarely_used, R.string.port_home_rarely_used)
        setTile(binding.tilePhotos, R.drawable.ic_home_photos, R.string.port_photos)
        setTile(binding.tileVideos, R.drawable.ic_home_videos, R.string.port_videos)
        setShortcut(binding.cardDuplicate, R.drawable.ic_home_duplicate, R.string.port_home_duplicate)
        setShortcut(binding.scWifi, R.drawable.ic_home_wifi, R.string.port_home_wifi)
        setShortcut(binding.scMobile, R.drawable.ic_home_network_cell, R.string.port_home_mobile)
        setShortcut(binding.scBattery, R.drawable.ic_home_battery, R.string.port_home_battery)
        setShortcut(binding.scDateTime, R.drawable.ic_home_access_time, R.string.port_home_datetime)
        setShortcut(binding.scAppList, R.drawable.ic_home_list, R.string.port_apps)
        setShortcut(binding.scFileManager, R.drawable.ic_home_topic, R.string.port_home_files)
        setShortcut(binding.scDisplay, R.drawable.ic_home_display, R.string.port_home_display)
        setShortcut(binding.scDeviceInfo, R.drawable.ic_home_info, R.string.port_device)
        renderStorage()
    }

    override fun bindView() {
        binding.btnCleanNow.setOnClickListener { withStorageAccess { startActivity(Intent(requireContext(), TrashCleanupActivity::class.java)) } }
        binding.cardLargeFiles.root.setOnClickListener { withStorageAccess { openFileScan(FileScanActivity.LARGE) } }
        binding.cardRarelyUsed.root.setOnClickListener { withUsageAccess {
            startActivity(Intent(requireContext(), RarelyUsedScanActivity::class.java))
        } }
        binding.cardDuplicate.root.setOnClickListener { withStorageAccess { openFileScan(FileScanActivity.DUPLICATE) } }
        binding.tilePhotos.root.setOnClickListener { withStorageAccess { openOptimizer(false) } }
        binding.tileVideos.root.setOnClickListener { withStorageAccess { openOptimizer(true) } }
        binding.scWifi.root.setOnClickListener { requireActivity().openSystemShortcut(SystemShortcut.WIFI) }
        binding.scMobile.root.setOnClickListener { requireActivity().openSystemShortcut(SystemShortcut.MOBILE_NETWORK) }
        binding.scBattery.root.setOnClickListener { requireActivity().openSystemShortcut(SystemShortcut.BATTERY_USAGE) }
        binding.scDateTime.root.setOnClickListener { requireActivity().openSystemShortcut(SystemShortcut.DATE_TIME) }
        binding.scAppList.root.setOnClickListener { requireActivity().openSystemShortcut(SystemShortcut.APP_LIST) }
        binding.scFileManager.root.setOnClickListener { requireActivity().openSystemShortcut(SystemShortcut.FILE_MANAGER) }
        binding.scDisplay.root.setOnClickListener { requireActivity().openSystemShortcut(SystemShortcut.DISPLAY) }
        binding.scDeviceInfo.root.setOnClickListener { requireActivity().openSystemShortcut(SystemShortcut.DEVICE_INFO) }
    }

    override fun onResume() {
        super.onResume()
        if (view != null) {
            renderStorage()
            if (StorageAccess.hasAccess(requireContext())) {
                pendingStorageAction?.also { pendingStorageAction = null; it() }
                scanJunk()
            } else {
                binding.tvUsedPercent.text = getString(R.string.port_home_junk_size, "0 B")
                binding.ringScan.sweep = 0f
            }
            if (hasUsageAccess()) pendingUsageAction?.also { pendingUsageAction = null; it() }
        }
    }

    private fun renderStorage() {
        val stat = StatFs(Environment.getDataDirectory().path)
        val total = stat.totalBytes.coerceAtLeast(1L)
        val used = total - stat.availableBytes
        val percent = ((used * 100) / total).toInt()
        val storageValue = getString(
            R.string.port_home_storage_value,
            android.text.format.Formatter.formatFileSize(requireContext(), used),
            android.text.format.Formatter.formatFileSize(requireContext(), total)
        )
        binding.tvStorage.text = getString(R.string.port_storage_with_percent,
            storageValue, getString(R.string.port_home_used_percent, percent))
    }

    private fun scanJunk() {
        if (scanJob?.isActive == true) return
        JunkRepository.lastResult?.also { showJunk(it.totalBytes) }
            ?: binding.tvUsedPercent.setText(R.string.port_home_scanning)
        scanJob = viewLifecycleOwner.lifecycleScope.launch { showJunk(JunkScanner.scan().totalBytes) }
    }

    private fun showJunk(bytes: Long) {
        binding.tvUsedPercent.text = android.text.format.Formatter.formatFileSize(requireContext(), bytes)
        binding.ringScan.sweep = if (bytes > 0) 360f else 0f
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

    private fun setFeature(card: ItemPortHomeFeatureBinding, icon: Int, title: Int) {
        card.ivIcon.setImageResource(icon)
        card.tvTitle.setText(title)
    }
    private fun setTile(tile: ItemPortHomeTileBinding, icon: Int, title: Int) {
        tile.ivIcon.setImageResource(icon)
        tile.tvTitle.setText(title)
    }
    private fun setShortcut(row: ItemPortHomeShortcutBinding, icon: Int, title: Int) {
        row.ivIcon.setImageResource(icon)
        row.tvTitle.setText(title)
    }

    private fun openFileScan(mode: String) {
        startActivity(Intent(requireContext(), FileScanActivity::class.java)
            .putExtra(FileScanActivity.EXTRA_MODE, mode))
    }

    private fun openOptimizer(video: Boolean) {
        startActivity(Intent(requireContext(), OptimizerScanActivity::class.java)
            .putExtra(OptimizerActivity.EXTRA_VIDEO, video))
    }

    override fun onDestroyView() {
        scanJob?.cancel()
        scanJob = null
        super.onDestroyView()
    }
}
