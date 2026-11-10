package com.example.islwordapp.game

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import kotlin.random.Random

class ShuffleBagTest {

    @Test
    fun servesEveryItemOncePerRound() {
        val items = (1..20).toList()
        val bag = ShuffleBag(items, Random(7))
        repeat(5) {
            val round = List(20) { bag.next() }
            assertEquals(items.toSet(), round.toSet())
        }
    }

    @Test
    fun neverRepeatsBackToBackAcrossRounds() {
        for (seed in 0 until 300) {
            val bag = ShuffleBag(listOf("a", "b", "c"), Random(seed))
            var previous = bag.next()
            repeat(30) {
                val next = bag.next()
                assertNotEquals("seed=$seed", previous, next)
                previous = next
            }
        }
    }

    @Test
    fun singleItemBagKeepsServingIt() {
        val bag = ShuffleBag(listOf("only"))
        repeat(3) { assertEquals("only", bag.next()) }
    }

    @Test(expected = IllegalArgumentException::class)
    fun emptyBagIsRejected() {
        ShuffleBag(emptyList<String>())
    }
}
