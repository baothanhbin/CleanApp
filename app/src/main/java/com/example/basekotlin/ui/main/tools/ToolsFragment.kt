package com.example.basekotlin.ui.main.tools

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Bundle
import android.view.LayoutInflater
import android.view.ViewGroup
import com.example.basekotlin.base.BaseFragment
import com.example.basekotlin.databinding.FragmentToolsBinding
import com.example.basekotlin.dialog.network.NoInternetDialog
import com.example.basekotlin.dialog.permission.FeaturePermissionGate
import com.example.basekotlin.ui.main.home.SystemShortcut
import com.example.basekotlin.ui.main.home.openSystemShortcut
import com.example.basekotlin.base.tap
import com.example.basekotlin.ui.monitor_scan.ActivityMonitorScanActivity
import com.example.basekotlin.ui.network_speed.NetworkSpeedActivity
import com.example.basekotlin.ui.store_check.StoreCheckScanActivity
import com.example.basekotlin.ui.wifi_sercurity.WifiSecurityActivity

class ToolsFragment : BaseFragment<FragmentToolsBinding>() {
    private val permissionGate = FeaturePermissionGate(this)
    override fun setBinding(inflater: LayoutInflater?, container: ViewGroup?, saveInstanceState: Bundle?) =
        FragmentToolsBinding.inflate(requireNotNull(inflater), container, false)

    override fun initView() {
        binding.tileSpeed.setBackdropSource(binding.ivTower)
        binding.tileWifiSecurity.setBackdropSource(binding.ivTower)
        binding.tileSpeed.post {
            if (view != null) {
                binding.tileSpeed.refreshBackdrop()
                binding.tileWifiSecurity.refreshBackdrop()
            }
        }
    }

    override fun bindView() {
        binding.tileSpeed.tap { openWithInternet(NetworkSpeedActivity::class.java) }
        binding.tileWifiSecurity.tap { startActivity(Intent(requireContext(), WifiSecurityActivity::class.java)) }
        binding.cellActivity.tap { withUsageAccess { startActivity(Intent(requireContext(), ActivityMonitorScanActivity::class.java)) } }
        binding.cellStore.tap { openWithInternet(StoreCheckScanActivity::class.java) }
        binding.rowWifi.tap { requireActivity().openSystemShortcut(SystemShortcut.WIFI) }
        binding.rowMobile.tap { requireActivity().openSystemShortcut(SystemShortcut.MOBILE_NETWORK) }
        binding.pillBattery.tap { requireActivity().openSystemShortcut(SystemShortcut.BATTERY_USAGE) }
        binding.pillDevice.tap { requireActivity().openSystemShortcut(SystemShortcut.DEVICE_INFO) }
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
}
