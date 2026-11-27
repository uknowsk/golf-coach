package com.roappa.golfcoach

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.util.AttributeSet
import kotlin.math.hypot

/** 스윙 영상 위에 뼈대, 머리 기준원, 손 궤적을 그려줌 */
class SwingOverlayView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : VideoOverlayView(context, attrs) {

    var report: SwingReport? = null
        set(value) { field = value; if (value != null) videoAspect = value.aspect; invalidate() }

    private val d = resources.displayMetrics.density

    private val bone = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(220, 255, 255, 255); strokeWidth = 3f * d; style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val joint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(76, 195, 138) }
    private val headRing = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2.5f * d }
    private val headDot = Paint(Paint.ANTI_ALIAS_FLAG)
    private val hipLine = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(200, 255, 200, 61); strokeWidth = 2f * d; style = Paint.Style.STROKE
        pathEffect = DashPathEffect(floatArrayOf(12f * d, 8f * d), 0f)
    }
    private val trail = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeWidth = 4f * d; style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND
    }
    private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE; textSize = 18f * d; isFakeBoldText = true
        setShadowLayer(4f * d, 0f, 0f, Color.BLACK)
    }

    private val bones = arrayOf(
        11 to 12, 11 to 13, 13 to 15, 12 to 14, 14 to 16, 15 to 19, 16 to 20,
        11 to 23, 12 to 24, 23 to 24, 23 to 25, 25 to 27, 24 to 26, 26 to 28,
    )

    private val blue = Color.rgb(64, 156, 255)
    private val orange = Color.rgb(255, 140, 40)

    private fun frameAt(t: Long, frames: List<PoseFrame>): Int {
        var lo = 0; var hi = frames.size - 1
        while (lo < hi) {
            val m = (lo + hi + 1) / 2
            if (frames[m].timeMs <= t) lo = m else hi = m - 1
        }
        return lo
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val r = report ?: return
        val f = r.frames
        if (f.isEmpty()) return
        if (timeMs < f.first().timeMs - 150 || timeMs > f.last().timeMs + 150) return
        val rect = contentRect()
        val cur = frameAt(timeMs, f)
        val p = f[cur]

        // 골반 기준선 (스웨이 확인용)
        if (r.showHipLine) {
            val x = rect.left + r.hipLineX * rect.width()
            canvas.drawLine(x, rect.top + rect.height() * 0.35f, x, rect.bottom - rect.height() * 0.05f, hipLine)
        }

        // 손 궤적
        val endIdx = minOf(cur, minOf(f.size - 1, r.impact + 6))
        for (i in r.address + 1..endIdx) {
            val a = f[i - 1]; val b = f[i]
            trail.color = if (i <= r.top) blue else orange
            val pa = toView((a.x(15) + a.x(16)) / 2f, (a.y(15) + a.y(16)) / 2f, rect)
            val pb = toView((b.x(15) + b.x(16)) / 2f, (b.y(15) + b.y(16)) / 2f, rect)
            canvas.drawLine(pa.x, pa.y, pb.x, pb.y, trail)
        }

        // 뼈대
        for ((i, j) in bones) {
            val a = toView(p.x(i), p.y(i), rect); val b = toView(p.x(j), p.y(j), rect)
            canvas.drawLine(a.x, a.y, b.x, b.y, bone)
        }
        for (i in 11..28) {
            val q = toView(p.x(i), p.y(i), rect)
            canvas.drawCircle(q.x, q.y, 4f * d, joint)
        }

        // 머리 기준 원: 어드레스 때 위치. 벗어나면 빨강
        val c = toView(r.headX, r.headY, rect)
        val rad = r.headRadius * rect.height()
        val n = toView(p.x(0), p.y(0), rect)
        val out = hypot(n.x - c.x, n.y - c.y) > rad
        headRing.color = if (out) Color.rgb(255, 80, 80) else Color.rgb(76, 195, 138)
        headDot.color = headRing.color
        canvas.drawCircle(c.x, c.y, rad, headRing)
        canvas.drawCircle(n.x, n.y, 5f * d, headDot)

        // 지금 구간 이름
        val phase = when {
            cur < r.address -> "준비"
            cur <= r.address + 1 && cur < r.top -> "어드레스"
            cur < r.top -> "백스윙"
            cur == r.top -> "탑"
            cur < r.impact -> "다운스윙"
            cur <= r.impact + 1 -> "임팩트!"
            else -> "피니시"
        }
        canvas.drawText(phase, rect.left + 12f * d, rect.top + 28f * d, label)
    }
}
