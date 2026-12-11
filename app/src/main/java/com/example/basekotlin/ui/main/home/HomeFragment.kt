package com.example.basekotlin.ui.main.home

import android.content.Intent
import android.os.Bundle
import android.os.Environment
import android.os.StatFs
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.LayoutInflater
import android.widget.TextView
import androidx.annotation.ColorInt
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.example.basekotlin.R
import com.example.basekotlin.base.BaseFragment
import com.example.basekotlin.data.junk.JunkRepository
import com.example.basekotlin.data.junk.JunkScanner
import com.example.basekotlin.permission.StorageAccess
import com.example.basekotlin.dialog.permission.FeaturePermissionGate
import com.example.basekotlin.databinding.FragmentHomeBinding
import com.example.basekotlin.databinding.ItemPortHomeFeatureBinding
import com.example.basekotlin.databinding.ItemPortHomeShortcutBinding
import com.example.basekotlin.databinding.ItemPortHomeTileBinding
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import com.example.basekotlin.base.tap

class HomeFragment : BaseFragment<FragmentHomeBinding>() {
    private var scanJob: Job? = null
    private val permissionGate = FeaturePermissionGate(this)
    override fun setBinding(
        inflater: LayoutInflater?, container: android.view.ViewGroup?, saveInstanceState: Bundle?
    ): FragmentHomeBinding = FragmentHomeBinding.inflate(requireNotNull(inflater), container, false)

    override fun initView() {
        colorFirstCharacter(
            binding.tvAppName, ContextCompat.getColor(requireContext(), R.color.orange_normal)
        )
        setFeature(
            binding.cardLargeFiles, R.drawable.ic_home_large_files, R.string.port_large_files
        )
        setFeature(
            binding.cardRarelyUsed, R.drawable.ic_home_rarely_used, R.string.port_home_rarely_used
        )
        setTile(binding.tilePhotos, R.drawable.ic_home_photos, R.string.port_photos)
        setTile(binding.tileVideos, R.drawable.ic_home_videos, R.string.port_videos)
        setShortcut(
            binding.cardDuplicate, R.drawable.ic_home_duplicate, R.string.port_home_duplicate
        )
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
        binding.btnCleanNow.tap {
            withStorageAccess {
                startActivity(
                    Intent(
                        requireContext(), TrashCleanupActivity::class.java
                    )
                )
            }
        }
        binding.cardLargeFiles.root.tap { withStorageAccess { openFileScan(FileScanActivity.LARGE) } }
        binding.cardRarelyUsed.root.tap {
            withUsageAccess {
                startActivity(Intent(requireContext(), RarelyUsedScanActivity::class.java))
            }
        }
        binding.cardDuplicate.root.tap { withStorageAccess { openFileScan(FileScanActivity.DUPLICATE) } }
        binding.tilePhotos.root.tap { withStorageAccess { openOptimizer(false) } }
        binding.tileVideos.root.tap { withStorageAccess { openOptimizer(true) } }
        binding.scWifi.root.tap { requireActivity().openSystemShortcut(SystemShortcut.WIFI) }
        binding.scMobile.root.tap { requireActivity().openSystemShortcut(SystemShortcut.MOBILE_NETWORK) }
        binding.scBattery.root.tap { requireActivity().openSystemShortcut(SystemShortcut.BATTERY_USAGE) }
        binding.scDateTime.root.tap { requireActivity().openSystemShortcut(SystemShortcut.DATE_TIME) }
        binding.scAppList.root.tap { requireActivity().openSystemShortcut(SystemShortcut.APP_LIST) }
        binding.scFileManager.root.tap { requireActivity().openSystemShortcut(SystemShortcut.FILE_MANAGER) }
        binding.scDisplay.root.tap { requireActivity().openSystemShortcut(SystemShortcut.DISPLAY) }
        binding.scDeviceInfo.root.tap { requireActivity().openSystemShortcut(SystemShortcut.DEVICE_INFO) }
    }

    override fun onResume() {
        super.onResume()
        if (view != null) {
            renderStorage()
            permissionGate.refresh()
            if (StorageAccess.hasAccess(requireContext())) scanJunk() else {
                binding.tvUsedPercent.text = getString(R.string.port_home_junk_size, "0 B")
                binding.ringScan.sweep = 0f
            }
        }
    }

    override fun onPause() {
        scanJob?.cancel()
        super.onPause()
    }

    override fun onHiddenChanged(hidden: Boolean) {
        super.onHiddenChanged(hidden)
        if (hidden) scanJob?.cancel()
        else if (isResumed && view != null) {
            renderStorage()
            if (StorageAccess.hasAccess(requireContext())) scanJunk()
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
        binding.tvStorage.text = getString(
            R.string.port_storage_with_percent,
            storageValue,
            getString(R.string.port_home_used_percent, percent)
        )
    }

    private fun scanJunk() {
        if (scanJob?.isActive == true) return
        JunkRepository.lastResult?.also { showJunk(it.totalBytes) }
            ?: binding.tvUsedPercent.setText(R.string.port_home_scanning)
        scanJob =
            viewLifecycleOwner.lifecycleScope.launch { showJunk(JunkScanner.scan().totalBytes) }
    }

    private fun showJunk(bytes: Long) {
        binding.tvUsedPercent.text =
            android.text.format.Formatter.formatFileSize(requireContext(), bytes)
        binding.ringScan.sweep = if (bytes > 0) 360f else 0f
    }

    private fun withStorageAccess(action: () -> Unit) {
        permissionGate.runWithAccess(action)
    }

    private fun withUsageAccess(action: () -> Unit) {
        permissionGate.runWithUsageAccess(action)
    }

    private fun setFeature(card: ItemPortHomeFeatureBinding, icon: Int, title: Int) {
        card.ivIcon.setImageResource(icon)
        card.tvTitle.setText(title)
    }

    private fun colorFirstCharacter(textView: TextView, @ColorInt color: Int) {
        val text = textView.text
        if (text.isNullOrEmpty()) return
        val styledText = SpannableString(text)
        val firstCharacterEnd = Character.charCount(Character.codePointAt(text, 0))
        styledText.setSpan(
            ForegroundColorSpan(color), 0, firstCharacterEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )
        textView.text = styledText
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
        startActivity(
            Intent(
                requireContext(), FileScanActivity::class.java
            ).putExtra(FileScanActivity.EXTRA_MODE, mode)
        )
    }

    private fun openOptimizer(video: Boolean) {
        startActivity(
            Intent(
                requireContext(), OptimizerScanActivity::class.java
            ).putExtra(OptimizerActivity.EXTRA_VIDEO, video)
        )
    }

    override fun onDestroyView() {
        scanJob?.cancel()
        scanJob = null
        super.onDestroyView()
    }
}
