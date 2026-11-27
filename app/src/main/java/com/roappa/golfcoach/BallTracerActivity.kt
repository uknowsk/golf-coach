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
import android.widget.TextView
import android.widget.VideoView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.google.android.material.progressindicator.LinearProgressIndicator
import com.google.android.material.slider.Slider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.hypot

class BallTracerActivity : AppCompatActivity() {

    private enum class Mode { PICK, MANUAL, BUSY }

    private lateinit var overlay: TracerOverlayView
    private lateinit var controller: PlayerController
    private lateinit var range: RangePicker
    private lateinit var guide: TextView
    private lateinit var btnAuto: Button
    private var mode = Mode.PICK
    private var ballTimeMs = 0L
    private lateinit var uri: Uri

    private val colors = intArrayOf(
        Color.rgb(255, 59, 48), Color.rgb(255, 204, 0), Color.rgb(10, 132, 255), Color.rgb(48, 209, 88), Color.WHITE
    )
    private var colorIdx = 0

    @SuppressLint("ClickableViewAccessibility")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_tracer)
        setupEdgeToEdge(findViewById(R.id.root))
        setupTopBar("공 궤적")
        uri = intent.data ?: run { finish(); return }

        overlay = findViewById(R.id.overlay)
        guide = findViewById(R.id.guideText)
        btnAuto = findViewById(R.id.btnAuto)
        controller = PlayerController(
            findViewById<VideoView>(R.id.videoView),
            findViewById<Slider>(R.id.scrubSlider),
            findViewById<Button>(R.id.btnPlay),
            findViewById<Button>(R.id.btnSpeed),
            findViewById<TextView>(R.id.timeText),
        ) { t -> overlay.timeMs = t }
        range = RangePicker(this, controller)
        controller.onReady = { range.setDuration(controller.durationMs) }
        controller.load(uri)
        findViewById<TextView>(R.id.rangeHint).text =
            "시작 = 공 치기 직전, 끝 = 공이 화면에서 사라진 뒤"

        try {
            val r = MediaMetadataRetriever()
            r.setDataSource(this, uri)
            val w = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toFloatOrNull() ?: 9f
            val h = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toFloatOrNull() ?: 16f
            val rot = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            overlay.videoAspect = if (rot == 90 || rot == 270) h / w else w / h
            r.release()
        } catch (_: Exception) { }

        setGuide("1. 아래에서 분석 구간을 정해주세요 (공 치기 직전 ~ 공이 사라진 뒤)\n2. '자동 공찾기'로 공을 잘 알아보는지 확인해요\n3. '궤적 추적'을 누르면 끝!")

        overlay.setOnTouchListener { _, e ->
            if (e.action == MotionEvent.ACTION_UP) onTap(e.x, e.y)
            true
        }

        findViewById<Button>(R.id.btnFind).setOnClickListener { findBall() }
        btnAuto.setOnClickListener { runTrack() }
        findViewById<Button>(R.id.btnColor).setOnClickListener {
            colorIdx = (colorIdx + 1) % colors.size
            overlay.tracerColor = colors[colorIdx]
            overlay.invalidate()
        }
        findViewById<Button>(R.id.btnManual).setOnClickListener {
            if (mode == Mode.BUSY) return@setOnClickListener
            controller.pause()
            overlay.autoPoints = emptyList()
            overlay.rawPoints = emptyList()
            overlay.candidates = emptyList()
            overlay.manualTaps.clear()
            overlay.invalidate()
            mode = Mode.MANUAL
            setGuide("화면을 3번 눌러주세요\n① 공 출발점  ② 가장 높이 뜬 곳  ③ 떨어진 곳")
        }
        findViewById<Button>(R.id.btnReset).setOnClickListener {
            if (mode == Mode.BUSY) return@setOnClickListener
            overlay.clearAll()
            mode = Mode.PICK
            btnAuto.isEnabled = false
            setGuide("처음부터 다시! 구간을 정하고 '자동 공찾기'를 눌러주세요.")
        }
    }

    private fun setGuide(s: String) { guide.text = s }

    private fun dp(v: Float) = v * resources.displayMetrics.density

    private fun onTap(x: Float, y: Float) {
        val n = overlay.toNorm(x, y) ?: return
        when (mode) {
            Mode.PICK -> {
                controller.pause()
                // 후보 근처를 누르면 그 후보로 딱 맞춤
                val rect = overlay.contentRect()
                val snap = overlay.candidates.minByOrNull {
                    hypot((it.x - n.x) * rect.width(), (it.y - n.y) * rect.height())
                }?.takeIf { hypot((it.x - n.x) * rect.width(), (it.y - n.y) * rect.height()) < dp(28f) }
                overlay.autoPoints = emptyList()
                overlay.rawPoints = emptyList()
                overlay.ball = if (snap != null) PointF(snap.x, snap.y) else n
                if (snap == null) ballTimeMs = controller.currentMs
                btnAuto.isEnabled = true
                setGuide("공 위치를 바꿨어요. '궤적 추적'을 눌러주세요.")
            }
            Mode.MANUAL -> {
                if (overlay.manualTaps.size >= 3) overlay.manualTaps.clear()
                overlay.manualTaps.add(PointF(n.x, n.y))
                overlay.invalidate()
                setGuide(when (overlay.manualTaps.size) {
                    1 -> "② 이제 공이 가장 높이 뜬 곳을 눌러주세요"
                    2 -> "③ 마지막! 공이 떨어진 곳을 눌러주세요"
                    else -> "완성! 다시 그리려면 화면을 또 눌러주세요. '색 바꾸기'로 색도 바꿀 수 있어요."
                })
            }
            Mode.BUSY -> {}
        }
    }

    private fun showBusy(msg: String): LinearProgressIndicator {
        findViewById<View>(R.id.progressBox).visibility = View.VISIBLE
        findViewById<TextView>(R.id.progressText).text = msg
        return findViewById<LinearProgressIndicator>(R.id.progressBar).also { it.progress = 0 }
    }

    private fun hideBusy() { findViewById<View>(R.id.progressBox).visibility = View.GONE }

    /** 구간 시작 장면에서 공을 자동으로 찾아 표시 */
    private fun findBall() {
        if (mode == Mode.BUSY) return
        mode = Mode.BUSY
        controller.pause()
        val t = range.startMs
        controller.seekTo(t)
        overlay.clearAll()
        val bar = showBusy("공을 찾는 중...")
        bar.isIndeterminate = true
        lifecycleScope.launch {
            val found = try {
                withContext(Dispatchers.Default) {
                    VideoFrames(this@BallTracerActivity, uri).use { v ->
                        val bmp = v.frame(v.indexAt(t), 720)
                        if (bmp == null) emptyList() else {
                            val r = BallFinder.find(this@BallTracerActivity, bmp)
                            bmp.recycle()
                            r
                        }
                    }
                }
            } catch (e: Exception) {
                emptyList()
            }
            bar.isIndeterminate = false
            hideBusy()
            mode = Mode.PICK
            ballTimeMs = t
            overlay.candidates = found
            if (found.isEmpty()) {
                btnAuto.isEnabled = false
                setGuide("이 장면에서는 공을 못 찾았어요.\n화면에서 공을 직접 눌러주시면 그걸로 추적할게요.")
            } else {
                val best = found[0]
                overlay.ball = PointF(best.x, best.y)
                btnAuto.isEnabled = true
                val others = if (found.size > 1) "\n흐린 원 ${found.size - 1}개는 다른 후보예요. 진짜 공이 따로 있으면 눌러주세요." else ""
                setGuide("공을 찾았어요! 노란 원이 공 맞나요?$others\n맞으면 '궤적 추적'을 눌러주세요.")
            }
        }
    }

    private fun runTrack() {
        val b = overlay.ball ?: return
        if (mode == Mode.BUSY) return
        mode = Mode.BUSY
        controller.pause()
        overlay.manualTaps.clear()
        val endMs = range.endMs
        val startMs = ballTimeMs
        val bar = showBusy("공을 쫓아가는 중...")
        lifecycleScope.launch {
            val res = try {
                withContext(Dispatchers.Default) {
                    VideoFrames(this@BallTracerActivity, uri).use { v ->
                        BallTracker.track(v, startMs, endMs, b.x, b.y) { p -> runOnUiThread { bar.progress = p } }
                    }
                }
            } catch (e: Exception) {
                null
            }
            hideBusy()
            mode = Mode.PICK
            if (res == null) {
                setGuide("공이 출발하는 순간을 못 찾았어요.\n구간 끝을 공이 날아간 뒤로 늘리거나, 공 위치를 다시 확인해주세요.")
                return@launch
            }
            val found = res.raw.size - 1
            overlay.candidates = emptyList()
            overlay.rawPoints = res.raw
            overlay.autoPoints = res.curve
            if (res.curve.isEmpty()) {
                setGuide("공을 ${found}개 장면에서만 찾았어요 (파란 점).\n곡선을 그리기엔 부족해요. '직접 그리기'를 써보세요.")
            } else {
                setGuide("공을 ${found}개 장면에서 찾았어요 (파란 점 = 실제로 찾은 위치).\n재생하면 궤적이 그려져요!")
            }
            controller.playRange(maxOf(range.startMs, res.launchMs - 700), endMs)
        }
    }
}
