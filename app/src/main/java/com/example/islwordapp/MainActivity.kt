package com.example.islwordapp

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.widget.Button
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat

/** Practice mode: record a sign and see what the model thinks it is. */
class MainActivity : AppCompatActivity(), HandSignPipeline.Listener {

    private lateinit var tvHands: TextView
    private lateinit var tvProgress: TextView
    private lateinit var tvPrediction: TextView
    private lateinit var tvConfidence: TextView
    private lateinit var btnRecord: Button
    private lateinit var btnEnd: Button

    private lateinit var pipeline: HandSignPipeline

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) {
                pipeline.startCamera()
            } else {
                tvPrediction.text = "Prediction: Camera permission denied"
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        tvHands = findViewById(R.id.tvHands)
        tvProgress = findViewById(R.id.tvProgress)
        tvPrediction = findViewById(R.id.tvPrediction)
        tvConfidence = findViewById(R.id.tvConfidence)
        btnRecord = findViewById(R.id.btnRecord)
        btnEnd = findViewById(R.id.btnEnd)

        pipeline = HandSignPipeline(this, findViewById<PreviewView>(R.id.previewView), this)

        findViewById<Button>(R.id.btnPlayGame).setOnClickListener {
            startActivity(Intent(this, WordGameActivity::class.java))
        }

        btnRecord.setOnClickListener {
            pipeline.startRecording()
            tvProgress.text = "Frames: 0"
            tvPrediction.text = "Prediction: recording..."
            tvConfidence.text = "Confidence: --"
            btnRecord.isEnabled = false
            btnEnd.isEnabled = true
        }

        btnEnd.setOnClickListener { pipeline.endRecording() }

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
            == PackageManager.PERMISSION_GRANTED
        ) {
            pipeline.startCamera()
        } else {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    // --- HandSignPipeline.Listener (main thread) ---

    override fun onHandsDetected(count: Int) {
        tvHands.text = "Hands: $count"
    }

    override fun onFrameProgress(frames: Int, handVisible: Boolean) {
        tvProgress.text = if (handVisible) "Frames: $frames" else "Frames: $frames | Show hand clearly"
    }

    override fun onClassifying() {
        tvPrediction.text = "Prediction: classifying..."
        btnEnd.isEnabled = false
    }

    override fun onResult(result: HandSignPipeline.Result) {
        when (result) {
            HandSignPipeline.Result.NoFrames -> {
                tvPrediction.text = "Prediction: No hand frames captured - try again"
                tvConfidence.text = "Confidence: --"
            }
            HandSignPipeline.Result.Error -> {
                tvPrediction.text = "Prediction: error - try again"
            }
            is HandSignPipeline.Result.Success -> updatePredictionUI(result.prediction)
        }
        btnRecord.isEnabled = true
        btnEnd.isEnabled = false
    }

    private fun updatePredictionUI(prediction: ISLClassifier.Prediction) {
        tvPrediction.text = if (prediction.isReliable) {
            "Prediction: ${prediction.label}"
        } else {
            "Prediction: Uncertain - try again"
        }

        val labels = pipeline.labels
        val probs = prediction.probabilities

        tvConfidence.text = buildString {
            append("Top-1: ${prediction.label} ${pct(prediction.confidence, 2)}\n")
            append("Top-2: ${prediction.top2Label} ${pct(prediction.top2Confidence, 2)}\n")
            append("Margin: ${pct(prediction.margin, 2)}\n")
            append("Reliable: ${if (prediction.isReliable) "YES" else "NO"}\n\n")
            append("All probabilities:\n")
            append(
                labels.indices
                    .filter { it < probs.size }
                    .joinToString("\n") { i -> "${labels[i]}: ${pct(probs[i], 1)}" }
            )
        }
    }

    private fun pct(value: Float, decimals: Int): String =
        String.format("%.${decimals}f%%", value * 100)

    override fun onDestroy() {
        super.onDestroy()
        pipeline.close()
    }
}
