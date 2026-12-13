package com.example.basekotlin.ui.main.tools

import android.content.Context
import android.content.Intent
import android.graphics.drawable.Drawable
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Bundle
import android.view.LayoutInflater
import android.view.ViewGroup
import com.bumptech.glide.Glide
import com.bumptech.glide.load.DataSource
import com.bumptech.glide.load.engine.GlideException
import com.bumptech.glide.request.RequestListener
import com.bumptech.glide.request.target.Target
import com.example.basekotlin.R
import com.example.basekotlin.base.BaseFragment
import com.example.basekotlin.databinding.FragmentToolsBinding
import com.example.basekotlin.databinding.ItemCleanupRowBinding
import com.example.basekotlin.databinding.ItemToolsCellBinding
import com.example.basekotlin.databinding.ItemToolsPillBinding
import com.example.basekotlin.databinding.ItemToolsTileBinding
import com.example.basekotlin.dialog.network.NoInternetDialog
import com.example.basekotlin.dialog.permission.FeaturePermissionGate
import com.example.basekotlin.ui.main.home.SystemShortcut
import com.example.basekotlin.ui.main.home.openSystemShortcut
import com.example.basekotlin.base.tap

class ToolsFragment : BaseFragment<FragmentToolsBinding>() {
    private val permissionGate = FeaturePermissionGate(this)
    override fun setBinding(inflater: LayoutInflater?, container: ViewGroup?, saveInstanceState: Bundle?) =
        FragmentToolsBinding.inflate(requireNotNull(inflater), container, false)

    override fun initView() {
        val refreshTilesListener = object : RequestListener<Drawable> {
            override fun onLoadFailed(
                e: GlideException?, model: Any?, target: Target<Drawable>, isFirstResource: Boolean
            ) = false

            override fun onResourceReady(
                resource: Drawable, model: Any, target: Target<Drawable>?, dataSource: DataSource, isFirstResource: Boolean
            ): Boolean {
                binding.tileSpeed.root.post {
                    if (view != null) {
                        binding.tileSpeed.root.refreshBackdrop()
                        binding.tileWifiSecurity.root.refreshBackdrop()
                    }
                }
                return false
            }
        }
        binding.tileSpeed.root.setBackdropSource(binding.layoutTileBackdrop)
        binding.tileWifiSecurity.root.setBackdropSource(binding.layoutTileBackdrop)
        Glide.with(this).load("file:///android_asset/ui/tools/img_tower_orange.png").into(binding.ivTower)
        Glide.with(this).load("file:///android_asset/ui/tools/img_tower_orange.png")
            .listener(refreshTilesListener).into(binding.ivBackdropTower)
        Glide.with(this).load("file:///android_asset/ui/common/bg_main.webp")
            .listener(refreshTilesListener).into(binding.ivBackdropBg)
        Glide.with(this).load("file:///android_asset/ui/tools/img_phone_orange.png").into(binding.ivPhone)
        setTile(binding.tileSpeed, R.drawable.ic_tools_speed, R.string.network_speed, R.string.network_speed_desc)
        setTile(binding.tileWifiSecurity, R.drawable.ic_tools_wifi_lock, R.string.wifi_security, R.string.wifi_security_desc)
        setRow(binding.rowWifi, R.drawable.ic_tools_area_chart, R.string.home_wifi, R.string.wifi_settings_desc)
        setRow(binding.rowMobile, R.drawable.ic_tools_list, R.string.home_mobile, R.string.mobile_network_desc)
        setCell(binding.cellActivity, R.drawable.ic_tools_edgesensor_low, R.string.activity_monitor, R.string.activity_monitor_desc)
        setCell(binding.cellStore, R.drawable.ic_tools_store, R.string.store_check, R.string.store_check_desc)
        setPill(binding.pillBattery, R.drawable.ic_tools_battery, R.string.home_battery)
        setPill(binding.pillDevice, R.drawable.ic_tools_device_unknown, R.string.device)
    }

    override fun bindView() {
        binding.tileSpeed.root.tap { openWithInternet(NetworkSpeedActivity::class.java) }
        binding.tileWifiSecurity.root.tap { startActivity(Intent(requireContext(), WifiSecurityActivity::class.java)) }
        binding.cellActivity.root.tap { withUsageAccess { startActivity(Intent(requireContext(), ActivityMonitorScanActivity::class.java)) } }
        binding.cellStore.root.tap { openWithInternet(StoreCheckScanActivity::class.java) }
        binding.rowWifi.root.tap { requireActivity().openSystemShortcut(SystemShortcut.WIFI) }
        binding.rowMobile.root.tap { requireActivity().openSystemShortcut(SystemShortcut.MOBILE_NETWORK) }
        binding.pillBattery.root.tap { requireActivity().openSystemShortcut(SystemShortcut.BATTERY_USAGE) }
        binding.pillDevice.root.tap { requireActivity().openSystemShortcut(SystemShortcut.DEVICE_INFO) }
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
    private fun setTile(tile: ItemToolsTileBinding, icon: Int, title: Int, desc: Int) {
        tile.ivIcon.setImageResource(icon); tile.tvTitle.setText(title); tile.tvDesc.setText(desc)
    }
    private fun setRow(row: ItemCleanupRowBinding, icon: Int, title: Int, desc: Int) {
        row.ivIcon.setImageResource(icon); row.tvTitle.setText(title); row.tvDesc.setText(desc)
    }
    private fun setCell(cell: ItemToolsCellBinding, icon: Int, title: Int, desc: Int) {
        cell.ivIcon.setImageResource(icon); cell.tvTitle.setText(title); cell.tvDesc.setText(desc)
    }
    private fun setPill(pill: ItemToolsPillBinding, icon: Int, title: Int) {
        pill.ivIcon.setImageResource(icon); pill.tvTitle.setText(title)
    }
}
