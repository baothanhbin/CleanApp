package com.example.basekotlin.ui.main.home

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.provider.DocumentsContract
import android.provider.Settings

enum class SystemShortcut { WIFI, MOBILE_NETWORK, BATTERY_USAGE, DATE_TIME, APP_LIST, FILE_MANAGER, DISPLAY, DEVICE_INFO }

fun Activity.openSystemShortcut(shortcut: SystemShortcut) {
    val intents = when (shortcut) {
        SystemShortcut.WIFI -> listOf(Intent(Settings.ACTION_WIFI_SETTINGS))
        SystemShortcut.MOBILE_NETWORK -> listOf(Intent(Settings.ACTION_DATA_USAGE_SETTINGS),
            Intent(Settings.ACTION_NETWORK_OPERATOR_SETTINGS), Intent(Settings.ACTION_WIRELESS_SETTINGS))
        SystemShortcut.BATTERY_USAGE -> listOf(Intent(Intent.ACTION_POWER_USAGE_SUMMARY),
            Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS))
        SystemShortcut.DATE_TIME -> listOf(Intent(Settings.ACTION_DATE_SETTINGS))
        SystemShortcut.APP_LIST -> listOf(Intent(Settings.ACTION_MANAGE_ALL_APPLICATIONS_SETTINGS),
            Intent(Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS))
        SystemShortcut.FILE_MANAGER -> listOf(
            Intent(Intent.ACTION_VIEW).setDataAndType(
                DocumentsContract.buildRootUri("com.android.externalstorage.documents", "primary"),
                "vnd.android.document/root"), Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS))
        SystemShortcut.DISPLAY -> listOf(Intent(Settings.ACTION_DISPLAY_SETTINGS))
        SystemShortcut.DEVICE_INFO -> listOf(Intent(Settings.ACTION_DEVICE_INFO_SETTINGS))
    }
    for (intent in intents + Intent(Settings.ACTION_SETTINGS)) {
        try { startActivity(intent); return } catch (_: ActivityNotFoundException) { }
    }
}
