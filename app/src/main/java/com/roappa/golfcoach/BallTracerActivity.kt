package com.roappa.golfcoach

import android.annotation.SuppressLint
import android.graphics.Color
import android.graphics.PointF
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.ProgressBar
import android.widget.SeekBar
import android.widget.TextView
import android.widget.VideoView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.google.android.material.button.MaterialButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class BallTracerActivity : AppCompatActivity() {

    private enum class Mode { PICK_BALL, MANUAL, BUSY, DONE }

    private lateinit var overlay: TracerOverlayView
    private lateinit var controller: PlayerController
    private lateinit var guide: TextView
    private lateinit var btnAuto: MaterialButton
    private var mode = Mode.PICK_BALL
    private var ballTimeMs = 0L
    private lateinit var uri: Uri

    private val colors = intArrayOf(Color.rgb(255, 59, 48), Color.rgb(255, 200, 61), Color.rgb(64, 156, 255), Color.rgb(76, 195, 138))
    private var colorIdx = 0

    @SuppressLint("ClickableViewAccessibility")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_tracer)
        uri = intent.data ?: run { finish(); return }

        overlay = findViewById(R.id.overlay)
        guide = findViewById(R.id.guideText)
        btnAuto = findViewById(R.id.btnAuto)
        val videoView = findViewById<VideoView>(R.id.videoView)
        controller = PlayerController(
            videoView,
            findViewById<SeekBar>(R.id.seekBar),
            findViewById<Button>(R.id.btnPlay),
            findViewById<Button>(R.id.btnSpeed),
        ) { t -> overlay.timeMs = t }
        controller.load(uri)

        // 영상 비율 알아내기
        try {
            val r = MediaMetadataRetriever()
            r.setDataSource(this, uri)
            val w = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toFloatOrNull() ?: 9f
            val h = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toFloatOrNull() ?: 16f
            val rot = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            overlay.videoAspect = if (rot == 90 || rot == 270) h / w else w / h
            r.release()
        } catch (_: Exception) { }

        // 색 바꾸기 버튼
        val colorBtn = MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = "🎨"
            minWidth = 0
            minimumWidth = 0
            setOnClickListener {
                colorIdx = (colorIdx + 1) % colors.size
                this@BallTracerActivity.overlay.tracerColor = colors[colorIdx]
                this@BallTracerActivity.overlay.invalidate()
            }
        }
        findViewById<android.widget.LinearLayout>(R.id.extraButtons).addView(colorBtn)

        overlay.setOnTouchListener { _, e ->
            if (e.action == MotionEvent.ACTION_UP) onTap(e.x, e.y)
            true
        }

        btnAuto.setOnClickListener { runAuto() }
        findViewById<MaterialButton>(R.id.btnManual).setOnClickListener {
            if (mode == Mode.BUSY) return@setOnClickListener
            controller.pause()
            overlay.autoPoints = emptyList()
            overlay.manualTaps.clear()
            overlay.invalidate()
            mode = Mode.MANUAL
            guide.text = "✍️ 화면을 3번 눌러주세요: ① 공 출발점 → ② 가장 높이 뜬 곳 → ③ 떨어진 곳"
        }
        findViewById<MaterialButton>(R.id.btnReset).setOnClickListener {
            if (mode == Mode.BUSY) return@setOnClickListener
            overlay.clearAll()
            mode = Mode.PICK_BALL
            btnAuto.isEnabled = false
            guide.text = "① 영상을 공 치기 전 장면에 두고 ② 화면에서 공을 톡 눌러주세요"
        }
    }

    private fun onTap(x: Float, y: Float) {
        val n = overlay.toNorm(x, y) ?: return
        when (mode) {
            Mode.PICK_BALL -> {
                controller.pause()
                overlay.ball = n
                ballTimeMs = controller.currentMs
                btnAuto.isEnabled = true
                guide.text = "좋아요! 노란 원이 공 맞죠? 👉 '자동 추적'을 눌러주세요 (다시 누르면 위치 수정)"
            }
            Mode.MANUAL -> {
                if (overlay.manualTaps.size >= 3) overlay.manualTaps.clear()
                overlay.manualTaps.add(PointF(n.x, n.y))
                overlay.invalidate()
                guide.text = when (overlay.manualTaps.size) {
                    1 -> "② 이제 공이 가장 높이 뜬 곳을 눌러주세요"
                    2 -> "③ 마지막! 공이 떨어진 곳을 눌러주세요"
                    else -> "완성! ☄️ 다시 그리려면 화면을 또 눌러주세요 (🎨 로 색 변경)"
                }
            }
            else -> {}
        }
    }

    private fun runAuto() {
        val b = overlay.ball ?: return
        if (mode == Mode.BUSY) return
        mode = Mode.BUSY
        controller.pause()
        overlay.manualTaps.clear()
        val box = findViewById<View>(R.id.progressBox)
        val bar = findViewById<ProgressBar>(R.id.progressBar)
        box.visibility = View.VISIBLE
        bar.progress = 0
        lifecycleScope.launch {
            val pts = try {
                withContext(Dispatchers.Default) {
                    VideoFrames(this@BallTracerActivity, uri).use { v ->
                        BallTracker.track(v, ballTimeMs, b.x, b.y) { p -> runOnUiThread { bar.progress = p } }
                    }
                }
            } catch (e: Exception) {
                emptyList()
            }
            box.visibility = View.GONE
            if (pts.isEmpty()) {
                mode = Mode.PICK_BALL
                guide.text = "자동으로 공을 못 찾았어요 😅 (공이 작거나 빠르면 어려워요)\n'직접 그리기'로 3번만 눌러서 그려볼까요?"
                return@launch
            }
            mode = Mode.DONE
            overlay.autoPoints = pts
            guide.text = "☄️ 찾았어요! 재생하면 궤적이 그려져요 (🎨 색 변경)"
            controller.seekTo(maxOf(0L, pts.first().timeMs - 700))
            controller.play()
        }
    }
}
