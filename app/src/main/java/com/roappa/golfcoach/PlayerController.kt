package com.roappa.golfcoach

import android.media.MediaPlayer
import android.net.Uri
import android.widget.Button
import android.widget.SeekBar
import android.widget.VideoView

/** 재생/일시정지, 느리게 보기, 탐색바를 묶어서 관리 */
class PlayerController(
    private val videoView: VideoView,
    private val seekBar: SeekBar,
    private val btnPlay: Button,
    private val btnSpeed: Button,
    private val onTime: (Long) -> Unit,
) {
    private var player: MediaPlayer? = null
    private val speeds = floatArrayOf(1f, 0.5f, 0.25f)
    private var speedIdx = 1
    private var userSeeking = false
    var durationMs: Long = 0
        private set
    var onReady: (() -> Unit)? = null

    private val ticker = object : Runnable {
        override fun run() {
            val pos = videoView.currentPosition.toLong()
            if (!userSeeking) seekBar.progress = pos.toInt()
            onTime(pos)
            if (videoView.isPlaying) {
                videoView.postOnAnimation(this)
            } else {
                btnPlay.text = "▶ 재생"
            }
        }
    }

    fun load(uri: Uri) {
        videoView.setVideoURI(uri)
        videoView.setOnPreparedListener { mp ->
            player = mp
            mp.isLooping = false
            durationMs = mp.duration.toLong()
            seekBar.max = mp.duration
            seekTo(0)
            onReady?.invoke()
        }
        videoView.setOnCompletionListener {
            btnPlay.text = "▶ 재생"
            onTime(durationMs)
        }
        btnPlay.setOnClickListener { togglePlay() }
        btnSpeed.text = "속도 ${label(speeds[speedIdx])}"
        btnSpeed.setOnClickListener {
            speedIdx = (speedIdx + 1) % speeds.size
            btnSpeed.text = "속도 ${label(speeds[speedIdx])}"
            if (videoView.isPlaying) applySpeed()
        }
        seekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser) seekTo(progress.toLong())
            }
            override fun onStartTrackingTouch(sb: SeekBar?) { userSeeking = true; pause() }
            override fun onStopTrackingTouch(sb: SeekBar?) { userSeeking = false }
        })
    }

    private fun label(s: Float) = if (s == 1f) "1x" else "${s}x"

    private fun applySpeed() {
        val mp = player ?: return
        try {
            mp.playbackParams = mp.playbackParams.setSpeed(speeds[speedIdx])
        } catch (_: Exception) { }
    }

    fun togglePlay() {
        if (videoView.isPlaying) pause() else play()
    }

    fun play() {
        if (durationMs > 0 && videoView.currentPosition >= durationMs - 50) seekTo(0)
        videoView.start()
        applySpeed()
        btnPlay.text = "⏸ 멈춤"
        videoView.removeCallbacks(ticker)
        videoView.postOnAnimation(ticker)
    }

    fun pause() {
        if (videoView.isPlaying) videoView.pause()
        btnPlay.text = "▶ 재생"
    }

    fun seekTo(ms: Long) {
        val mp = player
        try {
            if (mp != null) mp.seekTo(ms, MediaPlayer.SEEK_CLOSEST) else videoView.seekTo(ms.toInt())
        } catch (_: Exception) {
            videoView.seekTo(ms.toInt())
        }
        seekBar.progress = ms.toInt()
        onTime(ms)
    }

    val currentMs: Long get() = videoView.currentPosition.toLong()
}
