package com.roappa.golfcoach

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.button.MaterialButton
import com.google.android.material.switchmaterial.SwitchMaterial
import android.widget.RadioButton

class MainActivity : AppCompatActivity() {

    private var pendingTarget: Class<*>? = null

    private val picker = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        val target = pendingTarget ?: return@registerForActivityResult
        if (uri == null) return@registerForActivityResult
        val i = Intent(this, target).apply {
            data = uri
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            putExtra(EXTRA_DTL, findViewById<RadioButton>(R.id.radioDtl).isChecked)
            putExtra(EXTRA_LEFTY, findViewById<SwitchMaterial>(R.id.switchLefty).isChecked)
        }
        startActivity(i)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        findViewById<MaterialButton>(R.id.btnSwing).setOnClickListener { pick(SwingAnalysisActivity::class.java) }
        findViewById<MaterialButton>(R.id.btnTracer).setOnClickListener { pick(BallTracerActivity::class.java) }
    }

    private fun pick(target: Class<*>) {
        pendingTarget = target
        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
    }

    companion object {
        const val EXTRA_DTL = "dtl"
        const val EXTRA_LEFTY = "lefty"
    }
}
