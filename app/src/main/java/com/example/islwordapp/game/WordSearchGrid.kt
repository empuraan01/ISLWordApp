package com.example.islwordapp.game

import kotlin.random.Random

/**
 * A placed word's cells, in order from its first letter to its last.
 */
data class PlacedWord(
    val word: String,
    val cells: List<Pair<Int, Int>> // (row, col)
)

data class WordSearchGrid(
    val size: Int,
    val letters: Array<CharArray>,
    val placements: List<PlacedWord>
)

/**
 * Builds a square letter grid containing [target] plus a few decoy words
 * from [pool], each placed once in a straight line (horizontal, vertical,
 * or diagonal, forwards or backwards). Remaining cells are filled with
 * random letters.
 */
object WordSearchGridGenerator {

    private val directions = listOf(
        0 to 1,   // right
        1 to 0,   // down
        1 to 1,   // diagonal down-right
        1 to -1   // diagonal down-left
    )

    fun generate(
        target: String,
        pool: List<String>,
        decoyCount: Int = 2,
        random: Random = Random.Default
    ): WordSearchGrid {
        val decoys = pool
            .filter { !it.equals(target, ignoreCase = true) }
            .shuffled(random)
            .take(decoyCount)

        val words = (listOf(target) + decoys).map { it.uppercase() }
        val longest = words.maxOf { it.length }
        val size = maxOf(longest + 2, 10)

        val grid = Array(size) { CharArray(size) { ' ' } }
        val placements = mutableListOf<PlacedWord>()

        for (word in words) {
            placeWord(word, grid, size, random)?.let { placements.add(it) }
        }

        for (r in 0 until size) {
            for (c in 0 until size) {
                if (grid[r][c] == ' ') {
                    grid[r][c] = ('A' + random.nextInt(26))
                }
            }
        }

        return WordSearchGrid(size, grid, placements)
    }

    /**
     * Valid range (inclusive-min, exclusive-max) for a line's starting
     * coordinate along one axis, given step [d] and word [length], so that
     * every cell start + d*i for i in 0 until length stays within [0, size).
     */
    private fun startBounds(d: Int, length: Int, size: Int): Pair<Int, Int> {
        return if (d >= 0) {
            0 to (size - d * (length - 1))
        } else {
            (-d * (length - 1)) to size
        }
    }

    private fun placeWord(
        word: String,
        grid: Array<CharArray>,
        size: Int,
        random: Random,
        maxAttempts: Int = 200
    ): PlacedWord? {
        repeat(maxAttempts) {
            val (dr, dc) = directions.random(random)
            val reversed = random.nextBoolean()
            val letters = if (reversed) word.reversed() else word

            val (minRow, maxRow) = startBounds(dr, letters.length, size)
            val (minCol, maxCol) = startBounds(dc, letters.length, size)

            if (maxRow <= minRow || maxCol <= minCol) return@repeat

            val startRow = minRow + random.nextInt(maxRow - minRow)
            val startCol = minCol + random.nextInt(maxCol - minCol)

            val cells = (0 until letters.length).map { i ->
                startRow + dr * i to startCol + dc * i
            }

            val fits = cells.withIndex().all { (i, cell) ->
                val (r, c) = cell
                grid[r][c] == ' ' || grid[r][c] == letters[i]
            }
            if (!fits) return@repeat

            cells.forEachIndexed { i, (r, c) -> grid[r][c] = letters[i] }

            val orderedCells = if (reversed) cells.reversed() else cells
            return PlacedWord(word, orderedCells)
        }
        return null
    }
}
