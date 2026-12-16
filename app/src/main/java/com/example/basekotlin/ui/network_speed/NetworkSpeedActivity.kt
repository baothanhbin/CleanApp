package com.example.basekotlin.ui.network_speed

import android.animation.ObjectAnimator
import android.animation.TimeAnimator
import android.animation.ValueAnimator
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Bundle
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator
import android.widget.ImageView
import androidx.lifecycle.lifecycleScope
import com.example.basekotlin.R
import com.example.basekotlin.base.BaseActivity
import com.example.basekotlin.base.tap
import com.example.basekotlin.data.tools.SpeedTester
import com.example.basekotlin.databinding.ActivityNetworkSpeedBinding
import com.example.basekotlin.dialog.network.NoInternetDialog
import com.example.basekotlin.ui.main.home.SystemShortcut
import com.example.basekotlin.ui.main.home.openSystemShortcut
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.sin

class NetworkSpeedActivity : BaseActivity<ActivityNetworkSpeedBinding>(ActivityNetworkSpeedBinding::inflate) {

    private var testJob: Job? = null
    private var gaugeAnimator: ValueAnimator? = null
    private var physicsAnimator: TimeAnimator? = null
    private var hourglassAnimator: ObjectAnimator? = null
    private var spinningView: ImageView? = null
    private var noInternetDialog: NoInternetDialog? = null

    private var connectivityManager: ConnectivityManager? = null
    private var isNetworkCallbackRegistered: Boolean = false

    private var currentProgress: Float = 0f
    private var needleVelocity: Float = 0f
    private var targetProgress: Float = 0f
    private var displayedMbps: Double = 0.0
    private var targetMbps: Double = 0.0
    private var isActivelyMeasuring: Boolean = false
    private var physicsElapsedSec: Float = 0f

    private var currentStep: Int = 0
    private var lastPingMs: Long? = null
    private var lastDownloadMbps: Double? = null
    private var lastUploadMbps: Double? = null

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onLost(network: Network) {
            runOnUiThread {
                if (!isFinishing && !isDestroyed && !hasInternetConnection()) {
                    handleConnectionLost()
                }
            }
        }

        override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
            val hasInternet = networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            if (!hasInternet) {
                runOnUiThread {
                    if (!isFinishing && !isDestroyed && !hasInternetConnection()) {
                        handleConnectionLost()
                    }
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        connectivityManager = getSystemService(CONNECTIVITY_SERVICE) as? ConnectivityManager
        binding.ivBack.tap { finish() }
        binding.btnRetry.tap {
            if (hasInternetConnection()) {
                startTest()
            } else {
                showNoInternetDialog()
            }
        }
        binding.ivNeedle.post {
            binding.ivNeedle.pivotX = binding.ivNeedle.width / 2f
            binding.ivNeedle.pivotY = binding.ivNeedle.height * NEEDLE_PIVOT_Y_RATIO
            applyGaugeProgress(currentProgress)
        }
        if (hasInternetConnection()) {
            startTest()
        } else {
            handleConnectionLost()
        }
    }

    override fun onStart() {
        super.onStart()
        registerNetworkCallback()
    }

    override fun onStop() {
        unregisterNetworkCallback()
        super.onStop()
    }

    private fun registerNetworkCallback() {
        val manager = connectivityManager ?: return
        if (isNetworkCallbackRegistered) return
        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()
        runCatching {
            manager.registerNetworkCallback(request, networkCallback)
            isNetworkCallbackRegistered = true
        }
    }

    private fun unregisterNetworkCallback() {
        val manager = connectivityManager ?: return
        if (!isNetworkCallbackRegistered) return
        runCatching { manager.unregisterNetworkCallback(networkCallback) }
        isNetworkCallbackRegistered = false
    }

    private fun hasInternetConnection(): Boolean {
        val manager = connectivityManager ?: return false
        val capabilities = manager.getNetworkCapabilities(manager.activeNetwork)
        return capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true &&
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    private fun handleConnectionLost() {
        testJob?.cancel()
        testJob = null
        stopPhysicsLoop()
        stopHourglassSpin()
        isActivelyMeasuring = false

        showResultState(
            downloadMbps = lastDownloadMbps,
            pingMs = lastPingMs,
            uploadMbps = lastUploadMbps,
            gaugeDisplayMbps = lastDownloadMbps ?: displayedMbps.takeIf { it > 0.0 }
        )
        showNoInternetDialog()
    }

    private fun showNoInternetDialog() {
        if (isFinishing || isDestroyed) return
        if (noInternetDialog?.isShowing == true) return
        noInternetDialog = NoInternetDialog(this) {
            openSystemShortcut(SystemShortcut.WIFI)
        }.apply {
            setOnDismissListener { noInternetDialog = null }
            show()
        }
    }

    private fun startTest() {
        testJob?.cancel()
        gaugeAnimator?.cancel()
        stopPhysicsLoop()
        stopHourglassSpin()

        currentStep = 0
        lastPingMs = null
        lastDownloadMbps = null
        lastUploadMbps = null

        currentProgress = 0f
        needleVelocity = 0f
        targetProgress = 0f
        displayedMbps = 0.0
        targetMbps = 0.0
        isActivelyMeasuring = false
        applyGaugeProgress(0f)

        binding.btnRetry.isEnabled = false
        binding.cardSteps.visibility = View.VISIBLE
        binding.layoutResults.visibility = View.GONE
        binding.layoutBottom.visibility = View.GONE
        binding.ivStateDownload.setImageDrawable(null)
        binding.ivStateResult.setImageDrawable(null)
        startHourglassSpin(binding.ivStatePreparing)
        startPhysicsLoop()

        testJob = lifecycleScope.launch {
            val result = SpeedTester.test(
                onSpeed = { liveMbps ->
                    isActivelyMeasuring = true
                    targetMbps = liveMbps
                    targetProgress = mbpsToProgress(liveMbps)
                    if (currentStep == 1 && liveMbps > 0.0) {
                        lastDownloadMbps = liveMbps
                    } else if (currentStep == 2 && liveMbps > 0.0) {
                        lastUploadMbps = liveMbps
                    }
                },
                onPing = { ping ->
                    lastPingMs = ping
                },
                onDownloadFinished = { download ->
                    if (download != null) {
                        lastDownloadMbps = download
                    }
                },
                onStep = { step ->
                    currentStep = step
                    when (step) {
                        1 -> {
                            isActivelyMeasuring = true
                            markStepDone(binding.ivStatePreparing)
                            startHourglassSpin(binding.ivStateDownload)
                        }
                        2 -> {
                            // Classic Speedtest drop-back before upload surge
                            isActivelyMeasuring = false
                            targetMbps = 0.0
                            targetProgress = 0f
                            markStepDone(binding.ivStatePreparing)
                            markStepDone(binding.ivStateDownload)
                            startHourglassSpin(binding.ivStateResult)
                        }
                    }
                }
            )

            if (!hasInternetConnection()) {
                handleConnectionLost()
                return@launch
            }

            stopPhysicsLoop()
            stopHourglassSpin()
            markStepDone(binding.ivStatePreparing)
            markStepDone(binding.ivStateDownload)
            markStepDone(binding.ivStateResult)

            lastPingMs = result.pingMs ?: lastPingMs
            lastDownloadMbps = result.downloadMbps ?: lastDownloadMbps
            lastUploadMbps = result.uploadMbps ?: lastUploadMbps

            showResultState(
                downloadMbps = lastDownloadMbps,
                pingMs = lastPingMs,
                uploadMbps = lastUploadMbps,
                gaugeDisplayMbps = lastDownloadMbps
            )
        }
    }

    private fun showResultState(
        downloadMbps: Double?,
        pingMs: Long?,
        uploadMbps: Double?,
        gaugeDisplayMbps: Double?
    ) {
        binding.tvValueDownload.text =
            downloadMbps?.let { String.format(Locale.US, "%.1f Mbps", it) } ?: "---"
        binding.tvValuePing.text = pingMs?.let { "$it ms" } ?: "---"
        binding.tvValueUpload.text =
            uploadMbps?.let { String.format(Locale.US, "%.1f Mbps", it) } ?: "---"

        binding.cardSteps.visibility = View.GONE
        binding.layoutResults.visibility = View.VISIBLE
        binding.layoutBottom.visibility = View.VISIBLE
        binding.btnRetry.isEnabled = true

        if (gaugeDisplayMbps != null) {
            animateToFinalResult(gaugeDisplayMbps)
        } else {
            binding.tvSpeed.text = "--"
            animateToFinalResult(0.0, showNumericText = false)
        }
    }

    /**
     * 60fps spring-damped needle loop modeled after Ookla Speedtest:
     * smooth inertia, subtle micro-oscillation during active transfer, and synced numeric readout.
     */
    private fun startPhysicsLoop() {
        stopPhysicsLoop()
        physicsElapsedSec = 0f
        physicsAnimator = TimeAnimator().apply {
            setTimeListener { _, _, deltaTime ->
                val dt = (deltaTime / 1000f).coerceIn(0.001f, 0.05f)
                physicsElapsedSec += dt

                val microFlutter = if (isActivelyMeasuring && targetProgress > 0.02f) {
                    (sin(physicsElapsedSec * 14f) * 0.006f + sin(physicsElapsedSec * 23f) * 0.003f)
                } else {
                    0f
                }

                val desired = (targetProgress + microFlutter).coerceIn(0f, 1f)
                val stiffness = if (isActivelyMeasuring) 38f else 26f
                val damping = if (isActivelyMeasuring) 9.5f else 9.0f

                val acceleration = (desired - currentProgress) * stiffness - needleVelocity * damping
                needleVelocity += acceleration * dt
                val nextProgress = (currentProgress + needleVelocity * dt).coerceIn(0f, 1f)
                if ((nextProgress == 0f && needleVelocity < 0f) || (nextProgress == 1f && needleVelocity > 0f)) {
                    needleVelocity = 0f
                }
                applyGaugeProgress(nextProgress)

                // Smoothly chase target Mbps for the center readout
                val alpha = (dt * 10f).coerceIn(0f, 1f)
                displayedMbps += (targetMbps - displayedMbps) * alpha
                binding.tvSpeed.text = formatSpeed(displayedMbps.coerceAtLeast(0.0))
            }
            start()
        }
    }

    private fun stopPhysicsLoop() {
        physicsAnimator?.cancel()
        physicsAnimator = null
    }

    private fun animateToFinalResult(finalMbps: Double, showNumericText: Boolean = true) {
        val startProgress = currentProgress
        val endProgress = mbpsToProgress(finalMbps)
        val startMbps = displayedMbps
        gaugeAnimator?.cancel()
        gaugeAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 650L
            interpolator = DecelerateInterpolator(1.6f)
            addUpdateListener { animator ->
                val f = animator.animatedValue as Float
                applyGaugeProgress(startProgress + (endProgress - startProgress) * f)
                if (showNumericText) {
                    displayedMbps = startMbps + (finalMbps - startMbps) * f
                    binding.tvSpeed.text = formatSpeed(displayedMbps.coerceAtLeast(0.0))
                }
            }
            start()
        }
    }

    private fun markStepDone(view: ImageView) {
        if (spinningView === view) {
            stopHourglassSpin()
        }
        view.rotation = 0f
        view.setImageResource(R.drawable.ic_tools_beenhere_success)
    }

    private fun startHourglassSpin(view: ImageView) {
        stopHourglassSpin()
        spinningView = view
        view.rotation = 0f
        view.setImageResource(R.drawable.ic_tools_hourglass)
        hourglassAnimator = ObjectAnimator.ofFloat(view, View.ROTATION, 0f, 720f).apply {
            duration = 2000L
            interpolator = LinearInterpolator()
            repeatCount = ValueAnimator.INFINITE
            start()
        }
    }

    private fun stopHourglassSpin() {
        hourglassAnimator?.cancel()
        hourglassAnimator = null
        spinningView?.rotation = 0f
        spinningView = null
    }

    private fun applyGaugeProgress(progress: Float) {
        currentProgress = progress.coerceIn(0f, 1f)
        binding.gaugeView.progress = currentProgress
        binding.ivNeedle.rotation = NEEDLE_START_DEGREES + currentProgress * NEEDLE_SWEEP_DEGREES
    }

    /**
     * Non-linear 6-segment Speedtest scale matching the 6 dial sections (45 deg each):
     * 0 -> 5 -> 10 -> 50 -> 100 -> 250 -> 500 Mbps
     */
    private fun mbpsToProgress(mbps: Double): Float {
        if (mbps <= 0.0) return 0f
        val stops = SPEED_SCALE_STOPS
        val segmentCount = stops.size - 1
        for (i in 0 until segmentCount) {
            val low = stops[i]
            val high = stops[i + 1]
            if (mbps <= high) {
                val frac = ((mbps - low) / (high - low)).toFloat()
                return (i + frac) / segmentCount
            }
        }
        return 1f
    }

    private fun formatSpeed(mbps: Double): String {
        return if (mbps >= 100.0) {
            String.format(Locale.US, "%.0f", mbps)
        } else {
            String.format(Locale.US, "%.1f", mbps)
        }
    }

    override fun onDestroy() {
        unregisterNetworkCallback()
        noInternetDialog?.dismiss()
        noInternetDialog = null
        testJob?.cancel()
        gaugeAnimator?.cancel()
        stopPhysicsLoop()
        stopHourglassSpin()
        super.onDestroy()
    }

    companion object {
        private const val NEEDLE_START_DEGREES = -135f
        private const val NEEDLE_SWEEP_DEGREES = 270f
        private const val NEEDLE_PIVOT_Y_RATIO = 169.2f / 178.2f
        private val SPEED_SCALE_STOPS = doubleArrayOf(0.0, 5.0, 10.0, 50.0, 100.0, 250.0, 500.0)
    }
}
