package com.roappa.golfcoach

import android.content.Context
import android.graphics.PointF
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View

/** 영상 위에 겹쳐 그리는 투명 판. 영상이 실제로 보이는 영역을 계산해줌 */
open class VideoOverlayView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : View(context, attrs) {

    /** 영상 가로/세로 비율 */
    var videoAspect: Float = 9f / 16f
        set(value) { field = value; invalidate() }

    /** 지금 영상 재생 위치(ms) */
    var timeMs: Long = 0
        set(value) { field = value; invalidate() }

    fun contentRect(): RectF {
        val vw = width.toFloat()
        val vh = height.toFloat()
        if (vw <= 0 || vh <= 0) return RectF()
        val viewAspect = vw / vh
        return if (videoAspect > viewAspect) {
            val h = vw / videoAspect
            RectF(0f, (vh - h) / 2f, vw, (vh + h) / 2f)
        } else {
            val w = vh * videoAspect
            RectF((vw - w) / 2f, 0f, (vw + w) / 2f, vh)
        }
    }

    fun toView(nx: Float, ny: Float, r: RectF = contentRect()): PointF =
        PointF(r.left + nx * r.width(), r.top + ny * r.height())

    fun toNorm(vx: Float, vy: Float): PointF? {
        val r = contentRect()
        if (r.width() <= 0 || !r.contains(vx, vy)) return null
        return PointF((vx - r.left) / r.width(), (vy - r.top) / r.height())
    }
}
