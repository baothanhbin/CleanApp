package com.example.basekotlin.ui.optimizer

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.SeekBar
import com.example.basekotlin.base.BaseActivity
import com.bumptech.glide.Glide
import com.example.basekotlin.R
import com.example.basekotlin.data.optimizer.OptimizerKind
import com.example.basekotlin.databinding.ActivityOptimizerViewerBinding
import com.example.basekotlin.base.tap

class OptimizerViewerActivity : BaseActivity<ActivityOptimizerViewerBinding>(ActivityOptimizerViewerBinding::inflate) {

    private val handler = Handler(Looper.getMainLooper())
    private var isVideo = false
    private val updateProgress = object : Runnable {
        override fun run() {
            if (!binding.videoView.isPlaying) return
            if (binding.videoView.duration > 0) {
                binding.seekVideo.progress = binding.videoView.currentPosition * 1000 / binding.videoView.duration
            }
            handler.postDelayed(this, 100L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val path = intent.getStringExtra(OptimizerInfoActivity.EXTRA_PATH)
        val fromScan = OptimizerScanResults.items.firstOrNull { it.path == path }
        val item = fromScan ?: OptimizerSelection.items.firstOrNull { it.path == path }
            ?: return finish()
        binding.btnBack.tap { finish() }
        isVideo = if (fromScan != null) {
            OptimizerScanResults.kind == OptimizerKind.VIDEO
        } else {
            OptimizerSelection.kind == OptimizerKind.VIDEO
        }
        if (isVideo) {
            binding.ivPhoto.visibility = View.GONE
            binding.videoView.visibility = View.VISIBLE
            binding.layoutControls.visibility = View.VISIBLE
            binding.videoView.setVideoURI(item.uri)
            binding.videoView.setOnPreparedListener {
                binding.videoView.start()
                renderPlayIcon()
                handler.removeCallbacks(updateProgress)
                handler.post(updateProgress)
            }
            binding.videoView.setOnCompletionListener {
                handler.removeCallbacks(updateProgress)
                binding.seekVideo.progress = 1000
                renderPlayIcon()
            }
            binding.videoView.setOnErrorListener { _, _, _ ->
                handler.removeCallbacks(updateProgress)
                renderPlayIcon()
                true
            }
            binding.btnPlay.tap {
                if (binding.videoView.isPlaying) {
                    binding.videoView.pause()
                    handler.removeCallbacks(updateProgress)
                } else {
                    binding.videoView.start()
                    handler.removeCallbacks(updateProgress)
                    handler.post(updateProgress)
                }
                renderPlayIcon()
            }
            binding.seekVideo.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
                    if (fromUser) binding.videoView.seekTo(binding.videoView.duration * progress / 1000)
                }
                override fun onStartTrackingTouch(seekBar: SeekBar) = Unit
                override fun onStopTrackingTouch(seekBar: SeekBar) = Unit
            })
        } else {
            Glide.with(this).load(item.uri).fitCenter().into(binding.ivPhoto)
        }
    }

    private fun renderPlayIcon() {
        binding.ivPlay.setImageResource(if (binding.videoView.isPlaying) R.drawable.iv_pause_viewer else R.drawable.iv_play_viewer)
    }

    override fun onPause() {
        handler.removeCallbacks(updateProgress)
        if (isVideo && binding.videoView.isPlaying) {
            binding.videoView.pause()
            renderPlayIcon()
        }
        super.onPause()
    }

    override fun onDestroy() {
        handler.removeCallbacks(updateProgress)
        binding.videoView.stopPlayback()
        super.onDestroy()
    }
}
