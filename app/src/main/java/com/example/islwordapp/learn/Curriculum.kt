package com.example.islwordapp.learn

import android.content.Context
import org.json.JSONObject

data class Level(
    val number: Int,
    val title: String,
    val words: List<String>,
    /** Words of the previous level that must be mastered to unlock this one. */
    val unlockAfterMastered: Int,
    /** Serve each look-alike pair back to back instead of single words. */
    val pairDrill: Boolean
)

/**
 * Word pairs and game levels, read from assets/curriculum.json so the
 * team can edit them without code changes. Levels only limit the game's
 * word pool; Learn and Practice are open for every word.
 */
class Curriculum(
    val pairs: List<Pair<String, String>>,
    val levels: List<Level>
) {
    init {
        require(levels.isNotEmpty()) { "Curriculum needs at least one level" }
    }

    /** The other word in [word]'s look-alike pair, if any. */
    fun partnerOf(word: String): String? = pairs.firstNotNullOfOrNull { (a, b) ->
        when {
            a.equals(word, ignoreCase = true) -> b
            b.equals(word, ignoreCase = true) -> a
            else -> null
        }
    }

    fun isUnlocked(level: Level, mastered: Set<String>): Boolean {
        val index = levels.indexOf(level)
        if (index <= 0) return true
        val previous = levels[index - 1]
        return previous.words.count { it in mastered } >= level.unlockAfterMastered &&
            isUnlocked(previous, mastered)
    }

    fun unlockedLevels(mastered: Set<String>): List<Level> = levels.filter { isUnlocked(it, mastered) }

    fun highestUnlocked(mastered: Set<String>): Level = unlockedLevels(mastered).last()

    /** Pairs whose both words belong to [level]. */
    fun pairsIn(level: Level): List<Pair<String, String>> =
        pairs.filter { (a, b) -> a in level.words && b in level.words }

    companion object {

        const val ASSET_NAME = "curriculum.json"

        fun load(context: Context, labels: List<String>): Curriculum {
            val json = context.assets.open(ASSET_NAME).bufferedReader().use { it.readText() }
            return parse(json, labels)
        }

        /** Words not in [labels] (the model's vocabulary) are dropped. */
        fun parse(json: String, labels: List<String>): Curriculum {
            val known = labels.associateBy { it.lowercase() }
            fun canonical(word: String): String? = known[word.trim().lowercase()]

            val root = JSONObject(json)

            val pairsJson = root.getJSONArray("pairs")
            val pairs = (0 until pairsJson.length()).mapNotNull { i ->
                val pair = pairsJson.getJSONArray(i)
                val a = canonical(pair.getString(0))
                val b = canonical(pair.getString(1))
                if (a != null && b != null) a to b else null
            }

            val levelsJson = root.getJSONArray("levels")
            val levels = (0 until levelsJson.length()).map { i ->
                val level = levelsJson.getJSONObject(i)
                val wordsJson = level.getJSONArray("words")
                Level(
                    number = level.getInt("number"),
                    title = level.getString("title"),
                    words = (0 until wordsJson.length()).mapNotNull { canonical(wordsJson.getString(it)) },
                    unlockAfterMastered = level.optInt("unlockAfterMastered", 0),
                    pairDrill = level.optBoolean("pairDrill", false)
                )
            }.filter { it.words.isNotEmpty() }

            return Curriculum(pairs, levels)
        }
    }
}
