package com.example.basekotlin.ui.main

import android.content.Context
import android.content.Intent
import androidx.viewpager2.widget.ViewPager2
import com.b9ads.admob.bannerAds.collapsible.BannerGravity
import com.b9default.a1_common_utils.ad.AdCommon
import com.b9default.a1_common_utils.model_remote_config.ads.RemoteConfigAdNativeCollap
import com.b9utils.util.remoteconfig.RemoteConfigOrigin
import com.example.basekotlin.R
import com.example.basekotlin.base.BaseActivity
import com.example.basekotlin.databinding.ActivityMainBinding
import com.example.basekotlin.dialog.exit.ExitAppDialog
import com.example.basekotlin.util.RemoteKey
import com.example.basekotlin.widget.LiquidBottomNavBar
import com.example.basekotlin.ui.main.channel.ChannelFragment
import com.example.basekotlin.ui.main.home.HomeFragment
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : BaseActivity<ActivityMainBinding>(ActivityMainBinding::inflate) {

    private val pageChangeCallback = object : ViewPager2.OnPageChangeCallback() {
        override fun onPageSelected(position: Int) {
            val navPosition = when (position) {
                MainPagerAdapter.CHANNEL_PAGE -> LiquidBottomNavBar.TAB_PLAYLIST
                MainPagerAdapter.SETTINGS_PAGE -> LiquidBottomNavBar.TAB_SETTINGS
                else -> LiquidBottomNavBar.TAB_HOME
            }
            binding.bottomNav.root.selectTab(navPosition, notifyListener = false)
            binding.bottomNav.root.refreshBackdrop()
            refreshSelectedTopBar(position)
        }
    }

    override fun initView() {
        /*val nativeCollapModel = RemoteConfigOrigin.getConfigObject(
            this, RemoteKey.AD_NATIVE_COLLAP, RemoteConfigAdNativeCollap::class.java
        )
        AdCommon.loadAndShowNativeCollapse(
            lifecycle, RemoteKey.AD_NATIVE_COLLAP, binding.frAds, nativeCollapModel
        )
        AdCommon.loadAndShowAdBanner(
            lifecycle,
            RemoteKey.AD_NATIVE_COLLAP,
            binding.frBanner,
            BannerGravity.BOTTOM,
            nativeCollapModel?.banner
        )*/
        binding.mainViewPager.apply {
            adapter = MainPagerAdapter(this@MainActivity)
            offscreenPageLimit = 2
            registerOnPageChangeCallback(pageChangeCallback)
        }
        binding.bottomNav.root.selectTab(
            LiquidBottomNavBar.TAB_HOME,
            animate = false,
            notifyListener = false,
        )
        binding.bottomNav.root.setBackdropSourceView(binding.root)
    }

    override fun bindView() {
        binding.bottomNav.root.onTabSelectedListener = { position ->
            when (position) {
                LiquidBottomNavBar.TAB_PLAYLIST -> {
                    binding.mainViewPager.setCurrentItem(MainPagerAdapter.CHANNEL_PAGE, false)
                }
                LiquidBottomNavBar.TAB_SETTINGS -> {
                    selectPage(MainPagerAdapter.SETTINGS_PAGE)
                }
                else -> selectPage(MainPagerAdapter.HOME_PAGE)
            }
        }
    }

    fun selectPage(position: Int) {
        binding.mainViewPager.setCurrentItem(position, false)
    }

    private fun refreshSelectedTopBar(position: Int) {
        binding.mainViewPager.post {
            when (val fragment = supportFragmentManager.findFragmentByTag("f$position")) {
                is ChannelFragment -> fragment.refreshGlassBackdrop()
                is HomeFragment -> fragment.refreshGlassBackdrop()
            }
        }
    }

    override fun onBack() {
        if (binding.mainViewPager.currentItem != MainPagerAdapter.HOME_PAGE) {
            selectPage(MainPagerAdapter.HOME_PAGE)
            return
        }
        ExitAppDialog(this, true) {
            finishAffinity()
        }.show()
    }

    override fun onDestroy() {
        binding.mainViewPager.unregisterOnPageChangeCallback(pageChangeCallback)
        binding.mainViewPager.adapter = null
        super.onDestroy()
    }

    companion object {
        fun newIntent(context: Context): Intent = Intent(context, MainActivity::class.java)
    }
}
