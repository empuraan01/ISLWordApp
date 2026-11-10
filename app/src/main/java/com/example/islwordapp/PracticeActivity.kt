package com.example.islwordapp

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.widget.NestedScrollView
import com.example.islwordapp.camera.HandSignPipeline
import com.example.islwordapp.feedback.Feedback
import com.example.islwordapp.feedback.FeedbackAdvisor
import com.example.islwordapp.feedback.countsAsAttempt
import com.example.islwordapp.progress.FeedbackLog
import com.example.islwordapp.progress.ProgressRules
import com.example.islwordapp.progress.ProgressStore
import com.example.islwordapp.ui.CameraStage
import com.example.islwordapp.ui.FeedbackUi
import com.example.islwordapp.ui.errorFeedbackUi
import com.example.islwordapp.ui.toUi
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.progressindicator.LinearProgressIndicator
import java.util.Locale

/**
 * Practice mode.
 *  - Targeted (opened from a word with [EXTRA_TARGET]): sign that word;
 *    attempts count toward mastery.
 *  - Free (no target): sign anything; shows what was recognised and asks
 *    "Was this right?".
 */
class PracticeActivity : AppCompatActivity(), CameraStage.Callbacks {

    companion object {
        const val EXTRA_TARGET = "target"

        fun intent(context: Context, target: String? = null): Intent =
            Intent(context, PracticeActivity::class.java).putExtra(EXTRA_TARGET, target)
    }

    private lateinit var stage: CameraStage
    private lateinit var progressStore: ProgressStore
    private lateinit var feedbackLog: FeedbackLog

    private lateinit var tvTargetProgress: TextView
    private lateinit var resultCard: MaterialCardView
    private lateinit var tvResultTitle: TextView
    private lateinit var tvResultMessage: TextView
    private lateinit var confidenceRow: LinearLayout
    private lateinit var confidenceMeter: LinearProgressIndicator
    private lateinit var tvConfidencePct: TextView
    private lateinit var btnDetails: MaterialButton
    private lateinit var wasRightRow: LinearLayout

    private var target: String? = null
    private var lastSuccess: HandSignPipeline.Result.Success? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_practice)

        progressStore = ProgressStore(this)
        feedbackLog = FeedbackLog(this)
        target = intent.getStringExtra(EXTRA_TARGET)

        tvTargetProgress = findViewById(R.id.tvTargetProgress)
        resultCard = findViewById(R.id.resultCard)
        tvResultTitle = findViewById(R.id.tvResultTitle)
        tvResultMessage = findViewById(R.id.tvResultMessage)
        confidenceRow = findViewById(R.id.confidenceRow)
        confidenceMeter = findViewById(R.id.confidenceMeter)
        tvConfidencePct = findViewById(R.id.tvConfidencePct)
        btnDetails = findViewById(R.id.btnDetails)
        wasRightRow = findViewById(R.id.wasRightRow)

        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }
        btnDetails.setOnClickListener { lastSuccess?.let(::showDetails) }
        findViewById<View>(R.id.btnRightYes).setOnClickListener { onWasRight(true) }
        findViewById<View>(R.id.btnRightNo).setOnClickListener { onWasRight(false) }

        val tvTitle = findViewById<TextView>(R.id.tvTitle)
        val tvPrompt = findViewById<TextView>(R.id.tvPrompt)
        val tvTarget = findViewById<TextView>(R.id.tvTarget)
        val word = target
        if (word == null) {
            tvTitle.setText(R.string.practice_title_free)
            tvPrompt.setText(R.string.practice_free_prompt)
        } else {
            tvTitle.setText(R.string.practice_title_target)
            tvPrompt.setText(R.string.practice_sign_this)
            tvTarget.text = word.uppercase()
            tvTarget.visibility = View.VISIBLE
            tvTargetProgress.visibility = View.VISIBLE
        }

        stage = CameraStage(this, findViewById(R.id.cameraStageRoot), this, "ISL_PRACTICE")
        renderTargetProgress()
    }

    override fun onResume() {
        super.onResume()
        stage.onResume()
        progressStore.reload()
        renderTargetProgress()
    }

    override fun onDestroy() {
        super.onDestroy()
        stage.close()
    }

    // ---- CameraStage.Callbacks ----

    override fun onCaptureStarted() {
        lastSuccess = null
        tvResultTitle.visibility = View.GONE
        tvResultMessage.setText(R.string.practice_result_placeholder)
        confidenceRow.visibility = View.GONE
        btnDetails.visibility = View.GONE
        wasRightRow.visibility = View.GONE
        resultCard.setCardBackgroundColor(
            MaterialColors.getColor(resultCard, com.google.android.material.R.attr.colorSurfaceContainerHighest)
        )
    }

    override fun onCaptureResult(result: HandSignPipeline.Result) {
        when (result) {
            is HandSignPipeline.Result.NoFrames -> showResult(FeedbackAdvisor.forNoFrames().toUi(this))
            HandSignPipeline.Result.Error -> showResult(errorFeedbackUi(this))
            is HandSignPipeline.Result.Success -> onSuccess(result)
        }
    }

    private fun onSuccess(result: HandSignPipeline.Result.Success) {
        lastSuccess = result
        val prediction = result.prediction
        val feedback = FeedbackAdvisor.advise(prediction, result.stats, target)

        var ui = feedback.toUi(this)

        val word = target
        if (word != null && feedback.countsAsAttempt) {
            val wasMastered = progressStore.state.of(word).mastered
            val state = progressStore.recordAttempt(word, feedback is Feedback.Correct)
            if (!wasMastered && state.of(word).mastered) {
                ui = ui.copy(message = ui.message + "\n" + getString(R.string.practice_newly_mastered, word.uppercase()))
            }
            renderTargetProgress()
        }

        showResult(ui)

        confidenceRow.visibility = View.VISIBLE
        val pct = (prediction.confidence * 100).toInt()
        confidenceMeter.setIndicatorColor(ContextCompat.getColor(this, ui.tone.color))
        confidenceMeter.setProgressCompat(pct, true)
        tvConfidencePct.text = getString(R.string.practice_confidence_pct, pct)
        confidenceRow.contentDescription = getString(R.string.practice_confidence) + " " + tvConfidencePct.text
        btnDetails.visibility = View.VISIBLE

        wasRightRow.visibility = if (word == null && feedback is Feedback.Recognized) View.VISIBLE else View.GONE
    }

    private fun showResult(ui: FeedbackUi) {
        tvResultTitle.visibility = View.VISIBLE
        tvResultTitle.text = ui.title
        tvResultTitle.setTextColor(ContextCompat.getColor(this, ui.tone.color))
        tvResultMessage.text = ui.message
        resultCard.setCardBackgroundColor(ContextCompat.getColor(this, ui.tone.container))
    }

    private fun renderTargetProgress() {
        val word = target ?: return
        val p = progressStore.state.of(word)
        tvTargetProgress.text = if (p.mastered) {
            getString(R.string.detail_mastered)
        } else {
            getString(R.string.detail_to_master, p.run, ProgressRules.MASTERY_RUN)
        }
    }

    // ---- Details & "Was this right?" ----

    private fun showDetails(result: HandSignPipeline.Result.Success) {
        val p = result.prediction
        val labels = stage.pipeline.labels
        fun pct(v: Float) = String.format(Locale.getDefault(), "%.1f%%", v * 100)

        val text = buildString {
            append(
                getString(
                    R.string.details_body,
                    p.label, pct(p.confidence),
                    p.top2Label, pct(p.top2Confidence),
                    pct(p.margin),
                    getString(if (p.isReliable) R.string.yes else R.string.no),
                    result.stats.framesRecorded, result.stats.noHandFrames, result.stats.fps
                )
            )
            append("\n\n").append(getString(R.string.details_all)).append('\n')
            labels.indices
                .filter { it < p.probabilities.size }
                .sortedByDescending { p.probabilities[it] }
                .forEach { i -> append(labels[i]).append(": ").append(pct(p.probabilities[i])).append('\n') }
        }

        val pad = (16 * resources.displayMetrics.density).toInt()
        val body = TextView(this).apply {
            this.text = text
            setPadding(pad, pad, pad, pad)
            setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodyMedium)
        }
        val title = TextView(this).apply {
            setText(R.string.details_title)
            setPadding(pad, pad, pad, 0)
            setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_TitleLarge)
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(title)
            addView(body)
        }
        BottomSheetDialog(this).apply {
            setContentView(NestedScrollView(this@PracticeActivity).apply { addView(content) })
            show()
        }
    }

    private fun onWasRight(correct: Boolean) {
        val result = lastSuccess ?: return
        val p = result.prediction
        wasRightRow.visibility = View.GONE

        if (correct) {
            feedbackLog.record(p.label, p.confidence, userSaysCorrect = true, actual = null)
            Toast.makeText(this, R.string.practice_thanks, Toast.LENGTH_SHORT).show()
            return
        }

        val labels = stage.pipeline.labels.filter { it != p.label }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.practice_which_sign)
            .setItems(labels.toTypedArray()) { _, which ->
                feedbackLog.record(p.label, p.confidence, userSaysCorrect = false, actual = labels[which])
                Toast.makeText(this, R.string.practice_thanks, Toast.LENGTH_SHORT).show()
            }
            .setNeutralButton(R.string.practice_not_sure) { _, _ ->
                feedbackLog.record(p.label, p.confidence, userSaysCorrect = false, actual = null)
                Toast.makeText(this, R.string.practice_thanks, Toast.LENGTH_SHORT).show()
            }
            .show()
    }
}
