package com.example.islwordapp

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.accessibility.AccessibilityManager
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.example.islwordapp.camera.HandSignPipeline
import com.example.islwordapp.feedback.Feedback
import com.example.islwordapp.feedback.FeedbackAdvisor
import com.example.islwordapp.feedback.countsAsAttempt
import com.example.islwordapp.game.ShuffleBag
import com.example.islwordapp.game.WordSearchGrid
import com.example.islwordapp.game.WordSearchGridGenerator
import com.example.islwordapp.game.WordSearchGridView
import com.example.islwordapp.learn.Curriculum
import com.example.islwordapp.learn.Level
import com.example.islwordapp.learn.SignClipView
import com.example.islwordapp.progress.ProgressStore
import com.example.islwordapp.ui.CameraStage
import com.example.islwordapp.ui.FeedbackUi
import com.example.islwordapp.ui.Tone
import com.example.islwordapp.ui.errorFeedbackUi
import com.example.islwordapp.ui.toUi
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.progressindicator.LinearProgressIndicator

/**
 * Sign-first game. A session is [SESSION_LENGTH] words from the chosen level:
 *  - optional word-search warm-up: find the word in a letter grid (+1)
 *  - sign it on camera (+2, or +1 after a hint)
 *  - Hint and Skip are always available; they're highlighted after
 *    [STUCK_AFTER] failed attempts so nobody gets trapped on a word
 * Ends with a summary: score, accuracy, newly mastered and review words.
 */
class WordGameActivity : AppCompatActivity(), CameraStage.Callbacks {

    private enum class Phase { WARM_UP, SIGN, DONE }

    private companion object {
        const val SESSION_LENGTH = 10
        const val STUCK_AFTER = 3
        const val POINTS_WARM_UP = 1
        const val POINTS_SIGN = 2
        const val POINTS_SIGN_WITH_HINT = 1
    }

    private lateinit var stage: CameraStage
    private lateinit var progressStore: ProgressStore
    private lateinit var settings: AppSettings
    private lateinit var curriculum: Curriculum
    private lateinit var labels: List<String>

    private lateinit var tvScore: TextView
    private lateinit var chipLevels: ChipGroup
    private lateinit var tvLevelTitle: TextView
    private lateinit var tvRound: TextView
    private lateinit var roundProgress: LinearProgressIndicator
    private lateinit var tvPrompt: TextView
    private lateinit var tvTargetWord: TextView
    private lateinit var tvHint: TextView
    private lateinit var resultCard: MaterialCardView
    private lateinit var tvResultTitle: TextView
    private lateinit var tvResultMessage: TextView
    private lateinit var tvStuck: TextView
    private lateinit var btnHint: MaterialButton
    private lateinit var btnSkip: MaterialButton
    private lateinit var btnNext: MaterialButton
    private lateinit var switchWarmUp: MaterialSwitch
    private lateinit var gridContainer: View
    private lateinit var gridView: WordSearchGridView

    private var talkBackOn = false

    /** Per-level bags so words don't repeat across "Play again". Items are 1 word or a pair. */
    private val bags = mutableMapOf<Int, ShuffleBag<List<String>>>()

    private lateinit var level: Level
    private var sessionWords: List<String> = emptyList()
    private var index = 0
    private var score = 0
    private var countedAttempts = 0
    private var correctAttempts = 0
    private var wordsSigned = 0
    private val reviewWords = linkedSetOf<String>()
    private var masteredBefore: Set<String> = emptySet()

    // Read by the camera thread via pipeline.isActive.
    @Volatile
    private var phase = Phase.SIGN
    private var target = ""
    private var failures = 0
    private var hintUsed = false
    private var grid: WordSearchGrid? = null

    /** Session index the in-flight attempt belongs to; stale results (after Skip) are dropped. */
    private var attemptIndex = -1

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_word_game)

        progressStore = ProgressStore(this)
        settings = AppSettings(this)
        labels = Vocabulary.labels(this)
        curriculum = Curriculum.load(this, labels)

        tvScore = findViewById(R.id.tvScore)
        chipLevels = findViewById(R.id.chipLevels)
        tvLevelTitle = findViewById(R.id.tvLevelTitle)
        tvRound = findViewById(R.id.tvRound)
        roundProgress = findViewById(R.id.roundProgress)
        tvPrompt = findViewById(R.id.tvPrompt)
        tvTargetWord = findViewById(R.id.tvTargetWord)
        tvHint = findViewById(R.id.tvHint)
        resultCard = findViewById(R.id.resultCard)
        tvResultTitle = findViewById(R.id.tvResultTitle)
        tvResultMessage = findViewById(R.id.tvResultMessage)
        tvStuck = findViewById(R.id.tvStuck)
        btnHint = findViewById(R.id.btnHint)
        btnSkip = findViewById(R.id.btnSkip)
        btnNext = findViewById(R.id.btnNext)
        switchWarmUp = findViewById(R.id.switchWarmUp)
        gridContainer = findViewById(R.id.gridContainer)
        gridView = findViewById(R.id.gridView)

        stage = CameraStage(this, findViewById(R.id.cameraStageRoot), this, "ISL_GAME")
        // Only spend CPU on hand detection while the player is signing.
        stage.pipeline.isActive = { phase == Phase.SIGN }

        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }
        btnHint.setOnClickListener { onHint() }
        btnSkip.setOnClickListener { onSkip() }
        btnNext.setOnClickListener { nextWord() }
        gridView.onSelectionFinished = { path -> onGridSelection(path) }

        // The drag-to-select grid isn't usable with a screen reader, so skip it.
        val am = getSystemService(ACCESSIBILITY_SERVICE) as AccessibilityManager
        talkBackOn = am.isEnabled && am.isTouchExplorationEnabled
        if (talkBackOn) {
            switchWarmUp.visibility = View.GONE
        } else {
            switchWarmUp.isChecked = settings.warmUpEnabled
            switchWarmUp.setOnCheckedChangeListener { _, checked -> settings.warmUpEnabled = checked }
        }

        val mastered = progressStore.masteredWords()
        level = curriculum.levels.firstOrNull {
            it.number == settings.lastGameLevel && curriculum.isUnlocked(it, mastered)
        } ?: curriculum.highestUnlocked(mastered)
        buildLevelChips()
        startSession()
    }

    override fun onResume() {
        super.onResume()
        stage.onResume()
    }

    override fun onDestroy() {
        super.onDestroy()
        stage.close()
    }

    // ---- Levels & sessions ----

    private fun buildLevelChips() {
        chipLevels.setOnCheckedStateChangeListener(null)
        chipLevels.removeAllViews()
        val mastered = progressStore.masteredWords()

        for ((i, lvl) in curriculum.levels.withIndex()) {
            val unlocked = curriculum.isUnlocked(lvl, mastered)
            val chip = Chip(this, null, com.google.android.material.R.attr.chipStyle).apply {
                id = View.generateViewId()
                tag = lvl.number
                text = getString(R.string.game_level_chip, lvl.number)
                contentDescription =
                    getString(if (unlocked) R.string.game_level_chip else R.string.game_level_locked, lvl.number)
                isCheckable = unlocked
                if (!unlocked) {
                    setChipIconResource(R.drawable.ic_lock)
                    isChipIconVisible = true
                }
                isChecked = lvl.number == level.number
                if (!unlocked) {
                    val previous = curriculum.levels[i - 1]
                    setOnClickListener {
                        Toast.makeText(
                            this@WordGameActivity,
                            getString(R.string.game_level_locked_toast, lvl.unlockAfterMastered, previous.number),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }
            chipLevels.addView(chip)
        }

        chipLevels.setOnCheckedStateChangeListener { group, ids ->
            val number = ids.firstOrNull()?.let { group.findViewById<Chip>(it).tag as Int } ?: return@setOnCheckedStateChangeListener
            if (number != level.number) {
                level = curriculum.levels.first { it.number == number }
                settings.lastGameLevel = number
                startSession()
            }
        }
    }

    private fun startSession() {
        progressStore.reload()
        masteredBefore = progressStore.masteredWords()
        tvLevelTitle.text = level.title
        sessionWords = buildSessionWords(level)
        index = 0
        score = 0
        countedAttempts = 0
        correctAttempts = 0
        wordsSigned = 0
        reviewWords.clear()
        showWord()
    }

    private fun buildSessionWords(level: Level): List<String> {
        val bag = bags.getOrPut(level.number) {
            val units = if (level.pairDrill) {
                curriculum.pairsIn(level).map { (a, b) -> listOf(a, b) }
            } else {
                level.words.map { listOf(it) }
            }
            ShuffleBag(units)
        }
        val words = mutableListOf<String>()
        while (words.size < SESSION_LENGTH) {
            val unit = bag.next()
            // Look-alike drill: both words of a pair back to back, in random order.
            words += if (level.pairDrill) unit.shuffled() else unit
        }
        return words.take(SESSION_LENGTH)
    }

    // ---- One word ----

    private fun showWord() {
        target = sessionWords[index]
        failures = 0
        hintUsed = false

        tvScore.text = getString(R.string.game_score, score)
        tvRound.text = getString(R.string.game_round, index + 1, sessionWords.size)
        roundProgress.max = sessionWords.size
        roundProgress.setProgressCompat(index, true)
        tvTargetWord.text = target.uppercase()
        tvHint.visibility = View.GONE
        resultCard.visibility = View.GONE
        tvStuck.visibility = View.GONE
        btnNext.visibility = View.GONE
        btnHint.isEnabled = true
        btnSkip.isEnabled = true
        btnHint.clearAnimation()

        val warmUp = !talkBackOn && switchWarmUp.isChecked
        if (warmUp) enterWarmUp() else enterSign()
    }

    private fun enterWarmUp() {
        phase = Phase.WARM_UP
        stage.reset()
        stage.interactive = false
        tvPrompt.text = getString(R.string.game_find_word, target.uppercase())
        val newGrid = WordSearchGridGenerator.generate(target = target, pool = labels)
        grid = newGrid
        gridView.setGrid(newGrid)
        gridView.contentDescription = getString(R.string.cd_grid, target.uppercase())
        gridContainer.visibility = View.VISIBLE
    }

    private fun enterSign() {
        phase = Phase.SIGN
        gridContainer.visibility = View.GONE
        tvPrompt.setText(R.string.game_sign_word)
        stage.interactive = true
    }

    private fun onGridSelection(path: List<Pair<Int, Int>>) {
        if (phase != Phase.WARM_UP) return
        val g = grid ?: return

        val placement = g.placements.firstOrNull { it.word.equals(target, ignoreCase = true) } ?: return
        if (path == placement.cells || path == placement.cells.reversed()) {
            gridView.markFound(placement.cells)
            addPoints(POINTS_WARM_UP)
            showResult(FeedbackUi(getString(R.string.game_points, POINTS_WARM_UP),
                getString(R.string.game_grid_found, POINTS_WARM_UP), Tone.GOOD))
            gridView.postDelayed({ if (phase == Phase.WARM_UP) enterSign() }, 900)
            return
        }

        val decoy = g.placements.firstOrNull {
            !it.word.equals(target, ignoreCase = true) && (path == it.cells || path == it.cells.reversed())
        }
        if (decoy != null) {
            gridView.markDecoy(decoy.cells)
            showResult(FeedbackUi(getString(R.string.fb_wrong_title),
                getString(R.string.game_grid_decoy, decoy.word, target.uppercase()), Tone.WARN))
        } else {
            gridView.flashWrong(path)
            showResult(FeedbackUi(getString(R.string.fb_wrong_title),
                getString(R.string.game_grid_not_quite, target.uppercase()), Tone.WARN))
        }
    }

    // ---- CameraStage.Callbacks ----

    override fun onCaptureStarted() {
        attemptIndex = index
        resultCard.visibility = View.GONE
    }

    override fun onCaptureResult(result: HandSignPipeline.Result) {
        // Ignore a late result if the word already moved on (e.g. Skip while checking).
        if (phase != Phase.SIGN || attemptIndex != index) return

        when (result) {
            is HandSignPipeline.Result.NoFrames -> showResult(FeedbackAdvisor.forNoFrames().toUi(this))
            HandSignPipeline.Result.Error -> showResult(errorFeedbackUi(this))
            is HandSignPipeline.Result.Success -> onSignResult(result)
        }
    }

    private fun onSignResult(result: HandSignPipeline.Result.Success) {
        val feedback = FeedbackAdvisor.advise(result.prediction, result.stats, target)
        var ui = feedback.toUi(this)

        if (feedback.countsAsAttempt) {
            val correct = feedback is Feedback.Correct
            countedAttempts++
            progressStore.recordAttempt(target, correct)

            if (correct) {
                correctAttempts++
                wordsSigned++
                val points = if (hintUsed) POINTS_SIGN_WITH_HINT else POINTS_SIGN
                addPoints(points)
                ui = ui.copy(title = ui.title + "  " + getString(R.string.game_points, points))
                showResult(ui)
                finishWord()
                return
            }

            failures++
            if (failures >= 2) reviewWords += target
            if (failures >= STUCK_AFTER) showStuck()
        }
        showResult(ui)
    }

    // ---- Hint / Skip / Next ----

    private fun onHint() {
        hintUsed = true
        val first = target.first().uppercase()
        val partner = curriculum.partnerOf(target)
        tvHint.text = if (partner != null) {
            getString(R.string.game_hint_text_pair, first, partner.uppercase())
        } else {
            getString(R.string.game_hint_text, first)
        }
        tvHint.visibility = View.VISIBLE

        if (SignClipView.hasClip(this, target)) {
            val view = LayoutInflater.from(this).inflate(R.layout.dialog_sign_clip, null)
            val clip = view.findViewById<SignClipView>(R.id.clipView)
            clip.contentDescription = getString(R.string.cd_sign_clip, target)
            clip.play(target)
            MaterialAlertDialogBuilder(this)
                .setTitle(target.uppercase())
                .setView(view)
                .setPositiveButton(android.R.string.ok, null)
                .show()
        }
    }

    private fun onSkip() {
        progressStore.recordSkip(target)
        reviewWords += target
        stage.reset()
        Toast.makeText(this, R.string.game_skipped, Toast.LENGTH_SHORT).show()
        nextWord()
    }

    private fun finishWord() {
        phase = Phase.DONE
        stage.interactive = false
        btnHint.isEnabled = false
        btnSkip.isEnabled = false
        tvStuck.visibility = View.GONE
        btnHint.clearAnimation()
        btnNext.setText(if (index + 1 >= sessionWords.size) R.string.game_finish else R.string.game_next)
        btnNext.visibility = View.VISIBLE
        btnNext.requestFocus()
    }

    private fun nextWord() {
        index++
        if (index >= sessionWords.size) {
            roundProgress.setProgressCompat(sessionWords.size, true)
            showSummary()
        } else {
            showWord()
        }
    }

    private fun showStuck() {
        if (tvStuck.visibility == View.VISIBLE) return
        tvStuck.visibility = View.VISIBLE
        // A gentle pulse to draw the eye to Hint.
        btnHint.animate().scaleX(1.08f).scaleY(1.08f).setDuration(220).withEndAction {
            btnHint.animate().scaleX(1f).scaleY(1f).setDuration(220).start()
        }.start()
    }

    // ---- Summary ----

    private fun showSummary() {
        phase = Phase.DONE
        stage.interactive = false
        progressStore.reload()
        val newlyMastered = sessionWords.distinct().filter {
            it in progressStore.masteredWords() && it !in masteredBefore
        }

        val view = LayoutInflater.from(this).inflate(R.layout.sheet_session_summary, null)
        view.findViewById<TextView>(R.id.tvSummaryScore).text = getString(R.string.summary_score, score)
        view.findViewById<TextView>(R.id.tvSummarySigned).text =
            getString(R.string.summary_signed, wordsSigned, sessionWords.size)
        val accuracy = if (countedAttempts == 0) 0 else correctAttempts * 100 / countedAttempts
        view.findViewById<TextView>(R.id.tvSummaryAccuracy).text = getString(R.string.summary_accuracy, accuracy)
        view.findViewById<TextView>(R.id.tvSummaryMastered).apply {
            if (newlyMastered.isNotEmpty()) {
                text = getString(R.string.summary_mastered, newlyMastered.joinToString { it.uppercase() })
                visibility = View.VISIBLE
            }
        }
        view.findViewById<TextView>(R.id.tvSummaryReview).text =
            if (reviewWords.isEmpty()) getString(R.string.summary_review_none)
            else getString(R.string.summary_review, reviewWords.joinToString { it.uppercase() })

        val sheet = BottomSheetDialog(this)
        sheet.setContentView(view)
        sheet.setCancelable(false)
        view.findViewById<View>(R.id.btnSummaryHome).setOnClickListener {
            sheet.dismiss()
            finish()
        }
        view.findViewById<View>(R.id.btnSummaryAgain).setOnClickListener {
            sheet.dismiss()
            buildLevelChips() // a level may have just unlocked
            startSession()
        }
        sheet.show()
    }

    // ---- Helpers ----

    private fun addPoints(points: Int) {
        score += points
        tvScore.text = getString(R.string.game_score, score)
    }

    private fun showResult(ui: FeedbackUi) {
        resultCard.visibility = View.VISIBLE
        resultCard.setCardBackgroundColor(ContextCompat.getColor(this, ui.tone.container))
        tvResultTitle.text = ui.title
        tvResultTitle.setTextColor(ContextCompat.getColor(this, ui.tone.color))
        tvResultMessage.text = ui.message
    }
}
