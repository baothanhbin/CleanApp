package com.example.basekotlin.ui.deleted_activity

import android.content.Intent
import android.os.Bundle
import com.example.basekotlin.base.BaseActivity
import com.bumptech.glide.Glide
import com.example.basekotlin.databinding.ActivityDeletedBinding
import com.example.basekotlin.ui.main.MainActivity
import com.example.basekotlin.base.tap
import com.example.basekotlin.ui.main.home.FeatureResultActivity

class DeletedActivity : BaseActivity<ActivityDeletedBinding>(ActivityDeletedBinding::inflate) {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Glide.with(this).load("file:///android_asset/ui/common/bg_main.webp").into(binding.ivBg)
        binding.ringTrash.sweep = 360f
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
        binding.ivTrash.cancelAnimation()
        super.onDestroy()
    }

    private fun backToMain() {
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
        finish()
    }
}
