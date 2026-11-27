package com.roappa.golfcoach

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.media.MediaMetadataRetriever
import android.net.Uri
import java.io.Closeable

/** 영상에서 프레임(한 장면)을 한 장씩 꺼내주는 도우미 */
class VideoFrames(context: Context, uri: Uri) : Closeable {
    private val retriever = MediaMetadataRetriever().apply { setDataSource(context, uri) }

    val durationMs: Long =
        retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L

    private val metaFrameCount: Int =
        retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_FRAME_COUNT)?.toIntOrNull() ?: 0

    private val rotation: Int =
        retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0

    private val rawW: Int =
        retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
    private val rawH: Int =
        retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0

    /** 화면에 보이는 방향 기준 가로/세로 */
    val displayW: Int = if (rotation == 90 || rotation == 270) rawH else rawW
    val displayH: Int = if (rotation == 90 || rotation == 270) rawW else rawH

    /** 프레임 번호로 읽을 수 있으면 true, 아니면 시간(30fps 가정)으로 읽음 */
    private val indexMode = metaFrameCount > 0
    val frameCount: Int = if (indexMode) metaFrameCount else ((durationMs * 30) / 1000).toInt().coerceAtLeast(1)

    fun timeOf(index: Int): Long =
        if (frameCount <= 0) 0L else durationMs * index / frameCount

    fun indexAt(timeMs: Long): Int =
        if (durationMs <= 0) 0 else ((timeMs * frameCount) / durationMs).toInt().coerceIn(0, frameCount - 1)

    /** index 번째 장면을 가로 maxWidth 이하로 줄여서 돌려줌 */
    fun frame(index: Int, maxWidth: Int): Bitmap? {
        val raw: Bitmap = try {
            if (indexMode) retriever.getFrameAtIndex(index)
            else retriever.getFrameAtTime(timeOf(index) * 1000, MediaMetadataRetriever.OPTION_CLOSEST)
        } catch (e: Exception) {
            null
        } ?: return null

        var bmp = raw
        // 일부 기기에서 회전이 안 된 채로 나오는 경우 보정
        if (rotation != 0 && displayW > 0 && displayH > 0 && displayW != displayH) {
            val wantPortrait = displayH > displayW
            val isPortrait = bmp.height > bmp.width
            if (wantPortrait != isPortrait) {
                val m = Matrix().apply { postRotate(rotation.toFloat()) }
                val r = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
                if (r != bmp) bmp.recycle()
                bmp = r
            }
        }
        if (bmp.width > maxWidth) {
            val h = (bmp.height.toFloat() * maxWidth / bmp.width).toInt().coerceAtLeast(1)
            val s = Bitmap.createScaledBitmap(bmp, maxWidth, h, true)
            if (s != bmp) bmp.recycle()
            bmp = s
        }
        if (bmp.config != Bitmap.Config.ARGB_8888) {
            val c = bmp.copy(Bitmap.Config.ARGB_8888, false)
            bmp.recycle()
            bmp = c
        }
        return bmp
    }

    override fun close() {
        try { retriever.release() } catch (_: Exception) { }
    }
}
