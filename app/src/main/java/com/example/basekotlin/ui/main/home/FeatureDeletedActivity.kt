package com.example.basekotlin.ui.main.home

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import com.bumptech.glide.Glide
import com.example.basekotlin.databinding.ActivityFeatureDeletedBinding
import com.example.basekotlin.ui.main.MainActivity

class FeatureDeletedActivity : AppCompatActivity() {
    private lateinit var binding: ActivityFeatureDeletedBinding
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityFeatureDeletedBinding.inflate(layoutInflater)
        setContentView(binding.root)
        Glide.with(this).load("file:///android_asset/ui/common/bg_main.webp").into(binding.ivBg)
        Glide.with(this).load("file:///android_asset/ui/cleanup/img_trash.webp").into(binding.ivTrash)
        binding.ringTrash.sweep = 360f
        binding.ivTrash.animate().translationY(-18f).rotation(5f).setDuration(700).withEndAction {
            binding.ivTrash.animate().translationY(0f).rotation(0f).setDuration(700).start()
        }.start()
        binding.btnBack.setOnClickListener { backToMain() }
        binding.btnDone.setOnClickListener {
            if (intent.hasExtra(FeatureResultActivity.EXTRA_SOURCE)) {
                startActivity(Intent(this, FeatureResultActivity::class.java).putExtras(intent))
                finish()
            } else backToMain()
        }
    }
    private fun backToMain() {
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
        finish()
    }
}
