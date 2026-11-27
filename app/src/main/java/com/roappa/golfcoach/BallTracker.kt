package com.roappa.golfcoach

import android.graphics.Bitmap
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** 궤적의 한 점. x, y 는 0~1 비율 */
class TracerPoint(val timeMs: Long, val x: Float, val y: Float)

/** 추적 결과: 부드럽게 정리한 곡선 + 실제로 공을 찾은 점들(성능 확인용) */
class TrackResult(val curve: List<TracerPoint>, val raw: List<TracerPoint>, val launchMs: Long)

/**
 * 공 자동 추적:
 * 1) 사용자가 누른 공 자리가 "바뀌는" 순간 = 공이 출발한 순간
 * 2) 그다음부터 장면끼리 달라진 작은 점(움직이는 공)을 따라감
 * 3) 흔들리는 점들을 부드러운 곡선으로 정리
 */
object BallTracker {
    private const val WORK_W = 480
    private const val MAX_PRE = 900
    private const val MAX_TRACK = 400

    private class Gray(val px: IntArray, val w: Int, val h: Int)

    private fun gray(b: Bitmap): Gray {
        val w = b.width; val h = b.height
        val src = IntArray(w * h)
        b.getPixels(src, 0, w, 0, 0, w, h)
        for (i in src.indices) {
            val c = src[i]
            src[i] = (((c shr 16) and 0xFF) * 77 + ((c shr 8) and 0xFF) * 150 + (c and 0xFF) * 29) shr 8
        }
        return Gray(src, w, h)
    }

    private fun load(v: VideoFrames, idx: Int): Gray? {
        val b = v.frame(idx, WORK_W) ?: return null
        val g = gray(b)
        b.recycle()
        return g
    }

    private fun patchDiff(a: Gray, b: Gray, cx: Int, cy: Int, half: Int): Float {
        var sum = 0L; var cnt = 0
        for (y in max(0, cy - half)..min(a.h - 1, cy + half)) {
            for (x in max(0, cx - half)..min(a.w - 1, cx + half)) {
                sum += abs(a.px[y * a.w + x] - b.px[y * b.w + x]); cnt++
            }
        }
        return if (cnt == 0) 0f else sum.toFloat() / cnt
    }

    fun track(
        video: VideoFrames, startMs: Long, endMs: Long, ballX: Float, ballY: Float,
        onProgress: (Int) -> Unit,
    ): TrackResult? {
        val total = min(video.frameCount, video.indexAt(endMs) + 1)
        val idx0 = video.indexAt(startMs)
        val ref = load(video, idx0) ?: return null
        val w = ref.w; val h = ref.h
        val bx = (ballX * w).toInt(); val by = (ballY * h).toInt()
        val half = max(5, w / 70)

        // ---- 1) 공이 출발하는 순간 찾기 ----
        var launch = -1
        var run = 0
        var prevGray: Gray? = ref
        val history = ArrayDeque<Pair<Int, Gray>>()
        val preEnd = min(total, idx0 + MAX_PRE)
        var idx = idx0 + 1
        while (idx < preEnd) {
            val g = load(video, idx)
            if (g != null && g.w == w && g.h == h) {
                history.addLast(idx to g)
                if (history.size > 5) history.removeFirst()
                if (patchDiff(ref, g, bx, by, half) > 28f) {
                    run++
                    if (run >= 3) { launch = idx - 2; break }
                } else run = 0
            }
            onProgress(((idx - idx0) * 50 / max(1, preEnd - idx0)).coerceIn(0, 50))
            idx++
        }
        if (launch < 0) return null
        prevGray = history.firstOrNull { it.first == launch - 1 }?.second ?: ref

        // ---- 2) 움직이는 공 따라가기 ----
        val raw = ArrayList<TracerPoint>()
        raw.add(TracerPoint(video.timeOf(launch - 1), ballX, ballY))
        var px = bx.toFloat(); var py = by.toFloat()
        var vx = 0f; var vy = 0f
        var hasVel = false
        var miss = 0
        val maxArea = (w * 0.035f) * (w * 0.035f)
        val endIdx = min(total, launch + MAX_TRACK)
        var k = launch
        while (k < endIdx) {
            val cur = history.firstOrNull { it.first == k }?.second ?: load(video, k)
            if (cur == null || cur.w != w || cur.h != h) { k++; continue }
            val prev = prevGray!!
            val predX = px + vx; val predY = py + vy
            val radius = if (!hasVel) w * 0.30f else max(w * 0.04f, hypot(vx, vy) * 1.8f + w * 0.02f)

            val blobs = findBlobs(prev, cur, predX, predY, radius, 25)
            var best: FloatArray? = null
            var bestScore = Float.MAX_VALUE
            for (bl in blobs) {
                val area = bl[2]
                if (area < 1f || area > maxArea) continue
                val cx = bl[0]; val cy = bl[1]
                if (hypot(cx - px, cy - py) < half * 1.2f) continue // 직전 위치(남은 흔적)는 제외
                val score: Float
                if (!hasVel) {
                    if (cy > by + half) continue // 처음엔 위/옆으로만 날아간다고 가정
                    score = hypot(cx - px, cy - py)
                } else {
                    score = hypot(cx - predX, cy - predY)
                }
                if (score < bestScore) { bestScore = score; best = bl }
            }
            if (best != null) {
                val nx = best[0]; val ny = best[1]
                if (hasVel) { vx = 0.5f * vx + 0.5f * (nx - px); vy = 0.5f * vy + 0.5f * (ny - py) }
                else { vx = nx - px; vy = ny - py; hasVel = true }
                px = nx; py = ny
                raw.add(TracerPoint(video.timeOf(k), px / w, py / h))
                miss = 0
            } else {
                miss++
                px = predX; py = predY
                if (miss >= 5 || !hasVel) {
                    if (!hasVel && k - launch < 3) { prevGray = cur; k++; continue }
                    break
                }
            }
            if (px < 0 || py < 0 || px >= w || py >= h) break
            prevGray = cur
            onProgress(50 + ((k - launch) * 50 / max(1, endIdx - launch)).coerceIn(0, 50))
            k++
        }
        onProgress(100)
        val launchMs = video.timeOf(launch)
        if (raw.size < 4) return TrackResult(emptyList(), raw, launchMs)
        return TrackResult(smoothFit(raw), raw, launchMs)
    }

    /** 두 장면에서 달라진 픽셀 덩어리를 찾음. 결과: [중심x, 중심y, 넓이] */
    private fun findBlobs(a: Gray, b: Gray, cx: Float, cy: Float, r: Float, thr: Int): List<FloatArray> {
        val w = a.w
        val x0 = max(0, (cx - r).toInt()); val x1 = min(w - 1, (cx + r).toInt())
        val y0 = max(0, (cy - r).toInt()); val y1 = min(a.h - 1, (cy + r).toInt())
        if (x1 <= x0 || y1 <= y0) return emptyList()
        val bw = x1 - x0 + 1; val bh = y1 - y0 + 1
        val mask = BooleanArray(bw * bh)
        for (y in 0 until bh) for (x in 0 until bw) {
            val i = (y + y0) * w + (x + x0)
            mask[y * bw + x] = abs(a.px[i] - b.px[i]) > thr
        }
        val seen = BooleanArray(bw * bh)
        val out = ArrayList<FloatArray>()
        val stack = IntArray(bw * bh)
        for (s in mask.indices) {
            if (!mask[s] || seen[s]) continue
            var sp = 0; stack[sp++] = s; seen[s] = true
            var area = 0; var sx = 0L; var sy = 0L
            while (sp > 0) {
                val q = stack[--sp]
                val qx = q % bw; val qy = q / bw
                area++; sx += qx; sy += qy
                if (qx > 0) { val n = q - 1; if (mask[n] && !seen[n]) { seen[n] = true; stack[sp++] = n } }
                if (qx < bw - 1) { val n = q + 1; if (mask[n] && !seen[n]) { seen[n] = true; stack[sp++] = n } }
                if (qy > 0) { val n = q - bw; if (mask[n] && !seen[n]) { seen[n] = true; stack[sp++] = n } }
                if (qy < bh - 1) { val n = q + bw; if (mask[n] && !seen[n]) { seen[n] = true; stack[sp++] = n } }
            }
            if (area > 2000) continue
            out.add(floatArrayOf(x0 + sx.toFloat() / area, y0 + sy.toFloat() / area, area.toFloat()))
        }
        return out
    }

    /** 2차 곡선(포물선)으로 맞추고, 너무 튀는 점은 빼고 다시 맞춤 */
    private fun smoothFit(pts: List<TracerPoint>): List<TracerPoint> {
        var use = pts
        repeat(2) {
            if (use.size < 4) return pts
            val t0 = use[0].timeMs
            val ts = use.map { (it.timeMs - t0) / 1000.0 }
            val cx = quadFit(ts, use.map { it.x.toDouble() }) ?: return pts
            val cy = quadFit(ts, use.map { it.y.toDouble() }) ?: return pts
            val res = use.mapIndexed { i, p ->
                val t = ts[i]
                hypot(p.x - (cx[0] + cx[1] * t + cx[2] * t * t), p.y - (cy[0] + cy[1] * t + cy[2] * t * t))
            }
            val med = res.sorted()[res.size / 2]
            val keep = use.filterIndexed { i, _ -> i == 0 || res[i] <= max(med * 3.0, 0.01) }
            use = keep
        }
        val t0 = use[0].timeMs
        val ts = use.map { (it.timeMs - t0) / 1000.0 }
        val cx = quadFit(ts, use.map { it.x.toDouble() }) ?: return use
        val cy = quadFit(ts, use.map { it.y.toDouble() }) ?: return use
        val tEnd = use.last().timeMs
        val out = ArrayList<TracerPoint>()
        var t = t0
        while (t <= tEnd) {
            val s = (t - t0) / 1000.0
            out.add(TracerPoint(t, (cx[0] + cx[1] * s + cx[2] * s * s).toFloat(), (cy[0] + cy[1] * s + cy[2] * s * s).toFloat()))
            t += 10
        }
        // 첫 점은 실제 공 자리에 고정
        if (out.isNotEmpty()) out[0] = TracerPoint(t0, use[0].x, use[0].y)
        return out
    }

    /** 최소제곱 2차식 v = c0 + c1 t + c2 t² */
    private fun quadFit(t: List<Double>, v: List<Double>): DoubleArray? {
        var s0 = 0.0; var s1 = 0.0; var s2 = 0.0; var s3 = 0.0; var s4 = 0.0
        var b0 = 0.0; var b1 = 0.0; var b2 = 0.0
        for (i in t.indices) {
            val x = t[i]; val x2 = x * x
            s0 += 1; s1 += x; s2 += x2; s3 += x2 * x; s4 += x2 * x2
            b0 += v[i]; b1 += v[i] * x; b2 += v[i] * x2
        }
        val m = arrayOf(doubleArrayOf(s0, s1, s2), doubleArrayOf(s1, s2, s3), doubleArrayOf(s2, s3, s4))
        val det = det3(m)
        if (abs(det) < 1e-12) return null
        fun rep(col: Int): Array<DoubleArray> = Array(3) { r ->
            DoubleArray(3) { c -> if (c == col) doubleArrayOf(b0, b1, b2)[r] else m[r][c] }
        }
        return doubleArrayOf(det3(rep(0)) / det, det3(rep(1)) / det, det3(rep(2)) / det)
    }

    private fun det3(m: Array<DoubleArray>): Double =
        m[0][0] * (m[1][1] * m[2][2] - m[1][2] * m[2][1]) -
            m[0][1] * (m[1][0] * m[2][2] - m[1][2] * m[2][0]) +
            m[0][2] * (m[1][0] * m[2][1] - m[1][1] * m[2][0])
}
