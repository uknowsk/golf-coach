package com.roappa.golfcoach

import android.app.Activity
import android.content.res.Configuration
import android.view.View
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import java.util.Locale

/** 화면을 상태바/내비게이션바 안쪽으로 맞춰서 버튼이 홈·뒤로가기 버튼에 가리지 않게 함 */
fun Activity.setupEdgeToEdge(root: View) {
    WindowCompat.setDecorFitsSystemWindows(window, false)
    val night = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
    WindowCompat.getInsetsController(window, root).apply {
        isAppearanceLightStatusBars = !night
        isAppearanceLightNavigationBars = !night
    }
    val l = root.paddingLeft; val t = root.paddingTop; val r = root.paddingRight; val b = root.paddingBottom
    ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
        val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
        v.setPadding(l + bars.left, t + bars.top, r + bars.right, b + bars.bottom)
        WindowInsetsCompat.CONSUMED
    }
    ViewCompat.requestApplyInsets(root)
}

/** 상단 바(뒤로 + 제목) 연결 */
fun Activity.setupTopBar(title: String) {
    findViewById<TextView>(R.id.topTitle)?.text = title
    findViewById<View>(R.id.btnBack)?.setOnClickListener { finish() }
}

fun secText(ms: Long): String = String.format(Locale.US, "%.1f", ms / 1000.0)
