package com.example.basekotlin.ui.main

import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentActivity
import androidx.viewpager2.adapter.FragmentStateAdapter
import com.example.basekotlin.ui.main.cleanup.CleanupFragment
import com.example.basekotlin.ui.main.home.HomeFragment
import com.example.basekotlin.ui.main.setting.SettingFragment
import com.example.basekotlin.ui.main.tools.ToolsFragment

class MainPagerAdapter(activity: FragmentActivity) : FragmentStateAdapter(activity) {
    override fun getItemCount() = 4
    override fun createFragment(position: Int): Fragment = when (position) {
        HOME_PAGE -> HomeFragment()
        CLEANUP_PAGE -> CleanupFragment()
        TOOLS_PAGE -> ToolsFragment()
        SETTINGS_PAGE -> SettingFragment()
        else -> error("Unsupported page: $position")
    }

    companion object {
        const val HOME_PAGE = 0
        const val CLEANUP_PAGE = 1
        const val TOOLS_PAGE = 2
        const val SETTINGS_PAGE = 3
    }
}
