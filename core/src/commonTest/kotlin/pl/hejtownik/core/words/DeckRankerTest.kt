package pl.hejtownik.core.words

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DeckRankerTest {

    private fun match(id: String, score: Double, vararg top: String) = WordMatch(id, score, MatchLevel.Good, emptyList(), top.toList())

    @Test
    fun theBestScoreComesFirstWhenNothingRepeats() {
        val a = match("a", 0.5, "x", "y", "z")
        val b = match("b", 0.3, "p", "q", "r")
        val c = match("c", 0.4, "m", "n", "o")
        assertEquals(listOf("a", "c", "b"), DeckRanker.order(listOf(b, a, c), emptyList()).map { it.id })
        assertNull(DeckRanker.next(emptyList(), emptyList(), 0))
    }

    @Test
    fun aCardThatRepeatsTheLastCardsWordsIsPushedBack() {
        val served = match("served", 0.9, "x", "y", "z")
        val twin = match("twin", 0.50, "x", "y", "z")
        val other = match("other", 0.45, "p", "q", "r")
        assertEquals("other", DeckRanker.next(listOf(twin, other), listOf(served), 1)?.id)
        assertEquals("twin", DeckRanker.next(listOf(twin, other), emptyList(), 0)?.id)
    }

    @Test
    fun everySixthCardIsTheBestOfTheLeastSimilarThird() {
        val cards = (1..9).map { match("c$it", it / 10.0, "w$it") }
        val order = DeckRanker.order(cards, emptyList()).map { it.id }
        assertEquals("c9", order[0])
        assertTrue(order[5] in setOf("c1", "c2", "c3"), order.toString())
    }

    @Test
    fun theCardOnScreenStaysFirst() {
        val a = match("a", 0.9, "x")
        val b = match("b", 0.1, "y")
        assertEquals(listOf("b", "a"), DeckRanker.order(listOf(a, b), emptyList(), pinned = "b").map { it.id })
        assertEquals(listOf("a"), DeckRanker.order(listOf(a), emptyList(), pinned = "gone").map { it.id })
    }

    @Test
    fun theOrderIsDeterministic() {
        val cards = (1..20).map { match("c$it", (it * 37 % 20) / 20.0, "w${it % 4}", "v${it % 3}") }
        assertEquals(DeckRanker.order(cards, emptyList()).map { it.id }, DeckRanker.order(cards.reversed(), emptyList()).map { it.id })
    }
}
