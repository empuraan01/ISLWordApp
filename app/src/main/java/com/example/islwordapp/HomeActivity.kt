package com.example.islwordapp

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.islwordapp.learn.Curriculum
import com.example.islwordapp.progress.ProgressStore
import com.example.islwordapp.progress.WordStatus
import com.example.islwordapp.ui.label
import com.example.islwordapp.ui.showStatus
import com.google.android.material.progressindicator.LinearProgressIndicator

/** Launcher screen: progress summary, Play / Free practice, and every word. */
class HomeActivity : AppCompatActivity() {

    private lateinit var progressStore: ProgressStore
    private lateinit var curriculum: Curriculum
    private lateinit var labels: List<String>
    private lateinit var adapter: WordAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_home)

        labels = Vocabulary.labels(this)
        curriculum = Curriculum.load(this, labels)
        progressStore = ProgressStore(this)

        findViewById<View>(R.id.btnPlay).setOnClickListener {
            startActivity(android.content.Intent(this, WordGameActivity::class.java))
        }
        findViewById<View>(R.id.btnFreePractice).setOnClickListener {
            startActivity(PracticeActivity.intent(this))
        }

        adapter = WordAdapter { word -> startActivity(WordDetailActivity.intent(this, word)) }
        findViewById<RecyclerView>(R.id.rvWords).apply {
            layoutManager = GridLayoutManager(this@HomeActivity, 4)
            adapter = this@HomeActivity.adapter
        }
    }

    override fun onResume() {
        super.onResume()
        progressStore.reload()
        render()
    }

    private fun render() {
        val streak = progressStore.displayedStreak()
        findViewById<TextView>(R.id.tvStreak).text =
            if (streak > 0) getString(R.string.home_streak, streak) else getString(R.string.home_streak_none)

        val mastered = progressStore.masteredWords()
        val masteredCount = labels.count { it in mastered }
        findViewById<TextView>(R.id.tvMastered).text =
            getString(R.string.home_mastered, masteredCount, labels.size)
        findViewById<LinearProgressIndicator>(R.id.masteredProgress).apply {
            max = labels.size
            setProgressCompat(masteredCount, false)
        }

        val level = curriculum.highestUnlocked(mastered)
        findViewById<TextView>(R.id.tvLevel).text = getString(R.string.home_level, level.number, level.title)

        adapter.submit(labels.map { it to progressStore.status(it) })
    }

    private class WordAdapter(
        private val onClick: (String) -> Unit
    ) : RecyclerView.Adapter<WordAdapter.Holder>() {

        private var items: List<Pair<String, WordStatus>> = emptyList()

        fun submit(newItems: List<Pair<String, WordStatus>>) {
            items = newItems
            notifyDataSetChanged() // 20 static items; diffing isn't worth it
        }

        class Holder(view: View) : RecyclerView.ViewHolder(view) {
            val word: TextView = view.findViewById(R.id.tvWord)
            val status: TextView = view.findViewById(R.id.tvStatus)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
            Holder(LayoutInflater.from(parent.context).inflate(R.layout.item_word_card, parent, false))

        override fun getItemCount() = items.size

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val (word, status) = items[position]
            val context = holder.itemView.context
            holder.word.text = word
            holder.status.showStatus(status)
            holder.itemView.contentDescription =
                context.getString(R.string.cd_word_card, word, context.getString(status.label))
            holder.itemView.setOnClickListener { onClick(word) }
        }
    }
}
