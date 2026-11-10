package com.example.islwordapp.learn

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class CurriculumTest {

    private val labels = listOf(
        "Absent", "Approve", "Red", "Green", "Today", "Yesterday", "Brain", "Heart",
        "Book", "Pen", "Chair", "Sofa", "Computer", "Laptop", "Cat", "Dog",
        "Game", "Sports", "Tomato", "Onion"
    )

    /** The real shipped asset, so a broken edit to it fails the build. */
    private val curriculum: Curriculum by lazy {
        val file = listOf("src/main/assets/curriculum.json", "app/src/main/assets/curriculum.json")
            .map(::File).first { it.exists() }
        Curriculum.parse(file.readText(), labels)
    }

    @Test
    fun shippedAssetHasTenPairsAndThreeLevels() {
        assertEquals(10, curriculum.pairs.size)
        assertEquals(listOf(1, 2, 3), curriculum.levels.map { it.number })
        assertEquals(10, curriculum.levels[0].words.size)
        assertEquals(10, curriculum.levels[1].words.size)
        assertTrue(curriculum.levels[2].pairDrill)
    }

    @Test
    fun everyLabelIsCoveredExactlyOnceAcrossTheFirstTwoLevels() {
        val l1 = curriculum.levels[0].words
        val l2 = curriculum.levels[1].words
        assertEquals(labels.toSet(), (l1 + l2).toSet())
        assertTrue(l1.intersect(l2.toSet()).isEmpty())
    }

    @Test
    fun partnerLookupWorksBothWays() {
        assertEquals("Yesterday", curriculum.partnerOf("Today"))
        assertEquals("Today", curriculum.partnerOf("yesterday"))
        assertNull(curriculum.partnerOf("Unknown"))
    }

    @Test
    fun onlyLevelOneIsUnlockedAtStart() {
        val unlocked = curriculum.unlockedLevels(emptySet())
        assertEquals(listOf(1), unlocked.map { it.number })
    }

    @Test
    fun levelTwoUnlocksAfterFiveLevelOneWordsMastered() {
        val l1 = curriculum.levels[0].words
        assertFalse(curriculum.isUnlocked(curriculum.levels[1], l1.take(4).toSet()))
        assertTrue(curriculum.isUnlocked(curriculum.levels[1], l1.take(5).toSet()))
    }

    @Test
    fun levelThreeNeedsLevelTwoProgressToo() {
        val l1 = curriculum.levels[0].words
        val l2 = curriculum.levels[1].words
        // Mastering L2 words alone is not enough while L2 itself is locked.
        assertFalse(curriculum.isUnlocked(curriculum.levels[2], l2.take(5).toSet()))
        assertTrue(curriculum.isUnlocked(curriculum.levels[2], (l1.take(5) + l2.take(5)).toSet()))
        assertEquals(3, curriculum.highestUnlocked((l1.take(5) + l2.take(5)).toSet()).number)
    }

    @Test
    fun pairDrillLevelContainsAllPairs() {
        assertEquals(10, curriculum.pairsIn(curriculum.levels[2]).size)
        assertTrue(curriculum.pairsIn(curriculum.levels[0]).isEmpty())
    }

    @Test
    fun unknownWordsAreDroppedAndCaseIsNormalized() {
        val json = """
            {"pairs": [["cat","DOG"], ["Cat","Unicorn"]],
             "levels": [{"number":1,"title":"T","words":["cat","Unicorn","dog"]}]}
        """.trimIndent()
        val c = Curriculum.parse(json, labels)
        assertEquals(listOf("Cat" to "Dog"), c.pairs)
        assertEquals(listOf("Cat", "Dog"), c.levels[0].words)
    }
}
