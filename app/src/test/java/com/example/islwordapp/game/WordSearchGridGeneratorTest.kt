package com.example.islwordapp.game

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.random.Random

class WordSearchGridGeneratorTest {

    private val labels = listOf(
        "Absent", "Approve", "Red", "Green", "Today", "Yesterday", "Brain", "Heart",
        "Book", "Pen", "Chair", "Sofa", "Computer", "Laptop", "Cat", "Dog",
        "Game", "Sports", "Tomato", "Onion"
    )

    @Test
    fun targetIsAlwaysPlacedAndSpelledCorrectly() {
        for (seed in 0 until 500) {
            val random = Random(seed)
            for (target in labels) {
                val grid = WordSearchGridGenerator.generate(target, labels, random = random)
                val placement = grid.placements.firstOrNull { it.word == target.uppercase() }
                assertNotNull("seed=$seed target=$target not placed", placement)

                val spelled = placement!!.cells.map { (r, c) -> grid.letters[r][c] }.joinToString("")
                assertEquals(target.uppercase(), spelled)
            }
        }
    }

    @Test
    fun placedCellsFormAStraightAdjacentLine() {
        for (seed in 0 until 200) {
            val grid = WordSearchGridGenerator.generate("Yesterday", labels, random = Random(seed))
            for (p in grid.placements) {
                val steps = p.cells.zipWithNext { a, b -> (b.first - a.first) to (b.second - a.second) }
                assertTrue("${p.word} changes direction", steps.distinct().size == 1)
                val (dr, dc) = steps.first()
                assertTrue(abs(dr) <= 1 && abs(dc) <= 1 && (dr != 0 || dc != 0))
            }
        }
    }

    @Test
    fun gridIsRectangularFullyFilledAndFitsTheTarget() {
        val grid = WordSearchGridGenerator.generate("Computer", labels, rows = 7, cols = 12, random = Random(1))
        assertEquals(7, grid.rows)
        assertEquals(12, grid.cols)
        assertEquals(grid.rows, grid.letters.size)
        assertTrue(grid.letters.all { row -> row.size == grid.cols && row.all { it in 'A'..'Z' } })
    }

    @Test
    fun gridWidensWhenTargetIsLongerThanColumns() {
        val grid = WordSearchGridGenerator.generate("Yesterday", labels, rows = 5, cols = 6, random = Random(3))
        assertEquals(9, grid.cols)
        assertNotNull(grid.placements.firstOrNull { it.word == "YESTERDAY" })
    }

    @Test
    fun placementsStayInsideTheGrid() {
        for (seed in 0 until 200) {
            val grid = WordSearchGridGenerator.generate("Yesterday", labels, decoyCount = 4, random = Random(seed))
            for (p in grid.placements) for ((r, c) in p.cells) {
                assertTrue(r in 0 until grid.rows && c in 0 until grid.cols)
            }
        }
    }

    @Test
    fun decoysNeverRepeatTheTarget() {
        for (seed in 0 until 100) {
            val grid = WordSearchGridGenerator.generate("Cat", labels, random = Random(seed))
            assertEquals(1, grid.placements.count { it.word == "CAT" })
        }
    }
}
