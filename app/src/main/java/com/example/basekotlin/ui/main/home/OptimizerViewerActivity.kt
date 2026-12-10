package com.example.basekotlin.ui.main.home

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.SeekBar
import androidx.appcompat.app.AppCompatActivity
import com.bumptech.glide.Glide
import com.example.basekotlin.R
import com.example.basekotlin.data.optimizer.OptimizerKind
import com.example.basekotlin.databinding.ActivityOptimizerViewerBinding

class OptimizerViewerActivity : AppCompatActivity() {
    private lateinit var binding: ActivityOptimizerViewerBinding
    private val handler = Handler(Looper.getMainLooper())
    private val updateProgress = object : Runnable {
        override fun run() {
            if (::binding.isInitialized && binding.videoView.duration > 0) {
                binding.seekVideo.progress = binding.videoView.currentPosition * 1000 / binding.videoView.duration
            }
            handler.postDelayed(this, 100L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityOptimizerViewerBinding.inflate(layoutInflater)
        setContentView(binding.root)
        val item = OptimizerScanResults.items.firstOrNull {
            it.path == intent.getStringExtra(OptimizerInfoActivity.EXTRA_PATH)
        } ?: return finish()
        binding.btnBack.setOnClickListener { finish() }
        if (OptimizerScanResults.kind == OptimizerKind.VIDEO) {
            binding.ivPhoto.visibility = View.GONE
            binding.videoView.visibility = View.VISIBLE
            binding.layoutControls.visibility = View.VISIBLE
            binding.videoView.setVideoURI(item.uri)
            binding.videoView.setOnPreparedListener {
                binding.videoView.start()
                renderPlayIcon()
                handler.post(updateProgress)
            }
            binding.videoView.setOnCompletionListener { renderPlayIcon() }
            binding.btnPlay.setOnClickListener {
                if (binding.videoView.isPlaying) binding.videoView.pause() else binding.videoView.start()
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
        binding.ivPlay.setImageResource(if (binding.videoView.isPlaying) R.drawable.ic_pause else R.drawable.ic_play_arrow)
    }

    override fun onDestroy() {
        handler.removeCallbacks(updateProgress)
        if (::binding.isInitialized) binding.videoView.stopPlayback()
        super.onDestroy()
    }
}
