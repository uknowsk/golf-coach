package com.roappa.golfcoach

import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.VideoView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.widget.NestedScrollView
import androidx.lifecycle.lifecycleScope
import com.google.android.material.progressindicator.LinearProgressIndicator
import com.google.android.material.slider.Slider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class SwingAnalysisActivity : AppCompatActivity() {

    private lateinit var overlay: SwingOverlayView
    private lateinit var controller: PlayerController
    private lateinit var range: RangePicker
    private lateinit var reportBox: LinearLayout
    private lateinit var uri: Uri
    private var dtl = false
    private var lefty = false
    private var busy = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_swing)
        setupEdgeToEdge(findViewById(R.id.root))
        setupTopBar("스윙 분석")
        uri = intent.data ?: run { finish(); return }
        dtl = intent.getBooleanExtra(MainActivity.EXTRA_DTL, false)
        lefty = intent.getBooleanExtra(MainActivity.EXTRA_LEFTY, false)

        overlay = findViewById(R.id.overlay)
        reportBox = findViewById(R.id.reportBox)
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
            "슬라이드바로 어드레스 직전과 피니시 직후를 찾아 구간을 정하면 더 정확하고 빨라요"

        findViewById<Button>(R.id.btnAnalyze).setOnClickListener { analyze() }
        showIntro()
    }

    private fun showIntro() {
        reportBox.removeAllViews()
        reportBox.addView(TextView(this).apply {
            text = "구간을 정한 뒤 '이 구간 분석하기'를 눌러주세요.\n정면 영상은 머리·스웨이, 측면 영상은 스윙 궤도가 정확해요."
            setTextAppearance(R.style.Golf_Caption)
            setPadding(dp(4), dp(8), dp(4), 0)
        })
    }

    private fun analyze() {
        if (busy) return
        busy = true
        controller.pause()
        val startMs = range.startMs
        val endMs = range.endMs
        val box = findViewById<View>(R.id.progressBox)
        val bar = findViewById<LinearProgressIndicator>(R.id.progressBar)
        val txt = findViewById<TextView>(R.id.progressText)
        box.visibility = View.VISIBLE
        bar.visibility = View.VISIBLE
        bar.progress = 0
        txt.text = "AI 코치가 영상을 보는 중..."
        overlay.report = null
        findViewById<LinearLayout>(R.id.extraButtons).removeAllViews()

        lifecycleScope.launch {
            val result = try {
                withContext(Dispatchers.Default) {
                    VideoFrames(this@SwingAnalysisActivity, uri).use { v ->
                        val pose = PoseExtractor.run(this@SwingAnalysisActivity, v, startMs, endMs) { p ->
                            runOnUiThread { bar.progress = p }
                        }
                        Pair(SwingEvaluator.evaluate(pose, dtl, lefty), pose.frames.size)
                    }
                }
            } catch (e: Exception) {
                null
            }
            busy = false
            box.visibility = View.GONE
            val r = result?.first
            if (r == null) {
                val msg = when {
                    result == null -> "분석 중 문제가 생겼어요. 다른 영상으로 해볼까요?"
                    result.second < 10 -> "사람을 잘 못 찾았어요. 몸 전체가 나오는 영상인지 확인해주세요."
                    else -> "이 구간에서 스윙 동작을 못 찾았어요. 어드레스부터 피니시까지 들어가게 구간을 넓혀주세요."
                }
                showMessage(msg)
                return@launch
            }
            overlay.report = r
            showReport(r)
            addJumpButtons(r)
            controller.seekTo(r.addressMs)
            findViewById<NestedScrollView>(R.id.scroll).post {
                findViewById<NestedScrollView>(R.id.scroll).smoothScrollTo(0, reportBox.top)
            }
        }
    }

    private fun showMessage(msg: String) {
        reportBox.removeAllViews()
        reportBox.addView(card().apply {
            addView(TextView(context).apply {
                text = msg
                setTextAppearance(R.style.Golf_Body)
            })
        })
    }

    private fun addJumpButtons(r: SwingReport) {
        val box = findViewById<LinearLayout>(R.id.extraButtons)
        box.removeAllViews()
        listOf("탑" to r.topMs, "임팩트" to r.impactMs).forEach { (name, t) ->
            val b = layoutInflater.inflate(R.layout.tonal_button, box, false) as Button
            b.text = name
            b.setOnClickListener { controller.pause(); controller.seekTo(t) }
            box.addView(b)
        }
    }

    private fun color(id: Int) = ContextCompat.getColor(this, id)

    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setBackgroundResource(R.drawable.card_bg)
        setPadding(dp(16), dp(14), dp(16), dp(14))
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(10) }
    }

    private fun showReport(r: SwingReport) {
        reportBox.removeAllViews()
        val t = r.total

        reportBox.addView(card().apply {
            gravity = Gravity.CENTER_HORIZONTAL
            addView(TextView(context).apply {
                text = "종합 점수"
                setTextAppearance(R.style.Golf_Caption)
            })
            addView(TextView(context).apply {
                text = t?.toString() ?: "-"
                textSize = 56f
                setTypeface(Typeface.create("sans-serif", Typeface.BOLD))
                setTextColor(levelColor(levelOf(t)))
            })
            addView(TextView(context).apply {
                text = when {
                    t == null -> "점수를 매길 항목이 부족해요"
                    t >= 80 -> "프로 느낌 나는데요?"
                    t >= 60 -> "좋아요. 조금만 다듬으면 확 달라져요"
                    else -> "고칠 포인트가 확실해요. 하나씩 잡아봐요"
                }
                setTextAppearance(R.style.Golf_Body)
                gravity = Gravity.CENTER
            })
        })

        for (m in r.metrics) reportBox.addView(metricCard(m))

        reportBox.addView(TextView(this).apply {
            text = "영상 속 관절 위치로 추정한 결과라 촬영 각도에 따라 오차가 있을 수 있어요. " +
                "원 = 어드레스 때 머리 위치 (빨갛게 변하면 머리가 많이 움직인 것) · 파랑 = 백스윙 손 궤적 · 주황 = 다운스윙"
            setTextAppearance(R.style.Golf_Caption)
            setPadding(dp(4), dp(12), dp(4), dp(8))
        })
    }

    private fun levelOf(score: Int?): Level = when {
        score == null -> Level.NA
        score >= 75 -> Level.GOOD
        score >= 45 -> Level.OK
        else -> Level.BAD
    }

    private fun levelColor(l: Level) = when (l) {
        Level.GOOD -> color(R.color.good)
        Level.OK -> color(R.color.ok)
        Level.BAD -> color(R.color.bad)
        Level.NA -> color(R.color.na)
    }

    private fun metricCard(m: Metric): View = card().apply {
        val badge = when (m.level) {
            Level.GOOD -> "좋아요"
            Level.OK -> "보통"
            Level.BAD -> "고쳐요"
            Level.NA -> "판단 불가"
        }
        val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        row.addView(TextView(context).apply {
            text = m.title
            setTextAppearance(R.style.Golf_Headline)
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(TextView(context).apply {
            text = if (m.score != null) "${m.score}점 · $badge" else badge
            textSize = 14f
            setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL))
            setTextColor(levelColor(m.level))
        })
        addView(row)
        addView(TextView(context).apply {
            text = m.summary
            setTextAppearance(R.style.Golf_Caption)
            setPadding(0, dp(4), 0, 0)
        })
        addView(View(context).apply {
            setBackgroundColor(color(R.color.separator))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1).apply {
                topMargin = dp(10); bottomMargin = dp(10)
            }
        })
        addView(TextView(context).apply {
            text = m.tip
            setTextAppearance(R.style.Golf_Body)
        })
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
