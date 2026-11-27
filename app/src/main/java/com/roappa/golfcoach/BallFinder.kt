package com.roappa.golfcoach

import android.content.Context
import android.graphics.Bitmap
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarker
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** 공 후보. x, y 는 0~1 비율, r 은 가로 대비 반지름 비율, score 가 클수록 공일 확률 높음 */
class BallCandidate(val x: Float, val y: Float, val r: Float, val score: Float)

/**
 * 한 장면에서 골프공 찾기:
 * 작고, 동그랗고, 하얗고, 주변보다 확 밝은 점을 찾음.
 * 사람 몸(장갑 낀 손, 흰 신발)은 자세 인식으로 걸러냄.
 */
object BallFinder {

    fun find(context: Context, bmp: Bitmap): List<BallCandidate> {
        val w = bmp.width; val h = bmp.height
        val px = IntArray(w * h)
        bmp.getPixels(px, 0, w, 0, 0, w, h)
        val lum = IntArray(w * h)
        val mask = BooleanArray(w * h)
        for (i in px.indices) {
            val c = px[i]
            val r = (c shr 16) and 0xFF; val g = (c shr 8) and 0xFF; val b = c and 0xFF
            val l = (r * 77 + g * 150 + b * 29) shr 8
            lum[i] = l
            val sat = max(r, max(g, b)) - min(r, min(g, b))
            mask[i] = l >= 160 && sat < 70
        }

        val body = bodyPoints(context, bmp)

        val seen = BooleanArray(w * h)
        val stack = IntArray(w * h)
        val maxSide = max(6, (w * 0.05f).toInt())
        val out = ArrayList<BallCandidate>()
        for (s in mask.indices) {
            if (!mask[s] || seen[s]) continue
            var sp = 0; stack[sp++] = s; seen[s] = true
            var area = 0; var sx = 0L; var sy = 0L; var lsum = 0L
            var minX = w; var maxX = 0; var minY = h; var maxY = 0
            while (sp > 0) {
                val q = stack[--sp]
                val qx = q % w; val qy = q / w
                area++; sx += qx; sy += qy; lsum += lum[q]
                if (qx < minX) minX = qx; if (qx > maxX) maxX = qx
                if (qy < minY) minY = qy; if (qy > maxY) maxY = qy
                if (qx > 0) { val n = q - 1; if (mask[n] && !seen[n]) { seen[n] = true; stack[sp++] = n } }
                if (qx < w - 1) { val n = q + 1; if (mask[n] && !seen[n]) { seen[n] = true; stack[sp++] = n } }
                if (qy > 0) { val n = q - w; if (mask[n] && !seen[n]) { seen[n] = true; stack[sp++] = n } }
                if (qy < h - 1) { val n = q + w; if (mask[n] && !seen[n]) { seen[n] = true; stack[sp++] = n } }
            }
            val bw = maxX - minX + 1; val bh = maxY - minY + 1
            if (area < 4 || bw > maxSide || bh > maxSide) continue
            val aspect = bw.toFloat() / bh
            if (aspect < 0.5f || aspect > 2f) continue
            val fill = area.toFloat() / (bw * bh)
            if (fill < 0.45f) continue

            // 주변 고리 밝기와 비교
            val pad = max(3, max(bw, bh))
            var rs = 0L; var rc = 0; var rBright = 0
            for (y in max(0, minY - pad)..min(h - 1, maxY + pad)) {
                for (x in max(0, minX - pad)..min(w - 1, maxX + pad)) {
                    if (x in minX..maxX && y in minY..maxY) continue
                    val i = y * w + x
                    rs += lum[i]; rc++
                    if (mask[i]) rBright++
                }
            }
            if (rc == 0) continue
            val ringMean = rs.toFloat() / rc
            val blobMean = lsum.toFloat() / area
            val contrast = blobMean - ringMean
            if (contrast < 35f) continue
            if (rBright.toFloat() / rc > 0.15f) continue

            val cx = sx.toFloat() / area; val cy = sy.toFloat() / area
            val nx = cx / w; val ny = cy / h
            if (nearBody(body, nx, ny, w.toFloat() / h)) continue

            val score = contrast * fill * (1f + 0.6f * ny)
            out.add(BallCandidate(nx, ny, max(bw, bh) / 2f / w, score))
        }
        return out.sortedByDescending { it.score }.take(5)
    }

    private class BodyPt(val x: Float, val y: Float, val radius: Float)

    /** 손(장갑)과 발(신발) 위치. 실패하면 빈 목록 */
    private fun bodyPoints(context: Context, bmp: Bitmap): List<BodyPt> {
        return try {
            val options = PoseLandmarker.PoseLandmarkerOptions.builder()
                .setBaseOptions(BaseOptions.builder().setModelAssetPath("pose_landmarker_full.task").build())
                .setRunningMode(RunningMode.IMAGE)
                .setNumPoses(1)
                .build()
            val lm = PoseLandmarker.createFromOptions(context, options)
            val res = lm.detect(BitmapImageBuilder(bmp).build())
            lm.close()
            val pts = res.landmarks().firstOrNull() ?: return emptyList()
            val list = ArrayList<BodyPt>()
            for (i in 15..22) list.add(BodyPt(pts[i].x(), pts[i].y(), 0.05f))
            for (i in 27..32) list.add(BodyPt(pts[i].x(), pts[i].y(), 0.025f))
            list
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun nearBody(body: List<BodyPt>, x: Float, y: Float, aspect: Float): Boolean {
        for (b in body) {
            if (hypot((x - b.x) * aspect, y - b.y) < b.radius) return true
        }
        return false
    }
}
