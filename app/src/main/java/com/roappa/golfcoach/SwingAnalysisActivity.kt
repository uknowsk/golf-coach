package com.roappa.golfcoach

import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.SeekBar
import android.widget.TextView
import android.widget.VideoView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.google.android.material.button.MaterialButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class SwingAnalysisActivity : AppCompatActivity() {

    private lateinit var overlay: SwingOverlayView
    private lateinit var controller: PlayerController
    private lateinit var reportBox: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_swing)
        val uri: Uri = intent.data ?: run { finish(); return }
        val dtl = intent.getBooleanExtra(MainActivity.EXTRA_DTL, false)
        val lefty = intent.getBooleanExtra(MainActivity.EXTRA_LEFTY, false)

        overlay = findViewById(R.id.overlay)
        reportBox = findViewById(R.id.reportBox)
        val videoView = findViewById<VideoView>(R.id.videoView)
        controller = PlayerController(
            videoView,
            findViewById<SeekBar>(R.id.seekBar),
            findViewById<Button>(R.id.btnPlay),
            findViewById<Button>(R.id.btnSpeed),
        ) { t -> overlay.timeMs = t }
        controller.load(uri)

        val progressBox = findViewById<View>(R.id.progressBox)
        val progressBar = findViewById<ProgressBar>(R.id.progressBar)
        val progressText = findViewById<TextView>(R.id.progressText)

        lifecycleScope.launch {
            val report = try {
                withContext(Dispatchers.Default) {
                    VideoFrames(this@SwingAnalysisActivity, uri).use { v ->
                        val pose = PoseExtractor.run(this@SwingAnalysisActivity, v) { p ->
                            runOnUiThread { progressBar.progress = p }
                        }
                        Pair(SwingEvaluator.evaluate(pose, dtl, lefty), pose.frames.size)
                    }
                }
            } catch (e: Exception) {
                progressText.text = "앗, 분석 중 문제가 생겼어요 😢\n${e.message}"
                progressBar.visibility = View.GONE
                return@launch
            }
            val (r, poseCount) = report
            if (r == null) {
                progressText.text = if (poseCount < 10)
                    "사람을 잘 못 찾았어요 🤔\n몸 전체가 나오게 찍은 영상으로 다시 해볼까요?"
                else
                    "스윙 동작을 못 찾았어요 🤔\n어드레스부터 피니시까지 들어간 영상인지 확인해주세요."
                progressBar.visibility = View.GONE
                return@launch
            }
            progressBox.visibility = View.GONE
            overlay.report = r
            showReport(r)
            addJumpButtons(r)
        }
    }

    private fun addJumpButtons(r: SwingReport) {
        val box = findViewById<LinearLayout>(R.id.extraButtons)
        listOf("탑" to r.topMs, "임팩트" to r.impactMs).forEach { (name, t) ->
            val b = MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
                text = name
                minWidth = 0
                minimumWidth = 0
                setPadding(dp(10), 0, dp(10), 0)
                setOnClickListener { controller.pause(); controller.seekTo(t) }
            }
            val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            lp.marginStart = dp(4)
            box.addView(b, lp)
        }
    }

    private fun showReport(r: SwingReport) {
        reportBox.removeAllViews()
        val head = TextView(this).apply {
            text = if (r.total != null) "종합 점수  ${r.total}점" else "종합 점수  -"
            textSize = 26f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(ContextCompat.getColor(context, R.color.accent))
        }
        reportBox.addView(head)
        val sub = TextView(this).apply {
            val t = r.total
            text = when {
                t == null -> "점수를 매길 항목이 부족해요"
                t >= 80 -> "프로 느낌 나는데요? 🔥"
                t >= 60 -> "좋아요! 조금만 다듬으면 확 달라져요 💪"
                else -> "고칠 포인트가 확실해요. 하나씩 잡아봐요 🙂"
            }
            setTextColor(ContextCompat.getColor(context, R.color.text_dim))
            setPadding(0, dp(2), 0, dp(10))
        }
        reportBox.addView(sub)

        for (m in r.metrics) reportBox.addView(metricCard(m))

        reportBox.addView(TextView(this).apply {
            text = "※ 영상 속 관절 위치로 추정한 결과라 촬영 각도에 따라 오차가 있을 수 있어요.\n초록 원 = 어드레스 때 머리 위치 (빨갛게 변하면 머리가 많이 움직인 것)"
            textSize = 12f
            setTextColor(ContextCompat.getColor(context, R.color.text_dim))
            setPadding(0, dp(8), 0, dp(20))
        })
    }

    private fun metricCard(m: Metric): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.card_bg)
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }
        val color = when (m.level) {
            Level.GOOD -> Color.rgb(76, 195, 138)
            Level.OK -> Color.rgb(255, 200, 61)
            Level.BAD -> Color.rgb(255, 99, 99)
            Level.NA -> Color.rgb(140, 150, 145)
        }
        val badge = when (m.level) {
            Level.GOOD -> "좋아요"
            Level.OK -> "보통"
            Level.BAD -> "고쳐요"
            Level.NA -> "판단 불가"
        }
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        row.addView(TextView(this).apply {
            text = m.title
            textSize = 16f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(ContextCompat.getColor(context, R.color.text))
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(TextView(this).apply {
            text = if (m.score != null) "${m.score}점 · $badge" else badge
            textSize = 14f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(color)
        })
        card.addView(row)
        card.addView(TextView(this).apply {
            text = m.summary
            setTextColor(ContextCompat.getColor(context, R.color.text_dim))
            setPadding(0, dp(4), 0, 0)
        })
        card.addView(TextView(this).apply {
            text = "💡 ${m.tip}"
            setTextColor(ContextCompat.getColor(context, R.color.text))
            setPadding(0, dp(6), 0, 0)
        })
        val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        lp.bottomMargin = dp(10)
        card.layoutParams = lp
        return card
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
