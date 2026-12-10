package com.example.basekotlin.ui.main.tools

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Bundle
import android.view.LayoutInflater
import android.view.ViewGroup
import com.bumptech.glide.Glide
import com.example.basekotlin.R
import com.example.basekotlin.base.BaseFragment
import com.example.basekotlin.databinding.FragmentToolsBinding
import com.example.basekotlin.databinding.ItemPortCleanupRowBinding
import com.example.basekotlin.databinding.ItemPortToolsCellBinding
import com.example.basekotlin.databinding.ItemPortToolsPillBinding
import com.example.basekotlin.databinding.ItemPortToolsTileBinding
import com.example.basekotlin.dialog.network.NoInternetDialog
import com.example.basekotlin.dialog.permission.FeaturePermissionGate
import com.example.basekotlin.ui.main.home.SystemShortcut
import com.example.basekotlin.ui.main.home.openSystemShortcut

class ToolsFragment : BaseFragment<FragmentToolsBinding>() {
    private val permissionGate = FeaturePermissionGate(this)
    override fun setBinding(inflater: LayoutInflater?, container: ViewGroup?, saveInstanceState: Bundle?) =
        FragmentToolsBinding.inflate(requireNotNull(inflater), container, false)

    override fun initView() {
        Glide.with(this).load("file:///android_asset/ui/tools/img_tower.webp").into(binding.ivTower)
        Glide.with(this).load("file:///android_asset/ui/tools/img_tower.webp").into(binding.ivBackdropTower)
        Glide.with(this).load("file:///android_asset/ui/common/bg_main.webp").into(binding.ivBackdropBg)
        Glide.with(this).load("file:///android_asset/ui/tools/img_phone.webp").into(binding.ivPhone)
        setTile(binding.tileSpeed, R.drawable.ic_tools_speed, R.string.port_network_speed, R.string.port_network_speed_desc)
        setTile(binding.tileWifiSecurity, R.drawable.ic_tools_wifi_lock, R.string.port_wifi_security, R.string.port_wifi_security_desc)
        setRow(binding.rowWifi, R.drawable.ic_tools_area_chart, R.string.port_home_wifi, R.string.port_wifi_settings_desc)
        setRow(binding.rowMobile, R.drawable.ic_tools_list, R.string.port_home_mobile, R.string.port_mobile_network_desc)
        setCell(binding.cellActivity, R.drawable.ic_tools_edgesensor_low, R.string.port_activity_monitor, R.string.port_activity_monitor_desc)
        setCell(binding.cellStore, R.drawable.ic_tools_store, R.string.port_store_check, R.string.port_store_check_desc)
        setPill(binding.pillBattery, R.drawable.ic_tools_battery, R.string.port_home_battery)
        setPill(binding.pillDevice, R.drawable.ic_tools_device_unknown, R.string.port_device)
    }

    override fun bindView() {
        binding.tileSpeed.root.setOnClickListener { openWithInternet(NetworkSpeedActivity::class.java) }
        binding.tileWifiSecurity.root.setOnClickListener { startActivity(Intent(requireContext(), WifiSecurityActivity::class.java)) }
        binding.cellActivity.root.setOnClickListener { withUsageAccess { startActivity(Intent(requireContext(), ActivityMonitorScanActivity::class.java)) } }
        binding.cellStore.root.setOnClickListener { openWithInternet(StoreCheckScanActivity::class.java) }
        binding.rowWifi.root.setOnClickListener { requireActivity().openSystemShortcut(SystemShortcut.WIFI) }
        binding.rowMobile.root.setOnClickListener { requireActivity().openSystemShortcut(SystemShortcut.MOBILE_NETWORK) }
        binding.pillBattery.root.setOnClickListener { requireActivity().openSystemShortcut(SystemShortcut.BATTERY_USAGE) }
        binding.pillDevice.root.setOnClickListener { requireActivity().openSystemShortcut(SystemShortcut.DEVICE_INFO) }
    }

    override fun onResume() {
        super.onResume()
        if (view != null) permissionGate.refresh()
    }

    private fun openWithInternet(target: Class<*>) {
        val manager = requireContext().getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val capabilities = manager.getNetworkCapabilities(manager.activeNetwork)
        if (capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true &&
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED))
            startActivity(Intent(requireContext(), target))
        else NoInternetDialog(requireContext()) {
            requireActivity().openSystemShortcut(SystemShortcut.WIFI)
        }.show()
    }

    private fun withUsageAccess(action: () -> Unit) {
        permissionGate.runWithUsageAccess(action)
    }
    private fun setTile(tile: ItemPortToolsTileBinding, icon: Int, title: Int, desc: Int) {
        tile.ivIcon.setImageResource(icon); tile.tvTitle.setText(title); tile.tvDesc.setText(desc)
    }
    private fun setRow(row: ItemPortCleanupRowBinding, icon: Int, title: Int, desc: Int) {
        row.ivIcon.setImageResource(icon); row.tvTitle.setText(title); row.tvDesc.setText(desc)
    }
    private fun setCell(cell: ItemPortToolsCellBinding, icon: Int, title: Int, desc: Int) {
        cell.ivIcon.setImageResource(icon); cell.tvTitle.setText(title); cell.tvDesc.setText(desc)
    }
    private fun setPill(pill: ItemPortToolsPillBinding, icon: Int, title: Int) {
        pill.ivIcon.setImageResource(icon); pill.tvTitle.setText(title)
    }
}
