package com.roappa.golfcoach

import android.media.MediaPlayer
import android.net.Uri
import android.widget.Button
import android.widget.TextView
import android.widget.VideoView
import com.google.android.material.slider.Slider

/** 재생/일시정지, 느리게 보기, 슬라이드바(장면 찾기)를 묶어서 관리 */
class PlayerController(
    private val videoView: VideoView,
    private val slider: Slider,
    private val btnPlay: Button,
    private val btnSpeed: Button,
    private val timeText: TextView,
    private val onTime: (Long) -> Unit,
) {
    private var player: MediaPlayer? = null
    private val speeds = floatArrayOf(1f, 0.5f, 0.25f)
    private var speedIdx = 1
    private var userSeeking = false
    var durationMs: Long = 0
        private set
    var onReady: (() -> Unit)? = null

    /** 재생을 이 시간에서 멈추게 할 때 사용 (구간 재생) */
    var stopAtMs: Long = -1

    private val ticker = object : Runnable {
        override fun run() {
            val pos = videoView.currentPosition.toLong()
            if (stopAtMs > 0 && pos >= stopAtMs && videoView.isPlaying) {
                pause()
            }
            updateUi(pos)
            if (videoView.isPlaying) videoView.postOnAnimation(this) else btnPlay.text = "▶"
        }
    }

    private fun updateUi(pos: Long) {
        if (!userSeeking && durationMs > 0) slider.value = pos.coerceIn(0, durationMs).toFloat()
        timeText.text = "${secText(pos)} / ${secText(durationMs)}초"
        onTime(pos)
    }

    fun load(uri: Uri) {
        videoView.setVideoURI(uri)
        videoView.setOnPreparedListener { mp ->
            player = mp
            mp.isLooping = false
            durationMs = mp.duration.toLong().coerceAtLeast(1)
            slider.valueFrom = 0f
            slider.valueTo = durationMs.toFloat()
            slider.value = 0f
            seekTo(0)
            onReady?.invoke()
        }
        videoView.setOnCompletionListener {
            btnPlay.text = "▶"
            updateUi(durationMs)
        }
        btnPlay.setOnClickListener { togglePlay() }
        btnSpeed.text = label(speeds[speedIdx])
        btnSpeed.setOnClickListener {
            speedIdx = (speedIdx + 1) % speeds.size
            btnSpeed.text = label(speeds[speedIdx])
            if (videoView.isPlaying) applySpeed()
        }
        slider.setLabelFormatter { v -> "${secText(v.toLong())}초" }
        slider.addOnChangeListener { _, value, fromUser ->
            if (fromUser) seekTo(value.toLong())
        }
        slider.addOnSliderTouchListener(object : Slider.OnSliderTouchListener {
            override fun onStartTrackingTouch(s: Slider) { userSeeking = true; pause() }
            override fun onStopTrackingTouch(s: Slider) { userSeeking = false }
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
        if (stopAtMs > 0 && videoView.currentPosition >= stopAtMs - 30) stopAtMs = -1
        videoView.start()
        applySpeed()
        btnPlay.text = "⏸"
        videoView.removeCallbacks(ticker)
        videoView.postOnAnimation(ticker)
    }

    /** 구간만 재생 */
    fun playRange(fromMs: Long, toMs: Long) {
        seekTo(fromMs)
        stopAtMs = toMs
        videoView.postDelayed({ play(); stopAtMs = toMs }, 120)
    }

    fun pause() {
        if (videoView.isPlaying) videoView.pause()
        btnPlay.text = "▶"
    }

    fun seekTo(ms: Long) {
        val mp = player
        try {
            if (mp != null) mp.seekTo(ms, MediaPlayer.SEEK_CLOSEST) else videoView.seekTo(ms.toInt())
        } catch (_: Exception) {
            videoView.seekTo(ms.toInt())
        }
        updateUi(ms)
    }

    val currentMs: Long get() = videoView.currentPosition.toLong()
}
