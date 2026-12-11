package com.example.basekotlin.ui.main.home

import android.widget.ImageView
import android.view.View
import android.content.Intent
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import com.example.basekotlin.ui.main.MainActivity
import kotlin.math.sin
import com.example.basekotlin.base.tap

internal fun ImageView.updateScanMotion(degrees: Float) {
    val wave = sin(Math.toRadians(degrees.toDouble())).toFloat()
    translationY = wave * 8f * resources.displayMetrics.density
    rotation = wave * 3f
    scaleX = 1f + wave * .025f
    scaleY = scaleX
}

internal fun AppCompatActivity.installScanBack(button: View, scanning: () -> Boolean) {
    val leave = {
        if (scanning()) {
            startActivity(Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
        }
        finish()
    }
    button.tap { leave() }
    onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
        override fun handleOnBackPressed() = leave()
    })
}
