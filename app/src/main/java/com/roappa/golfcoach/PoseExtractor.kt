package com.roappa.golfcoach

import android.content.Context
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarker

/** 한 장면의 몸 관절 위치(33개). 좌표는 0~1 비율 */
class PoseFrame(val timeMs: Long, val pts: FloatArray) {
    fun x(i: Int) = pts[i * 3]
    fun y(i: Int) = pts[i * 3 + 1]
    fun vis(i: Int) = pts[i * 3 + 2]
}

class PoseResult(val frames: List<PoseFrame>, val aspect: Float)

/** MediaPipe로 영상 속 사람의 관절을 찾아냄 */
object PoseExtractor {
    private const val MODEL = "pose_landmarker_full.task"
    private const val MAX_FRAMES = 240

    fun run(context: Context, video: VideoFrames, startMs: Long, endMs: Long, onProgress: (Int) -> Unit): PoseResult {
        val options = PoseLandmarker.PoseLandmarkerOptions.builder()
            .setBaseOptions(BaseOptions.builder().setModelAssetPath(MODEL).build())
            .setRunningMode(RunningMode.VIDEO)
            .setNumPoses(1)
            .setMinPoseDetectionConfidence(0.5f)
            .setMinPosePresenceConfidence(0.5f)
            .setMinTrackingConfidence(0.5f)
            .build()
        val landmarker = PoseLandmarker.createFromOptions(context, options)

        val first = video.indexAt(startMs)
        val last = maxOf(first + 1, video.indexAt(endMs))
        val span = last - first + 1
        val step = maxOf(1, span / MAX_FRAMES)
        val out = ArrayList<PoseFrame>()
        var aspect = if (video.displayH > 0) video.displayW.toFloat() / video.displayH else 9f / 16f
        var lastTs = -1L
        var idx = first
        try {
            while (idx <= last && idx < video.frameCount) {
                val bmp = video.frame(idx, 480)
                if (bmp != null) {
                    aspect = bmp.width.toFloat() / bmp.height
                    var ts = video.timeOf(idx)
                    if (ts <= lastTs) ts = lastTs + 1
                    lastTs = ts
                    val img = BitmapImageBuilder(bmp).build()
                    val res = landmarker.detectForVideo(img, ts)
                    val lms = res.landmarks()
                    if (lms.isNotEmpty() && lms[0].size >= 33) {
                        val arr = FloatArray(33 * 3)
                        for (i in 0 until 33) {
                            val p = lms[0][i]
                            arr[i * 3] = p.x()
                            arr[i * 3 + 1] = p.y()
                            arr[i * 3 + 2] = p.visibility().orElse(1f)
                        }
                        out.add(PoseFrame(ts, arr))
                    }
                    bmp.recycle()
                }
                idx += step
                onProgress(((idx - first) * 100 / span).coerceIn(0, 100))
            }
        } finally {
            landmarker.close()
        }
        return PoseResult(smooth(out), aspect)
    }

    /** 덜덜 떨림을 줄이려고 앞뒤 장면과 평균 */
    private fun smooth(frames: List<PoseFrame>): List<PoseFrame> {
        if (frames.size < 3) return frames
        return frames.indices.map { i ->
            val a = frames[maxOf(0, i - 1)].pts
            val b = frames[i].pts
            val c = frames[minOf(frames.size - 1, i + 1)].pts
            val arr = FloatArray(b.size)
            for (k in arr.indices) arr[k] = (a[k] + 2 * b[k] + c[k]) / 4f
            PoseFrame(frames[i].timeMs, arr)
        }
    }
}
