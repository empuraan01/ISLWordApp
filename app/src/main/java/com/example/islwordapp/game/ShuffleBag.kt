package com.example.islwordapp.game

import kotlin.random.Random

/**
 * Hands out items in random order without repeating any until every item
 * has been served, and never serves the same item twice in a row across
 * refills (when there's more than one item).
 */
class ShuffleBag<T>(items: List<T>, private val random: Random = Random.Default) {

    private val items = items.toList()
    private val queue = ArrayDeque<T>()
    private var last: T? = null

    init {
        require(this.items.isNotEmpty()) { "ShuffleBag needs at least one item" }
    }

    fun next(): T {
        if (queue.isEmpty()) refill()
        val item = queue.removeFirst()
        last = item
        return item
    }

    private fun refill() {
        val shuffled = items.shuffled(random).toMutableList()
        if (shuffled.size > 1 && shuffled.first() == last) {
            // Swap the would-be repeat to the end of the new round.
            val first = shuffled.removeAt(0)
            shuffled.add(first)
        }
        queue.addAll(shuffled)
    }
}
