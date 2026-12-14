package com.example.basekotlin.ui.main

import android.animation.ValueAnimator
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.widget.LinearLayout
import androidx.core.content.ContextCompat
import androidx.core.widget.ImageViewCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.interpolator.view.animation.FastOutSlowInInterpolator
import com.b9ads.admob.bannerAds.collapsible.BannerGravity
import com.b9default.a1_common_utils.ad.AdCommon
import com.b9default.a1_common_utils.model_remote_config.ads.RemoteConfigAdNativeCollap
import com.b9utils.util.remoteconfig.RemoteConfigOrigin
import com.bumptech.glide.Glide
import com.example.basekotlin.R
import com.example.basekotlin.base.BaseActivity
import com.example.basekotlin.databinding.ActivityMainBinding
import com.example.basekotlin.databinding.ViewNavItemBinding
import com.example.basekotlin.dialog.exit.ExitAppDialog
import com.example.basekotlin.ui.main.cleanup.CleanupFragment
import com.example.basekotlin.ui.main.home.HomeFragment
import com.example.basekotlin.ui.main.setting.SettingFragment
import com.example.basekotlin.ui.main.tools.ToolsFragment
import com.example.basekotlin.util.RemoteKey
import dagger.hilt.android.AndroidEntryPoint
import com.example.basekotlin.base.tap

@AndroidEntryPoint
class MainActivity : BaseActivity<ActivityMainBinding>(ActivityMainBinding::inflate) {
    private val navDrawable by lazy {
        NavBarDrawable(0xfff7f6f8.toInt(), ContextCompat.getColor(this, R.color.orange_normal))
    }
    private var notchAnimator: ValueAnimator? = null
    private var selectedTab = 0
    private val tabs: List<Triple<LinearLayout, ViewNavItemBinding, Pair<Int, Int>>> by lazy {
        listOf(
            Triple(
                binding.navHome, binding.navHomeContent, R.drawable.ic_nav_home to R.string.home
            ),
            Triple(
                binding.navCleanup,
                binding.navCleanupContent,
                R.drawable.ic_nav_clean to R.string.clean_up
            ),
            Triple(
                binding.navTools, binding.navToolsContent, R.drawable.ic_nav_tools to R.string.tools
            ),
            Triple(
                binding.navSettings,
                binding.navSettingsContent,
                R.drawable.ic_nav_settings to R.string.settings
            ),
        )
    }

    override fun initView() {
        Glide.with(this).load("file:///android_asset/ui/common/bg_main.webp").into(binding.ivBg)
        binding.navBar.background = navDrawable
        tabs.forEach { (_, content, res) ->
            content.ivIcon.setImageResource(res.first)
            content.tvLabel.setText(res.second)
        }
        showFragment(0)
        selectTab(0)
        binding.root.post {
            if (isFinishing || isDestroyed) return@post
            val nativeModel = RemoteConfigOrigin.getConfigObject(
                this, RemoteKey.AD_NATIVE_COLLAP, RemoteConfigAdNativeCollap::class.java
            )
            AdCommon.loadAndShowNativeCollapse(
                lifecycle, RemoteKey.AD_NATIVE_COLLAP, binding.frAds, nativeModel
            )
            AdCommon.loadAndShowAdBanner(
                lifecycle,
                RemoteKey.AD_NATIVE_COLLAP,
                binding.frBanner,
                BannerGravity.BOTTOM,
                nativeModel?.banner
            )
        }
    }

    override fun bindView() {
        tabs.forEachIndexed { index, (item, _, _) ->
            item.tap { selectPage(index) }
        }
    }

    fun selectPage(position: Int) {
        if (position !in 0..3) return
        showFragment(position)
        selectTab(position)
    }

    private fun showFragment(position: Int) {
        val tags = listOf("home", "cleanup", "tools", "settings")
        val tag = tags[position]
        val manager = supportFragmentManager
        val transaction = manager.beginTransaction()
        tags.filterNot { it == tag }.forEach { other ->
            manager.findFragmentByTag(other)?.let {
                transaction.hide(it)
                transaction.setMaxLifecycle(it, Lifecycle.State.STARTED)
            }
        }
        val existing = manager.findFragmentByTag(tag)
        if (existing != null) {
            transaction.show(existing)
            transaction.setMaxLifecycle(existing, Lifecycle.State.RESUMED)
        } else {
            val fragment: Fragment = when (position) {
                1 -> CleanupFragment()
                2 -> ToolsFragment()
                3 -> SettingFragment()
                else -> HomeFragment()
            }
            transaction.add(R.id.fragmentContainer, fragment, tag)
            transaction.setMaxLifecycle(fragment, Lifecycle.State.RESUMED)
        }
        transaction.commit()
    }

    private fun selectTab(index: Int) {
        selectedTab = index
        val active = 0xffff6900.toInt()
        val inactive = 0xff9c9a9e.toInt()
        tabs.forEachIndexed { i, (_, content, _) ->
            val color = if (i == index) active else inactive
            ImageViewCompat.setImageTintList(content.ivIcon, ColorStateList.valueOf(color))
            content.tvLabel.setTextColor(color)
            val scale = 1f
            content.ivIcon.animate().cancel()
            if (navDrawable.notchCenterX <= 0f) {
                content.ivIcon.scaleX = scale
                content.ivIcon.scaleY = scale
            } else {
                content.ivIcon.animate().scaleX(scale).scaleY(scale).setDuration(320)
                    .setInterpolator(FastOutSlowInInterpolator()).start()
            }
        }
        val item = tabs[index].first
        item.post {
            val target = item.left + item.width / 2f
            notchAnimator?.cancel()
            if (navDrawable.notchCenterX <= 0f) navDrawable.notchCenterX = target
            else notchAnimator = ValueAnimator.ofFloat(navDrawable.notchCenterX, target).apply {
                duration = 320
                interpolator = FastOutSlowInInterpolator()
                addUpdateListener { navDrawable.notchCenterX = it.animatedValue as Float }
                start()
            }
        }
    }

    override fun onBack() {
        ExitAppDialog(this, false) { finishAffinity() }.show()
    }

    override fun onDestroy() {
        notchAnimator?.cancel()
        super.onDestroy()
    }

    companion object {
        fun newIntent(context: Context): Intent = Intent(context, MainActivity::class.java)
    }
}
