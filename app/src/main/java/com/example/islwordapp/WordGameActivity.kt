package com.example.islwordapp

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import com.example.islwordapp.game.WordSearchGrid
import com.example.islwordapp.game.WordSearchGridGenerator
import com.example.islwordapp.game.WordSearchGridView

/**
 * Word-search + sign game:
 *  Phase 1 (SEARCH): find the target word in a letter grid  -> +2 points
 *  Phase 2 (SIGN):   perform the matching ISL sign on camera -> +2 points
 * Uses the same [HandSignPipeline] as MainActivity's practice mode.
 */
class WordGameActivity : AppCompatActivity(), HandSignPipeline.Listener {

    private enum class Phase { SEARCH, SIGN, RESULT }

    private lateinit var tvScore: TextView
    private lateinit var tvInstruction: TextView
    private lateinit var gridView: WordSearchGridView
    private lateinit var signPhaseLayout: FrameLayout
    private lateinit var tvHands: TextView
    private lateinit var tvProgress: TextView
    private lateinit var tvSignResult: TextView
    private lateinit var btnRecord: Button
    private lateinit var btnEnd: Button
    private lateinit var btnNext: Button

    private lateinit var pipeline: HandSignPipeline

    private var score = 0

    // Written on the main thread, read by the camera thread via isActive.
    @Volatile
    private var phase = Phase.SEARCH
    private var currentTarget: String = ""
    private var currentGrid: WordSearchGrid? = null

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) {
                pipeline.startCamera()
            } else {
                tvSignResult.text = "Camera permission denied"
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_word_game)

        tvScore = findViewById(R.id.tvScore)
        tvInstruction = findViewById(R.id.tvInstruction)
        gridView = findViewById(R.id.gridView)
        signPhaseLayout = findViewById(R.id.signPhaseLayout)
        tvHands = findViewById(R.id.tvHands)
        tvProgress = findViewById(R.id.tvProgress)
        tvSignResult = findViewById(R.id.tvSignResult)
        btnRecord = findViewById(R.id.btnRecord)
        btnEnd = findViewById(R.id.btnEnd)
        btnNext = findViewById(R.id.btnNext)

        pipeline = HandSignPipeline(
            this,
            findViewById<PreviewView>(R.id.previewView),
            this,
            logTag = "ISL_GAME"
        )
        // Only spend CPU on landmark detection while the player is signing.
        pipeline.isActive = { phase == Phase.SIGN }

        gridView.onSelectionFinished = { path -> onGridSelection(path) }

        btnRecord.setOnClickListener {
            pipeline.startRecording()
            tvProgress.text = "Frames: 0"
            tvSignResult.text = "Recording..."
            btnRecord.isEnabled = false
            btnEnd.isEnabled = true
        }

        btnEnd.setOnClickListener { pipeline.endRecording() }

        btnNext.setOnClickListener { startNewRound() }

        startNewRound()
    }

    private fun startNewRound() {
        phase = Phase.SEARCH
        currentTarget = pipeline.labels.random()
        val grid = WordSearchGridGenerator.generate(
            target = currentTarget,
            pool = pipeline.labels
        )
        currentGrid = grid
        gridView.setGrid(grid)

        tvInstruction.text = "Find: ${currentTarget.uppercase()}"
        gridView.visibility = View.VISIBLE
        signPhaseLayout.visibility = View.GONE
        btnNext.visibility = View.GONE
        tvSignResult.text = ""
    }

    private fun onGridSelection(path: List<Pair<Int, Int>>) {
        if (phase != Phase.SEARCH) return
        val grid = currentGrid ?: return

        val targetPlacement = grid.placements.firstOrNull {
            it.word.equals(currentTarget, ignoreCase = true)
        } ?: return

        val matches = path == targetPlacement.cells || path == targetPlacement.cells.reversed()
        if (matches) {
            gridView.markFound(targetPlacement.cells)
            score += 2
            tvScore.text = "Score: $score"
            beginSignPhase()
        }
    }

    private fun beginSignPhase() {
        phase = Phase.SIGN
        gridView.visibility = View.GONE
        signPhaseLayout.visibility = View.VISIBLE
        tvInstruction.text = "Now sign: ${currentTarget.uppercase()}"
        tvSignResult.text = "Grid found (+2). Sign it on camera."
        btnRecord.isEnabled = true
        btnEnd.isEnabled = false

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
            == PackageManager.PERMISSION_GRANTED
        ) {
            pipeline.startCamera() // no-op after the first round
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
        tvSignResult.text = "Checking sign..."
        btnEnd.isEnabled = false
    }

    override fun onResult(result: HandSignPipeline.Result) {
        btnRecord.isEnabled = true
        btnEnd.isEnabled = false

        when (result) {
            HandSignPipeline.Result.NoFrames ->
                tvSignResult.text = "No hand frames captured - try again"
            HandSignPipeline.Result.Error ->
                tvSignResult.text = "Error checking sign - try again"
            is HandSignPipeline.Result.Success -> onSignPrediction(result.prediction)
        }
    }

    private fun onSignPrediction(prediction: ISLClassifier.Prediction) {
        // Ignore a late result if the round already moved on.
        if (phase != Phase.SIGN) return

        val correct = prediction.isReliable &&
            prediction.label.equals(currentTarget, ignoreCase = true)

        if (correct) {
            score += 2
            tvScore.text = "Score: $score"
            tvSignResult.text = "Correct! ${prediction.label} " +
                "(${String.format("%.0f", prediction.confidence * 100)}%). +2"
            phase = Phase.RESULT
            btnNext.visibility = View.VISIBLE
        } else {
            tvSignResult.text = "Got '${prediction.label}', not '${currentTarget}'. Try again."
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        pipeline.close()
    }
}
