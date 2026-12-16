package com.example.basekotlin.ui.main.setting

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import com.b9default.ui.language.LanguageSettingActivity
import com.example.basekotlin.base.BaseFragment
import com.example.basekotlin.base.gone
import com.example.basekotlin.base.tap
import com.example.basekotlin.databinding.FragmentSettingsBinding
import com.example.basekotlin.ui.about.AboutActivity
import com.example.basekotlin.util.InsertListManager
import com.example.basekotlin.util.SharedPreUtils
import com.example.basekotlin.util.SystemUtil
import com.example.basekotlin.util.rateApp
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
        refreshSettings()
    }

    override fun bindView() {
        binding.btnLanguage.tap { startNextActivity(LanguageSettingActivity::class.java, null) }
        binding.btnRateUs.tap { requireActivity().rateApp(binding.layoutRateUs) }
        binding.btnShare.tap { requireActivity().shareApp() }
        binding.btnAbout.tap { startNextActivity(AboutActivity::class.java, null) }
    }

    override fun onResume() {
        super.onResume()
        if (view != null) refreshSettings()
    }

    private fun refreshSettings() {
        val codeLang = SystemUtil.getPreLanguage(requireContext())
        binding.tvLang.text = InsertListManager.getLanguageName(requireContext(), codeLang)
        binding.layoutRateUs.visibility = View.VISIBLE
        if (SharedPreUtils.getInstance().isRated(requireContext())) binding.layoutRateUs.gone()
    }

}
