package com.example.basekotlin.ui.main.channel

import android.os.Bundle
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updateLayoutParams
import androidx.core.view.doOnPreDraw
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.basekotlin.R
import com.example.basekotlin.base.BaseFragment
import com.example.basekotlin.base.tap
import com.example.basekotlin.databinding.FragmentChannelBinding
import com.example.basekotlin.ui.main.MainActivity
import com.example.basekotlin.ui.main.MainPagerAdapter
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch

@AndroidEntryPoint
class ChannelFragment : BaseFragment<FragmentChannelBinding>() {

    private val viewModel: ChannelViewModel by viewModels()

    override fun setBinding(
        inflater: LayoutInflater?,
        container: ViewGroup?,
        saveInstanceState: Bundle?,
    ): FragmentChannelBinding {
        return FragmentChannelBinding.inflate(requireNotNull(inflater), container, false)
    }

    override fun initView() {
        applySystemBarInsets()
        observeUiState()
        refreshGlassBackdrop()
    }

    override fun onResume() {
        super.onResume()
        if (view != null) refreshGlassBackdrop()
    }

    fun refreshGlassBackdrop() {
        if (view == null) return
        binding.topBar.backdropSource = null
        binding.topBar.doOnPreDraw {
            binding.topBar.backdropSource = binding.backgroundBackdrop
            binding.topBar.enableDynamicBackground = true
            binding.topBar.invalidate()
            binding.topBar.postOnAnimation { binding.topBar.invalidate() }
        }
    }

    override fun bindView() {
        binding.ivSettingsAction.setOnSafeClickListener {
            (requireActivity() as MainActivity).selectPage(MainPagerAdapter.SETTINGS_PAGE)
        }
    }

    private fun applySystemBarInsets() {
        val topBarTopMargin =
            (binding.topBar.layoutParams as androidx.constraintlayout.widget.ConstraintLayout.LayoutParams).topMargin

        ViewCompat.setOnApplyWindowInsetsListener(binding.contentContainer) { _, insets ->
            val statusBars = insets.getInsets(WindowInsetsCompat.Type.statusBars())
            binding.topBar.updateLayoutParams<androidx.constraintlayout.widget.ConstraintLayout.LayoutParams> {
                topMargin = topBarTopMargin + statusBars.top
            }
            insets
        }
        ViewCompat.requestApplyInsets(binding.contentContainer)
    }

    private fun observeUiState() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.uiState.collect(::render)
            }
        }
    }

    private fun render(state: ChannelViewModel.ChannelUiState) {
        binding.tvChannelTitle.setText(R.string.channel)
        binding.tvChannelHeadline.setText(R.string.channel)
        binding.tvChannelPreviewMessage.setText(state.previewMessageRes)
    }

    override fun onDestroyView() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.contentContainer, null)
        super.onDestroyView()
    }
}
