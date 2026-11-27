package com.roappa.golfcoach

import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.math.sqrt

enum class Level { GOOD, OK, BAD, NA }

class Metric(
    val title: String,
    val score: Int?,
    val summary: String,
    val tip: String,
) {
    val level: Level
        get() = when {
            score == null -> Level.NA
            score >= 75 -> Level.GOOD
            score >= 45 -> Level.OK
            else -> Level.BAD
        }
}

class SwingReport(
    val frames: List<PoseFrame>,
    val aspect: Float,
    val address: Int,
    val top: Int,
    val impact: Int,
    val total: Int?,
    val metrics: List<Metric>,
    /** 어드레스 때 코(머리) 위치, 0~1 비율 */
    val headX: Float,
    val headY: Float,
    /** 머리 허용 범위 반지름 (세로 길이 비율) */
    val headRadius: Float,
    /** 어드레스 때 골반 가운데 x (0~1) */
    val hipLineX: Float,
    val showHipLine: Boolean,
) {
    val addressMs get() = frames[address].timeMs
    val topMs get() = frames[top].timeMs
    val impactMs get() = frames[impact].timeMs
}

/**
 * 관절 위치로 스윙을 채점.
 * 거리는 모두 "몸통 길이(어깨~골반)" 대비 비율로 계산해서 키/거리와 상관없게 함.
 */
object SwingEvaluator {
    private const val NOSE = 0

    fun evaluate(r: PoseResult, dtl: Boolean, lefty: Boolean): SwingReport? {
        val f = r.frames
        if (f.size < 10) return null
        val a = r.aspect

        // 리드(타겟쪽) / 트레일 관절 번호. 오른손잡이는 왼쪽이 리드
        val lShoulder = if (!lefty) 11 else 12
        val lElbow = if (!lefty) 13 else 14
        val lWrist = if (!lefty) 15 else 16
        val lIndex = if (!lefty) 19 else 20
        val lHip = if (!lefty) 23 else 24
        val tHip = if (!lefty) 24 else 23
        val trailWord = if (!lefty) "오른" else "왼"

        fun X(p: PoseFrame, i: Int) = p.x(i) * a
        fun Y(p: PoseFrame, i: Int) = p.y(i)
        fun handX(p: PoseFrame) = (X(p, 15) + X(p, 16)) / 2f
        fun handY(p: PoseFrame) = (Y(p, 15) + Y(p, 16)) / 2f
        fun hipX(p: PoseFrame) = (X(p, 23) + X(p, 24)) / 2f
        fun hipY(p: PoseFrame) = (Y(p, 23) + Y(p, 24)) / 2f
        fun shY(p: PoseFrame) = (Y(p, 11) + Y(p, 12)) / 2f
        fun shX(p: PoseFrame) = (X(p, 11) + X(p, 12)) / 2f

        val n = f.size
        var scale = (0 until minOf(5, n)).map { hypot(shX(f[it]) - hipX(f[it]), shY(f[it]) - hipY(f[it])) }.average().toFloat()
        if (scale < 0.05f) scale = 0.25f

        // ---------- 1) 스윙 구간 찾기 ----------
        val hy = FloatArray(n) { handY(f[it]) }
        val hx = FloatArray(n) { handX(f[it]) }
        var start = -1
        for (i in 1 until n) {
            if (hypot(hx[i] - hx[0], hy[i] - hy[0]) > 0.25f * scale) { start = i; break }
        }
        if (start < 0) return null
        val address = maxOf(0, start - 1)

        var runMin = hy[start]
        var top = start
        for (i in start until n) {
            if (hy[i] < runMin) { runMin = hy[i]; top = i }
            else if (hy[i] > runMin + 0.4f * scale) break
        }
        val addrY = hy[address]
        if (addrY - runMin < 0.5f * scale) return null // 손이 충분히 안 올라감 = 스윙 아님

        var impact = -1
        for (i in top + 1 until n) {
            if (hy[i] >= addrY - 0.15f * scale) { impact = i; break }
        }
        if (impact < 0) {
            impact = (top + 1 until n).maxByOrNull { hy[it] } ?: (n - 1)
        } else {
            val end = minOf(n - 1, impact + 3)
            impact = (impact..end).maxByOrNull { hy[it] } ?: impact
        }
        if (impact <= top) impact = minOf(n - 1, top + 1)

        val fa = f[address]
        val metrics = ArrayList<Metric>()

        // ---------- 2) 머리 움직임 ----------
        run {
            val nx0 = X(fa, NOSE); val ny0 = Y(fa, NOSE)
            var maxD = 0f; var mdx = 0f; var mdy = 0f
            for (i in address..impact) {
                val dx = X(f[i], NOSE) - nx0
                val dy = Y(f[i], NOSE) - ny0
                val d = hypot(dx, dy)
                if (d > maxD) { maxD = d; mdx = dx; mdy = dy }
            }
            val ratio = maxD / scale
            val score = scoreOf(ratio, 0.10f, 0.40f)
            val tip = when {
                score >= 75 -> "머리가 아주 안정적이에요! 지금처럼 공을 끝까지 보세요 👍"
                abs(mdy) > abs(mdx) && mdy < 0 -> "스윙 중 몸이 위로 일어나요. 무릎과 허리 숙인 각도를 임팩트까지 그대로 유지해보세요."
                abs(mdy) > abs(mdx) -> "머리가 아래로 푹 숙여져요. 상체를 누르지 말고 척추 각도만 유지하세요."
                else -> "머리가 옆으로 흔들려요. 머리는 공 뒤에 '못 박았다' 생각하고 몸통만 돌려보세요."
            }
            metrics.add(Metric("머리 움직임", score, "머리가 몸통 길이의 ${pct(ratio)}만큼 움직였어요", tip))
        }

        // ---------- 3) 스웨이 / 얼리 익스텐션 ----------
        if (!dtl) {
            var dir = sign(X(fa, tHip) - X(fa, lHip))
            if (dir == 0f) dir = 1f
            val hip0 = hipX(fa)
            var maxShift = 0f
            for (i in address..top) maxShift = maxOf(maxShift, (hipX(f[i]) - hip0) * dir)
            val ratio = maxShift / scale
            val score = scoreOf(ratio, 0.08f, 0.35f)
            val tip = if (score >= 75) "골반이 제자리에서 잘 돌아요! 꼬임이 좋아요 👍"
            else "백스윙 때 골반이 ${trailWord}쪽으로 밀려요(스웨이). ${trailWord} 무릎이 바깥으로 무너지지 않게 버티면서 '미는' 대신 '돌린다'는 느낌으로!"
            metrics.add(Metric("스웨이 (골반 옆으로 밀림)", score, "백스윙 때 골반이 몸통 길이의 ${pct(ratio)}만큼 옆으로 이동했어요", tip))
        } else {
            var ballDir = sign(hx[address] - hipX(fa))
            if (ballDir == 0f) ballDir = 1f
            val shift = (hipX(f[impact]) - hipX(fa)) * ballDir
            val ratio = maxOf(0f, shift) / scale
            val score = scoreOf(ratio, 0.08f, 0.30f)
            val tip = if (score >= 75) "임팩트까지 골반 위치를 잘 지켜요 👍"
            else "임팩트 때 골반이 공 쪽으로 밀려 나와요(얼리 익스텐션). 엉덩이가 뒤쪽 벽에 붙어 있다는 느낌으로 회전해보세요."
            metrics.add(Metric("얼리 익스텐션 (골반 앞으로 밀림)", score, "임팩트 때 골반이 공 쪽으로 몸통 길이의 ${pct(ratio)} 나왔어요", tip))
            metrics.add(Metric("스웨이 (골반 옆으로 밀림)", null, "정면(마주보고) 영상에서 볼 수 있어요", "정면에서 한 번 더 찍어 분석해보세요."))
        }

        // ---------- 4) 캐스팅 (손목 일찍 풀림) ----------
        val midY = (shY(fa) + hipY(fa)) / 2f
        var mid = -1
        for (i in top..impact) if (hy[i] >= midY) { mid = i; break }
        run {
            fun bend(p: PoseFrame): Float {
                val ex = X(p, lElbow) - X(p, lWrist); val ey = Y(p, lElbow) - Y(p, lWrist)
                val ix = X(p, lIndex) - X(p, lWrist); val iy = Y(p, lIndex) - Y(p, lWrist)
                val l1 = sqrt(ex * ex + ey * ey); val l2 = sqrt(ix * ix + iy * iy)
                if (l1 < 1e-4f || l2 < 1e-4f) return 0f
                val c = ((ex * ix + ey * iy) / (l1 * l2)).coerceIn(-1f, 1f)
                return 180f - Math.toDegrees(acos(c).toDouble()).toFloat()
            }
            val tops = (maxOf(address, top - 1)..minOf(impact, top + 1)).map { bend(f[it]) }
            val bendTop = tops.average().toFloat()
            val visOk = f[top].vis(lIndex) > 0.3f
            if (mid < 0 || bendTop < 20f || !visOk) {
                metrics.add(Metric("캐스팅 (손목 일찍 풀림)", null, "손목 각도를 잘 못 봤어요", "손이 잘 보이게, 조금 더 가까이서 찍어보세요."))
            } else {
                val bendMid = bend(f[mid])
                val keep = bendMid / bendTop
                val score = scoreOf(keep, 0.70f, 0.20f)
                val tip = if (score >= 75) "손목 각도(래그)를 잘 끌고 내려와요! 비거리의 비밀이에요 👍"
                else "다운스윙 초반에 손목이 일찍 풀려요(캐스팅). 손이 ${trailWord}쪽 허벅지에 올 때까지 손목 꺾임을 유지하고, 팔이 아니라 몸통 회전으로 끌고 내려오세요."
                metrics.add(Metric("캐스팅 (손목 일찍 풀림)", score,
                    "손목 꺾임: 탑 ${bendTop.roundToInt()}° → 다운스윙 중간 ${bendMid.roundToInt()}° (${pct(keep.coerceAtMost(1.5f))} 유지) · 추정치", tip))
            }
        }

        // ---------- 5) 스윙 궤도 ----------
        if (dtl) {
            var back = -1
            for (i in address..top) if (hy[i] <= midY) { back = i; break }
            if (back < 0 || mid < 0) {
                metrics.add(Metric("스윙 궤도", null, "궤도를 계산할 장면을 못 찾았어요", "몸 전체가 나오게 찍어보세요."))
            } else {
                var ballDir = sign(hx[address] - hipX(fa))
                if (ballDir == 0f) ballDir = 1f
                val off = (hx[mid] - hx[back]) * ballDir / scale
                val eff = if (off > 0) off else -off * 0.6f
                val score = scoreOf(eff, 0.06f, 0.35f)
                val (summary, tip) = when {
                    off > 0.10f -> "아웃-인 (엎어치기) 경향이에요" to
                        "다운스윙 때 손이 백스윙보다 바깥(공 쪽)으로 나와요. 하체부터 먼저 돌리고, ${trailWord} 팔꿈치를 옆구리에 붙이며 내려오세요. 슬라이스의 주범이에요!"
                    off < -0.15f -> "인-아웃이 강한 편이에요" to
                        "안쪽에서 너무 많이 들어와요. 훅이나 푸시가 나면 임팩트 때 몸통을 조금 더 돌려주세요."
                    else -> "좋은 궤도예요 (인-스퀘어-인)" to "백스윙과 다운스윙 길이 잘 맞아요 👍"
                }
                metrics.add(Metric("스윙 궤도", score, summary, tip))
            }
        } else {
            metrics.add(Metric("스윙 궤도", null, "측면(뒤에서) 영상에서 정확하게 볼 수 있어요",
                "화면의 손 궤적을 참고하세요: 파랑 = 백스윙, 주황 = 다운스윙"))
        }

        val scored = metrics.mapNotNull { it.score }
        val total = if (scored.isEmpty()) null else scored.average().roundToInt()

        return SwingReport(
            frames = f, aspect = a, address = address, top = top, impact = impact,
            total = total, metrics = metrics,
            headX = fa.x(NOSE), headY = fa.y(NOSE), headRadius = 0.10f * scale,
            hipLineX = (fa.x(23) + fa.x(24)) / 2f, showHipLine = !dtl,
        )
    }

    /** good 이하면 100점, bad 이상이면 0점, 사이는 비례 (반대 방향도 지원) */
    private fun scoreOf(v: Float, good: Float, bad: Float): Int {
        val t = ((v - good) / (bad - good)).coerceIn(0f, 1f)
        return ((1f - t) * 100f).roundToInt()
    }

    private fun pct(r: Float) = "${(r * 100).roundToInt()}%"
}
