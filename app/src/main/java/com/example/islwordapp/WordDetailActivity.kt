package com.example.islwordapp

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.example.islwordapp.learn.Curriculum
import com.example.islwordapp.learn.SignClipView
import com.example.islwordapp.progress.ProgressRules
import com.example.islwordapp.progress.ProgressStore
import com.example.islwordapp.ui.showStatus
import com.google.android.material.button.MaterialButton

/** Learn one word: reference clip (or placeholder), progress, and "Try it". */
class WordDetailActivity : AppCompatActivity() {

    companion object {
        private const val EXTRA_WORD = "word"

        fun intent(context: Context, word: String): Intent =
            Intent(context, WordDetailActivity::class.java).putExtra(EXTRA_WORD, word)
    }

    private lateinit var word: String
    private lateinit var progressStore: ProgressStore

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_word_detail)

        word = intent.getStringExtra(EXTRA_WORD) ?: run { finish(); return }
        progressStore = ProgressStore(this)

        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }
        findViewById<TextView>(R.id.tvWord).text = word.uppercase()
        findViewById<View>(R.id.btnTryIt).setOnClickListener {
            startActivity(PracticeActivity.intent(this, word))
        }

        setUpClip()

        val partner = Curriculum.load(this, Vocabulary.labels(this)).partnerOf(word)
        if (partner != null) {
            findViewById<MaterialButton>(R.id.btnLooksLike).apply {
                text = getString(R.string.detail_looks_like, partner.uppercase())
                visibility = View.VISIBLE
                setOnClickListener {
                    startActivity(intent(this@WordDetailActivity, partner))
                    finish()
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        progressStore.reload()
        renderProgress()
    }

    private fun setUpClip() {
        if (!SignClipView.hasClip(this, word)) return // placeholder stays visible

        val clip = findViewById<SignClipView>(R.id.clipView)
        clip.visibility = View.VISIBLE
        clip.contentDescription = getString(R.string.cd_sign_clip, word)
        findViewById<View>(R.id.clipPlaceholder).visibility = View.GONE
        findViewById<View>(R.id.clipControls).visibility = View.VISIBLE

        clip.play(word)
        findViewById<View>(R.id.btnReplay).setOnClickListener { clip.replay() }
        findViewById<MaterialButton>(R.id.btnSlow).addOnCheckedChangeListener { _, checked ->
            clip.setSlow(checked)
        }
    }

    private fun renderProgress() {
        val p = progressStore.state.of(word)
        findViewById<TextView>(R.id.tvStatus).showStatus(ProgressRules.status(p))
        findViewById<TextView>(R.id.tvStats).text =
            if (p.attempts == 0) getString(R.string.detail_stats_none)
            else getString(R.string.detail_stats, p.attempts, p.successes)
        findViewById<TextView>(R.id.tvToMaster).text =
            if (p.mastered) getString(R.string.detail_mastered)
            else getString(R.string.detail_to_master, p.run, ProgressRules.MASTERY_RUN)
    }
}
