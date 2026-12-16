package com.example.basekotlin.ui.main.home

import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.os.Environment
import android.os.StatFs
import android.text.SpannableString
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextPaint
import android.text.style.AbsoluteSizeSpan
import android.text.style.ForegroundColorSpan
import android.text.style.MetricAffectingSpan
import android.util.TypedValue
import android.view.LayoutInflater
import android.widget.TextView
import androidx.annotation.ColorInt
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.lifecycle.lifecycleScope
import com.example.basekotlin.R
import com.example.basekotlin.base.BaseFragment
import com.example.basekotlin.data.junk.JunkRepository
import com.example.basekotlin.data.junk.JunkScanner
import com.example.basekotlin.permission.StorageAccess
import com.example.basekotlin.dialog.permission.FeaturePermissionGate
import com.example.basekotlin.databinding.FragmentHomeBinding
import com.example.basekotlin.databinding.ItemHomeFeatureBinding
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import com.example.basekotlin.base.tap
import com.example.basekotlin.ui.duplicate.DuplicateFileScanActivity
import com.example.basekotlin.ui.largefile.LargeFileScanActivity
import com.example.basekotlin.ui.optimizer.OptimizerActivity
import com.example.basekotlin.ui.optimizer.OptimizerScanActivity
import com.example.basekotlin.ui.rarelyused.RarelyUsedScanActivity
import com.example.basekotlin.ui.trash_cleanup.TrashCleanupActivity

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
            binding.cardLargeFiles, R.drawable.ic_home_large_files, R.string.large_files
        )
        setFeature(
            binding.cardRarelyUsed, R.drawable.ic_home_rarely_used, R.string.home_rarely_used
        )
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
        binding.cardLargeFiles.cardGlass.tap {
            withStorageAccess {
                startActivity(Intent(requireContext(), LargeFileScanActivity::class.java))
            }
        }
        binding.cardRarelyUsed.cardGlass.tap {
            withUsageAccess {
                startActivity(Intent(requireContext(), RarelyUsedScanActivity::class.java))
            }
        }
        binding.cardDuplicate.tap {
            withStorageAccess {
                startActivity(Intent(requireContext(), DuplicateFileScanActivity::class.java))
            }
        }
        binding.tilePhotos.tap { withStorageAccess { openOptimizer(false) } }
        binding.tileVideos.tap { withStorageAccess { openOptimizer(true) } }
        binding.scWifi.tap { requireActivity().openSystemShortcut(SystemShortcut.WIFI) }
        binding.scMobile.tap { requireActivity().openSystemShortcut(SystemShortcut.MOBILE_NETWORK) }
        binding.scBattery.tap { requireActivity().openSystemShortcut(SystemShortcut.BATTERY_USAGE) }
        binding.scDateTime.tap { requireActivity().openSystemShortcut(SystemShortcut.DATE_TIME) }
        binding.scAppList.tap { requireActivity().openSystemShortcut(SystemShortcut.APP_LIST) }
        binding.scFileManager.tap { requireActivity().openSystemShortcut(SystemShortcut.FILE_MANAGER) }
        binding.scDisplay.tap { requireActivity().openSystemShortcut(SystemShortcut.DISPLAY) }
        binding.scDeviceInfo.tap { requireActivity().openSystemShortcut(SystemShortcut.DEVICE_INFO) }
    }

    override fun onResume() {
        super.onResume()
        if (view != null && !isHidden) {
            renderStorage()
            permissionGate.refresh()
            if (StorageAccess.hasAccess(requireContext())) scanJunk() else {
                showSize(0L)
                binding.AroundScan.stopScan()
                binding.AroundScan.sweep = 0f
                setCleanNowScanning(false)
            }
        }
    }

    override fun onPause() {
        scanJob?.cancel()
        binding.AroundScan.stopScan()
        setCleanNowScanning(false)
        super.onPause()
    }

    override fun onHiddenChanged(hidden: Boolean) {
        super.onHiddenChanged(hidden)
        if (hidden) {
            scanJob?.cancel()
            binding.AroundScan.stopScan()
            setCleanNowScanning(false)
        }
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
            R.string.home_storage_value,
            android.text.format.Formatter.formatFileSize(requireContext(), used),
            android.text.format.Formatter.formatFileSize(requireContext(), total)
        )
        val usedPercent = getString(R.string.home_used_percent, percent)
        binding.tvStorage.text = storageValue
        val text = getString(R.string.storage_percent_parenthesized, usedPercent)
        binding.tvStoragePercent.text = SpannableString(text).apply {
            val start = text.indexOf(usedPercent)
            if (start >= 0) {
                setSpan(
                    ForegroundColorSpan(ContextCompat.getColor(requireContext(), R.color.orange_normal)),
                    start,
                    start + usedPercent.length,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )
            }
        }
    }

    private fun scanJunk() {
        val cached = JunkRepository.lastResult
        if (cached != null && JunkRepository.isFresh()) {
            showSize(cached.totalBytes)
            binding.AroundScan.stopScan()
            binding.AroundScan.sweep = if (cached.totalBytes > 0) 360f else 0f
            setCleanNowScanning(false)
            return
        }
        if (scanJob?.isActive == true) return
        cached?.also { showSize(it.totalBytes) } ?: run {
            binding.tvUsedPercent.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            binding.tvUsedPercent.setText(R.string.home_scanning)
        }
        binding.AroundScan.startScan()
        setCleanNowScanning(true)
        scanJob =
            viewLifecycleOwner.lifecycleScope.launch { showJunk(JunkScanner.scan().totalBytes) }
    }

    private fun showJunk(bytes: Long) {
        binding.AroundScan.finishScan {
            if (bytes == 0L) binding.AroundScan.stopScan()
            setCleanNowScanning(false)
        }
        showSize(bytes)
        binding.AroundScan.sweep = if (bytes > 0) 360f else 0f
    }

    private fun showSize(bytes: Long) {
        val formatted = android.text.format.Formatter.formatFileSize(requireContext(), bytes)
        val split = formatted.lastIndexOfAny(charArrayOf(' ', '\u00A0', '\u202F'))
        val value = if (split >= 0) formatted.substring(0, split) else formatted
        val unit = if (split >= 0) formatted.substring(split + 1) else ""

        binding.tvUsedPercent.setTextSize(TypedValue.COMPLEX_UNIT_SP, 57f)
        binding.tvUsedPercent.text = SpannableStringBuilder(value).apply {
            if (unit.isNotEmpty()) {
                val start = length
                append(unit)
                val end = length
                setSpan(AbsoluteSizeSpan(20, true), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                ResourcesCompat.getFont(requireContext(), R.font.plus_jakarta_sans_semibold)?.let {
                    setSpan(CustomTypefaceSpan(it), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
            }
        }
    }

    private class CustomTypefaceSpan(private val typeface: Typeface) : MetricAffectingSpan() {
        override fun updateDrawState(tp: TextPaint) {
            tp.typeface = typeface
        }

        override fun updateMeasureState(tp: TextPaint) {
            tp.typeface = typeface
        }
    }

    private fun setCleanNowScanning(scanning: Boolean) {
        binding.btnCleanNow.apply {
            isEnabled = !scanning
            setText(if (scanning) R.string.home_button_scanning else R.string.clean_now)
            contentDescription = text
        }
    }

    private fun withStorageAccess(action: () -> Unit) {
        permissionGate.runWithAccess(action)
    }

    private fun withUsageAccess(action: () -> Unit) {
        permissionGate.runWithUsageAccess(action)
    }

    private fun setFeature(card: ItemHomeFeatureBinding, icon: Int, title: Int) {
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
