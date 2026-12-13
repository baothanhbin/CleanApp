package com.example.basekotlin.ui.main.home

import android.content.Intent
import android.os.Bundle
import com.example.basekotlin.base.BaseActivity
import com.bumptech.glide.Glide
import com.example.basekotlin.databinding.ActivityFeatureDeletedBinding
import com.example.basekotlin.ui.main.MainActivity
import com.example.basekotlin.base.tap

class FeatureDeletedActivity : BaseActivity<ActivityFeatureDeletedBinding>(ActivityFeatureDeletedBinding::inflate) {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Glide.with(this).load("file:///android_asset/ui/common/bg_main.webp").into(binding.ivBg)
        Glide.with(this).load("file:///android_asset/ui/cleanup/img_trash_orange.png").into(binding.ivTrash)
        binding.ringTrash.sweep = 360f
        binding.ivTrash.animate().translationY(-18f).rotation(5f).setDuration(700).withEndAction {
            binding.ivTrash.animate().translationY(0f).rotation(0f).setDuration(700).start()
        }.start()
        binding.ivBack.tap { backToMain() }
        binding.btnDone.tap {
            if (intent.hasExtra(FeatureResultActivity.EXTRA_SOURCE)) {
                startActivity(Intent(this, FeatureResultActivity::class.java).putExtras(intent))
                finish()
            } else backToMain()
        }
    }
    override fun onBack() {
        backToMain()
    }

    override fun onDestroy() {
        binding.ivTrash.animate().cancel()
        super.onDestroy()
    }

    private fun backToMain() {
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
        finish()
    }
}
