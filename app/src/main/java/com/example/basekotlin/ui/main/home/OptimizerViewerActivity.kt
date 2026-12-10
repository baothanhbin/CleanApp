package com.example.basekotlin.ui.main.home

import android.os.Bundle
import android.view.View
import android.widget.MediaController
import androidx.appcompat.app.AppCompatActivity
import com.bumptech.glide.Glide
import com.example.basekotlin.data.optimizer.OptimizerKind
import com.example.basekotlin.databinding.ActivityOptimizerViewerBinding

class OptimizerViewerActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val b = ActivityOptimizerViewerBinding.inflate(layoutInflater)
        setContentView(b.root)
        val item = OptimizerScanResults.items.firstOrNull { it.path == intent.getStringExtra(OptimizerInfoActivity.EXTRA_PATH) }
            ?: return finish()
        b.btnBack.setOnClickListener { finish() }
        if (OptimizerScanResults.kind == OptimizerKind.VIDEO) {
            b.ivPhoto.visibility = View.GONE
            b.videoView.visibility = View.VISIBLE
            b.videoView.setVideoURI(item.uri)
            b.videoView.setMediaController(MediaController(this).apply { setAnchorView(b.videoView) })
            b.videoView.start()
        } else Glide.with(this).load(item.uri).fitCenter().into(b.ivPhoto)
    }
}
