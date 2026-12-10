package com.example.basekotlin.ui.main.setting

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updateLayoutParams
import com.b9default.ui.language.LanguageSettingActivity
import com.example.basekotlin.base.BaseFragment
import com.example.basekotlin.base.gone
import com.example.basekotlin.base.tap
import com.example.basekotlin.databinding.FragmentSettingsBinding
import com.example.basekotlin.ui.about.AboutActivity
import com.example.basekotlin.ui.main.MainActivity
import com.example.basekotlin.ui.main.MainPagerAdapter
import com.example.basekotlin.util.InsertListManager
import com.example.basekotlin.util.SharedPreUtils
import com.example.basekotlin.util.SystemUtil
import com.example.basekotlin.util.rateApp
import com.example.basekotlin.util.feedbackApp
import com.example.basekotlin.util.shareApp

class SettingFragment : BaseFragment<FragmentSettingsBinding>() {

    override fun setBinding(
        inflater: LayoutInflater?,
        container: ViewGroup?,
        saveInstanceState: Bundle?,
    ): FragmentSettingsBinding {
        return FragmentSettingsBinding.inflate(requireNotNull(inflater), container, false)
    }

    override fun initView() {
        applySystemBarInsets()
        refreshSettings()
    }

    override fun bindView() {
        binding.btnLanguage.tap { startNextActivity(LanguageSettingActivity::class.java, null) }
        binding.btnShare.tap { requireActivity().shareApp() }
        binding.btnRateUs.tap { requireActivity().rateApp(binding.btnRateUs) }
        binding.btnFeedback.tap { requireActivity().feedbackApp() }
        binding.btnAbout.tap { startNextActivity(AboutActivity::class.java, null) }
    }

    override fun onResume() {
        super.onResume()
        if (view != null) refreshSettings()
    }

    private fun refreshSettings() {
        val codeLang = SystemUtil.getPreLanguage(requireContext())
        binding.tvLang.text = InsertListManager.getLanguageName(requireContext(), codeLang)
        binding.btnRateUs.visibility = View.VISIBLE
        if (SharedPreUtils.getInstance().isRated(requireContext())) binding.btnRateUs.gone()
    }

    private fun applySystemBarInsets() {
        val initialTopMargin =
            (binding.topBar.layoutParams as ConstraintLayout.LayoutParams).topMargin
        ViewCompat.setOnApplyWindowInsetsListener(binding.contentContainer) { _, insets ->
            val statusBar = insets.getInsets(WindowInsetsCompat.Type.statusBars())
            binding.topBar.updateLayoutParams<ConstraintLayout.LayoutParams> {
                topMargin = initialTopMargin + statusBar.top
            }
            insets
        }
        ViewCompat.requestApplyInsets(binding.contentContainer)
    }

    override fun onDestroyView() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.contentContainer, null)
        super.onDestroyView()
    }
}
