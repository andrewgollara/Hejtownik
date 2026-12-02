package pl.hejtownik.designsystem.text

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CharacterBudgetTest {

    @Test
    fun theLengthIsTheTrimmedTextCountedInCharactersNotCodeUnits() {

        val smile = String(Character.toChars(0x1F600))
        assertEquals(3, CharacterBudget.of("  a${smile}b \n", max = 10).length)
    }

    @Test
    fun blankTextHasNoLength() {
        assertEquals(0, CharacterBudget.of("   \n  ", max = 10).length)
        assertEquals(0, CharacterBudget.of("", max = 10).length)
    }

    @Test
    fun whatIsLeftIsTheMaximumMinusTheLength() {
        val budget = CharacterBudget.of("abcd", max = 10)
        assertEquals(6, budget.remaining)
        assertFalse(budget.isOver)
    }

    @Test
    fun theExactMaximumIsStillAllowed() {
        val budget = CharacterBudget.of("a".repeat(4000), max = 4000)
        assertFalse(budget.isOver)
        assertEquals(0, budget.remaining)
    }

    @Test
    fun oneCharacterOverIsOver() {
        val budget = CharacterBudget.of("a".repeat(4001), max = 4000)
        assertTrue(budget.isOver)
        assertEquals(-1, budget.remaining)
    }

    @Test
    fun theCounterStaysOutOfTheWayUntilTheTextIsNearTheLimit() {
        assertFalse(CharacterBudget.of("a".repeat(100), max = 4000).showsCounter)
        assertFalse(CharacterBudget.of("a".repeat(3599), max = 4000).showsCounter)
        assertTrue(CharacterBudget.of("a".repeat(3600), max = 4000).showsCounter, "from 90 percent")
        assertTrue(CharacterBudget.of("a".repeat(4000), max = 4000).showsCounter)
        assertTrue(CharacterBudget.of("a".repeat(4500), max = 4000).showsCounter)
    }

    @Test
    fun aMaximumOfZeroOrLessIsRefused() {
        val failure = runCatching { CharacterBudget.of("a", max = 0) }.exceptionOrNull()
        assertTrue(failure is IllegalArgumentException)
    }
}
