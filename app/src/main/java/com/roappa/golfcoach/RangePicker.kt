package com.roappa.golfcoach

import android.app.Activity
import android.widget.Button
import android.widget.TextView
import com.google.android.material.slider.RangeSlider

/** 분석 구간(시작~끝)을 고르는 카드 */
class RangePicker(activity: Activity, private val player: PlayerController) {
    private val slider: RangeSlider = activity.findViewById(R.id.rangeSlider)
    private val text: TextView = activity.findViewById(R.id.rangeText)
    private var dur = 1L

    var onChange: (() -> Unit)? = null

    val startMs: Long get() = slider.values[0].toLong()
    val endMs: Long get() = slider.values[1].toLong()

    init {
        slider.setLabelFormatter { v -> "${secText(v.toLong())}초" }
        slider.addOnChangeListener { _, value, fromUser ->
            if (fromUser) player.seekTo(value.toLong())
            refresh()
        }
        slider.addOnSliderTouchListener(object : RangeSlider.OnSliderTouchListener {
            override fun onStartTrackingTouch(s: RangeSlider) { player.pause() }
            override fun onStopTrackingTouch(s: RangeSlider) { onChange?.invoke() }
        })
        activity.findViewById<Button>(R.id.btnSetStart).setOnClickListener {
            val now = player.currentMs.coerceIn(0, dur).toFloat()
            val end = slider.values[1]
            slider.values = listOf(minOf(now, end - 1f).coerceAtLeast(0f), end)
            refresh(); onChange?.invoke()
        }
        activity.findViewById<Button>(R.id.btnSetEnd).setOnClickListener {
            val now = player.currentMs.coerceIn(0, dur).toFloat()
            val start = slider.values[0]
            slider.values = listOf(start, maxOf(now, start + 1f).coerceAtMost(dur.toFloat()))
            refresh(); onChange?.invoke()
        }
    }

    fun setDuration(ms: Long) {
        dur = ms.coerceAtLeast(2)
        slider.valueFrom = 0f
        slider.valueTo = dur.toFloat()
        slider.values = listOf(0f, dur.toFloat())
        refresh()
    }

    private fun refresh() {
        val len = endMs - startMs
        text.text = "${secText(startMs)} ~ ${secText(endMs)}초 (${secText(len)}초)"
    }
}
