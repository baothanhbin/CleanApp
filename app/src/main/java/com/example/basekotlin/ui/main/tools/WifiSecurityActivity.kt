package com.example.basekotlin.ui.main.tools

import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Bundle
import android.view.View
import com.example.basekotlin.base.BaseActivity
import androidx.lifecycle.lifecycleScope
import com.bumptech.glide.Glide
import com.example.basekotlin.R
import com.example.basekotlin.databinding.ActivityWifiSecurityBinding
import com.example.basekotlin.databinding.ItemWifiCheckRowBinding
import com.example.basekotlin.ui.main.home.SystemShortcut
import com.example.basekotlin.ui.main.home.openSystemShortcut
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URL
import com.example.basekotlin.base.tap

class WifiSecurityActivity :
    BaseActivity<ActivityWifiSecurityBinding>(ActivityWifiSecurityBinding::inflate) {
    private var checkJob: Job? = null
    private var openedWifiSettings = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding.ivBack.tap { finish() }
        binding.btnReplace.tap {
            openedWifiSettings = true
            openSystemShortcut(SystemShortcut.WIFI)
        }
        binding.rowInternet.tvLabel.text = getString(com.example.basekotlin.R.string.code_internet_access)
        binding.rowEncryption.tvLabel.text =
            getString(com.example.basekotlin.R.string.code_encryption_and_authentication)
        binding.rowSsl.tvLabel.text =
            getString(com.example.basekotlin.R.string.code_check_wifi_for_sslstrip_risk)
        binding.rowDns.tvLabel.text =
            getString(com.example.basekotlin.R.string.code_check_wifi_for_dns_risk)
        runChecks()
    }

    override fun onResume() {
        super.onResume()
        if (openedWifiSettings) {
            openedWifiSettings = false
            runChecks()
        }
    }

    private fun runChecks() {
        checkJob?.cancel()
        binding.tvStatus.text = getString(com.example.basekotlin.R.string.code_scanning)
        binding.ivArt.visibility = View.INVISIBLE
        binding.layoutBottom.visibility = View.GONE
        checkJob = lifecycleScope.launch {
            val internet = withContext(Dispatchers.IO) {
                val cm = getSystemService(ConnectivityManager::class.java)
                val caps = cm.getNetworkCapabilities(cm.activeNetwork)
                caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true && caps.hasCapability(
                    NetworkCapabilities.NET_CAPABILITY_VALIDATED
                )
            }
            setRow(binding.rowInternet, internet)
            val encrypted = withContext(Dispatchers.IO) {
                if (!internet) false else if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) true else {
                    @Suppress("DEPRECATION") val type =
                        applicationContext.getSystemService(WifiManager::class.java).connectionInfo.currentSecurityType
                    type != 0 && type != 1
                }
            }
            setRow(binding.rowEncryption, encrypted)
            val (sslFree, dnsTrusted) = if (!internet) {
                false to false
            } else {
                coroutineScope {
                    val sslDeferred = async(Dispatchers.IO) { sslRedirects() }
                    val dnsDeferred = async(Dispatchers.IO) { dnsTrusted() }
                    sslDeferred.await() to dnsDeferred.await()
                }
            }
            setRow(binding.rowSsl, sslFree)
            setRow(binding.rowDns, dnsTrusted)
            val level = when {
                !internet || !encrypted -> "DANGER"
                !sslFree || !dnsTrusted -> "RISK"
                else -> "SAFE"
            }
            binding.tvStatus.setText(
                when (level) {
                    "DANGER" -> R.string.wifi_danger
                    "RISK" -> R.string.wifi_risk
                    else -> R.string.wifi_safe
                }
            )
            binding.ivArt.setImageResource(
                when (level) {
                    "DANGER" -> R.drawable.wifi_danger
                    "RISK" -> R.drawable.wifi_risk
                    else -> R.drawable.wifi_safe
                }
            )
            binding.ivArt.visibility = View.VISIBLE
            binding.layoutBottom.visibility = if (level == "SAFE") View.GONE else View.VISIBLE
        }
    }

    private fun setRow(row: ItemWifiCheckRowBinding, safe: Boolean) {
        row.ivState.setImageResource(if (safe) R.drawable.ic_tools_beenhere_success else R.drawable.ic_tools_warning)
    }

    private fun sslRedirects(): Boolean = runCatching {
        val secure =
            (URL("https://www.google.com/generate_204").openConnection() as HttpURLConnection).run {
                connectTimeout = 6000; readTimeout = 6000; instanceFollowRedirects = false
                try {
                    responseCode == 204
                } finally {
                    disconnect()
                }
            }
        if (!secure) return@runCatching false
        (URL("http://github.com/").openConnection() as HttpURLConnection).run {
            connectTimeout = 6000; readTimeout = 6000; instanceFollowRedirects = false
            try {
                responseCode in 300..399 && getHeaderField("Location")?.startsWith("https://") == true
            } finally {
                disconnect()
            }
        }
    }.getOrDefault(false)

    private fun dnsTrusted(): Boolean = runCatching {
        mapOf(
            "dns.google" to setOf("8.8.8.8", "8.8.4.4"),
            "one.one.one.one" to setOf("1.1.1.1", "1.0.0.1")
        ).all { (host, known) -> InetAddress.getAllByName(host).any { it.hostAddress in known } }
    }.getOrDefault(false)

    override fun onDestroy() {
        checkJob?.cancel()
        super.onDestroy()
    }
}
