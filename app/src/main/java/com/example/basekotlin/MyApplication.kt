package com.example.basekotlin
import android.content.Intent
import android.util.Log
import com.b9ads.admob.B9AdApplication
import com.b9ads.admob.AdsHelper
import com.b9ads.admob.interstitialAds.InterManager
import com.b9ads.fan.interstitialAds.InterFanManager
import com.b9default.a1_common_utils.data.RemoteConfigManager
import com.b9default.a1_common_utils.model_remote_config.app.RemoteConfigAppAllModel
import com.b9default.a1_common_utils.model_remote_config.screens.RemoteConfigScreenWelcomebackModel
import com.b9default.a8_app_utils.SharePrefUtils
import com.b9default.ui.ads.NativeFullActivity
import com.b9default.ui.no_internet.NoInternetActivity
import com.b9utils.util.remoteconfig.RemoteConfigOrigin
import com.facebook.ads.AdSettings
import com.facebook.ads.AudienceNetworkAds
import com.google.android.gms.ads.MobileAds
import com.google.firebase.Firebase
import com.google.firebase.initialize
import com.b9default.a8_app_utils.SystemUtil as B9SystemUtil

import android.app.Activity
import android.app.Application
import android.os.Bundle
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.example.basekotlin.util.SharedPreUtils
import com.example.basekotlin.util.SystemUtil
import com.example.basekotlin.worker.BaseMediaCompressWorker
import com.facebook.FacebookSdk
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class MyApplication : B9AdApplication(), Configuration.Provider {

    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    private val tag = "MyApplicationTag"

    override fun onCreate() {
        super.onCreate()

        SharePrefUtils.init(this)
        Firebase.initialize(this)
        InterFanManager.setNativeFullActivity(NativeFullActivity::class.java.name)
        InterManager.setNativeFullActivity(NativeFullActivity::class.java.name)
        AdsHelper.setOriginalSignature(BuildConfig.KEYSTORE_SHA256)
        B9SystemUtil.setLocale(this)
        SharedPreUtils.init(this)
        FacebookSdk.sdkInitialize(applicationContext)
        BaseMediaCompressWorker.cancelStaleWorkOnAppStart(this)

        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            BaseMediaCompressWorker.cleanupStaleFilesOnAppStart(this@MyApplication)
            runCatching { MobileAds.initialize(this@MyApplication) }
            runCatching {
                AudienceNetworkAds.initialize(this@MyApplication)
                AdSettings.setTestMode(BuildConfig.DEBUG)
                AdSettings.setIntegrationErrorMode(AdSettings.IntegrationErrorMode.INTEGRATION_ERROR_CALLBACK_MODE)
            }
        }

        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit

            // Added missing callbacks
            override fun onActivityStarted(activity: Activity) = Unit
            override fun onActivityStopped(activity: Activity) = Unit

            override fun onActivityResumed(activity: Activity) = Unit
            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) = Unit
        })
    }

    override fun getAppTokenAdjust(): String {
        return getString(R.string.adjust_token)
    }

    override fun getTokenEventAdjust(): String {
        return getString(R.string.adjust_token_event)
    }

    override fun getFacebookId(): String {
        return getString(R.string.facebook_app_id)
    }



    override fun showWelcombackScreen() {
        if (currentActivity is com.b9default.ui.splash.SplashActivity) {
            return
        }

        if (currentActivity is com.b9default.ui.welcomeback.WelcomeBackActivity) {
            return
        }

        if (currentActivity is NoInternetActivity) {
            return
        }

        val remoteConfigScreenWelcomebackModel = RemoteConfigOrigin.getConfigObject(
            this,
            RemoteConfigManager.getKeyScreenWelcomeback(),
            RemoteConfigScreenWelcomebackModel::class.java
        ) ?: return

        val remoteConfigAppAllModel = RemoteConfigOrigin.getConfigObject(
            this,
            RemoteConfigManager.getKeyAppConfig(),
            RemoteConfigAppAllModel::class.java
        ) ?: return

        if (remoteConfigAppAllModel.isShowWellcomebackScreen == false) {
            return
        }

        val notShowScreenList =
            (remoteConfigScreenWelcomebackModel.notShowScreen ?: "")
                .lowercase()
                .split(",")
        var screenName = currentActivity?.javaClass?.simpleName?.lowercase()
        screenName = screenName?.replace("activity", "")
        Log.v(tag, "screenName: $screenName")
        Log.v(tag, "notShowScreenList: $notShowScreenList")
        if (screenName in notShowScreenList) {
            Log.v(tag, "not show welcome back")
            return
        }

        startActivity(
            Intent(this, com.b9default.ui.welcomeback.WelcomeBackActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}
