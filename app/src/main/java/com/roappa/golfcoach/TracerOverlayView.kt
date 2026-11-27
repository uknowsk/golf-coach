package com.roappa.golfcoach

import android.content.Context
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.util.AttributeSet

/** TV 중계처럼 공 궤적(트레이서)을 그려주는 판 */
class TracerOverlayView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : VideoOverlayView(context, attrs) {

    private val d = resources.displayMetrics.density

    /** 사용자가 누른 공 위치 */
    var ball: PointF? = null
        set(v) { field = v; invalidate() }

    /** 자동 추적 결과 (시간에 맞춰 점점 그려짐) */
    var autoPoints: List<TracerPoint> = emptyList()
        set(v) { field = v; invalidate() }

    /** 자동 공찾기 후보들 (첫 번째가 가장 유력) */
    var candidates: List<BallCandidate> = emptyList()
        set(v) { field = v; invalidate() }

    /** 실제로 공을 찾은 점들 (성능 확인용 점) */
    var rawPoints: List<TracerPoint> = emptyList()
        set(v) { field = v; invalidate() }

    /** 직접 그리기: 출발점, 최고점, 떨어진 곳 */
    val manualTaps = ArrayList<PointF>()

    /** 찾은 점 표시 여부 */
    var showRaw = true

    var tracerColor: Int = Color.rgb(255, 59, 48)

    private val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 12f * d; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
        maskFilter = BlurMaskFilter(8f * d, BlurMaskFilter.Blur.NORMAL)
    }
    private val core = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 4f * d; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
        color = Color.WHITE
    }
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 2.5f * d; color = Color.rgb(255, 200, 61)
    }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(255, 200, 61) }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE; textSize = 13f * d; setShadowLayer(3f * d, 0f, 0f, Color.BLACK)
    }

    init {
        // 블러 효과는 소프트웨어 그리기에서만 동작
        setLayerType(LAYER_TYPE_SOFTWARE, null)
    }

    private val candRing = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 1.5f * d; color = Color.argb(170, 255, 255, 255)
    }
    private val rawDot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(230, 255, 255, 255) }
    private val rawRing = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 1.2f * d; color = Color.argb(200, 10, 132, 255)
    }

    fun clearAll() {
        ball = null
        candidates = emptyList()
        rawPoints = emptyList()
        autoPoints = emptyList()
        manualTaps.clear()
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val rect = contentRect()
        glow.color = tracerColor

        // 자동 공찾기 후보 (흐린 원)
        for (c in candidates.drop(1)) {
            val v = toView(c.x, c.y, rect)
            canvas.drawCircle(v.x, v.y, maxOf(10f * d, c.r * rect.width() * 2.2f), candRing)
        }

        // 공을 실제로 찾은 장면들 (파란 테두리 점)
        if (showRaw) {
            for (p in rawPoints) {
                if (p.timeMs > timeMs) break
                val v = toView(p.x, p.y, rect)
                canvas.drawCircle(v.x, v.y, 3f * d, rawDot)
                canvas.drawCircle(v.x, v.y, 6f * d, rawRing)
            }
        }

        // 자동 궤적
        val pts = autoPoints
        if (pts.size >= 2 && timeMs >= pts[0].timeMs) {
            val path = Path()
            var started = false
            for (p in pts) {
                if (p.timeMs > timeMs) break
                val v = toView(p.x, p.y, rect)
                if (!started) { path.moveTo(v.x, v.y); started = true } else path.lineTo(v.x, v.y)
            }
            canvas.drawPath(path, glow)
            canvas.drawPath(path, core)
        }

        // 직접 그리기
        val labels = arrayOf("출발", "최고점", "착지")
        manualTaps.forEachIndexed { i, p ->
            val v = toView(p.x, p.y, rect)
            canvas.drawCircle(v.x, v.y, 5f * d, dot)
            canvas.drawText(labels.getOrElse(i) { "" }, v.x + 8f * d, v.y - 8f * d, text)
        }
        if (manualTaps.size == 3) {
            val p0 = toView(manualTaps[0].x, manualTaps[0].y, rect)
            val p1 = toView(manualTaps[1].x, manualTaps[1].y, rect)
            val p2 = toView(manualTaps[2].x, manualTaps[2].y, rect)
            // 곡선이 최고점을 지나가도록 조절점 계산
            val cx = 2f * p1.x - (p0.x + p2.x) / 2f
            val cy = 2f * p1.y - (p0.y + p2.y) / 2f
            val path = Path().apply { moveTo(p0.x, p0.y); quadTo(cx, cy, p2.x, p2.y) }
            canvas.drawPath(path, glow)
            canvas.drawPath(path, core)
        }

        // 공 위치 표시
        ball?.let {
            if (autoPoints.isEmpty() && manualTaps.isEmpty()) {
                val v = toView(it.x, it.y, rect)
                canvas.drawCircle(v.x, v.y, 14f * d, ring)
                canvas.drawText("공", v.x + 17f * d, v.y + 5f * d, text)
            }
        }
    }
}
