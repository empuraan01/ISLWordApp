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
    val rows: Int,
    val cols: Int,
    val letters: Array<CharArray>,
    val placements: List<PlacedWord>
)

/**
 * Builds a rectangular letter grid (wide, to suit landscape) containing
 * [target] plus a few decoy words from [pool], each placed once in a
 * straight line (horizontal, vertical, or diagonal, forwards or
 * backwards). Remaining cells are filled with random letters.
 *
 * The target is placed first on an empty grid in a direction it fits, so
 * it is always present. Decoys that don't fit are skipped.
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
        rows: Int = 7,
        cols: Int = 12,
        random: Random = Random.Default
    ): WordSearchGrid {
        val gridCols = maxOf(cols, target.length) // the target must always fit horizontally
        val gridRows = rows

        val decoys = pool
            .filter { !it.equals(target, ignoreCase = true) }
            .filter { it.length <= maxOf(gridRows, gridCols) }
            .shuffled(random)
            .take(decoyCount)

        val words = (listOf(target) + decoys).map { it.uppercase() }

        val grid = Array(gridRows) { CharArray(gridCols) { ' ' } }
        val placements = mutableListOf<PlacedWord>()

        for (word in words) {
            placeWord(word, grid, gridRows, gridCols, random)?.let { placements.add(it) }
        }

        for (r in 0 until gridRows) {
            for (c in 0 until gridCols) {
                if (grid[r][c] == ' ') {
                    grid[r][c] = ('A' + random.nextInt(26))
                }
            }
        }

        return WordSearchGrid(gridRows, gridCols, grid, placements)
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

    private fun fits(direction: Pair<Int, Int>, length: Int, rows: Int, cols: Int): Boolean {
        val (dr, dc) = direction
        return (dr == 0 || length <= rows) && (dc == 0 || length <= cols)
    }

    private fun placeWord(
        word: String,
        grid: Array<CharArray>,
        rows: Int,
        cols: Int,
        random: Random,
        maxAttempts: Int = 200
    ): PlacedWord? {
        val usable = directions.filter { fits(it, word.length, rows, cols) }
        if (usable.isEmpty()) return null

        repeat(maxAttempts) {
            val (dr, dc) = usable.random(random)
            val reversed = random.nextBoolean()
            val letters = if (reversed) word.reversed() else word

            val (minRow, maxRow) = startBounds(dr, letters.length, rows)
            val (minCol, maxCol) = startBounds(dc, letters.length, cols)

            if (maxRow <= minRow || maxCol <= minCol) return@repeat

            val startRow = minRow + random.nextInt(maxRow - minRow)
            val startCol = minCol + random.nextInt(maxCol - minCol)

            val cells = (0 until letters.length).map { i ->
                startRow + dr * i to startCol + dc * i
            }

            val fitsHere = cells.withIndex().all { (i, cell) ->
                val (r, c) = cell
                grid[r][c] == ' ' || grid[r][c] == letters[i]
            }
            if (!fitsHere) return@repeat

            cells.forEachIndexed { i, (r, c) -> grid[r][c] = letters[i] }

            val orderedCells = if (reversed) cells.reversed() else cells
            return PlacedWord(word, orderedCells)
        }
        return null
    }
}
