package pl.hejtownik.core.automation

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import pl.hejtownik.core.model.Quest
import pl.hejtownik.core.model.UserQuest

class AutomationRulesTest {

    private fun quest(name: String, description: String = "") = UserQuest(quest = Quest(name = name, description = description, threshold = 10))

    @Test
    fun giveQuestsAreRecognisedByTheirVerbsOnly() {
        for (name in listOf("Rozdaj 50 piorunów", "Zapiorunuj 30 wpisów", "rozdaj 10 piorunów")) {
            assertEquals(QuestTask.GivePioruny, QuestTask.of(quest(name)), name)
        }
    }

    @Test
    fun receivingAndCommentLikingQuestsAreNotGiveQuests() {
        for (name in listOf("Zdobądź 30 piorunów", "Zdobądź 50 piorunów za komentarze", "Zapiorunuj 50 komentarzy", "Rozdaj 20 piorunów pod komentarzami")) {
            assertEquals(QuestTask.Other, QuestTask.of(quest(name)), name)
        }
    }

    @Test
    fun writingCommentsIsRecognisedByAWritingVerbAndTheWordComment() {
        for (name in listOf("Skomentuj 5 wpisów", "Napisz 10 komentarzy", "Dodaj 3 komentarze", "Komentuj 5 wpisów")) {
            assertEquals(QuestTask.WriteComments, QuestTask.of(quest(name)), name)
        }
    }

    @Test
    fun postQuestsAndUnknownOnesAreNotAutomated() {
        for (name in listOf("Opublikuj 1 wpis", "Napisz wpis", "", "Coś nowego")) {
            assertEquals(QuestTask.Other, QuestTask.of(quest(name)), name)
        }
    }

    @Test
    fun theDescriptionCountsToo() {
        assertEquals(QuestTask.GivePioruny, QuestTask.of(quest("Wyzwanie dnia", "Rozdaj 5 piorunów")))
    }

    @Test
    fun theListIsParsedOneTextPerLineAndCleaned() {
        val parsed = AutomationComments.parse("  Dobre  \n\nCiekawe\u0000 wpis\r\nDobre\n‮ukryte\n${"x".repeat(500)}")
        assertEquals(listOf("Dobre", "Ciekawe wpis", "ukryte", "x".repeat(QuestAutomationLimits.MAX_COMMENT_LENGTH)), parsed)
    }

    @Test
    fun theListIsCappedInSize() {
        val parsed = AutomationComments.parse((1..100).joinToString("\n") { "tekst $it" })
        assertEquals(QuestAutomationLimits.MAX_COMMENTS, parsed.size)
    }

    @Test
    fun theListIsShownBackAsText() {
        assertEquals("a\nb", AutomationComments.toText(listOf("a", "b")))
        assertEquals(listOf("a", "b"), AutomationComments.parse(AutomationComments.toText(listOf("a", "b"))))
    }

    @Test
    fun pickNeverReturnsTheLastAndIsNullWhenNothingElseIsLeft() {
        val random = Random(1)
        repeat(50) { assertTrue(AutomationComments.pick(listOf("a", "b", "c"), last = "b", random = random) != "b") }
        assertNull(AutomationComments.pick(listOf("a"), last = "a", random = random))
        assertNull(AutomationComments.pick(emptyList(), last = null, random = random))
        assertEquals("a", AutomationComments.pick(listOf("a"), last = null, random = random))
    }

    @Test
    fun stateRoundTripsThroughItsTextAndADamagedTextIsMarkedDamaged() {
        val state = AutomationState(account = "k", actions = listOf(kotlin.time.Instant.fromEpochMilliseconds(1_800_000_000_000)), recentSlugs = listOf("x"), lastComment = "Dobre")
        assertEquals(state, AutomationStateCodec.decode(AutomationStateCodec.encode(state)))
        assertEquals(AutomationState(damaged = true), AutomationStateCodec.decode("{not json"))
        assertEquals(AutomationState(damaged = true), AutomationStateCodec.decode("x".repeat(70_000)), "an oversized text is damaged too")
        assertEquals(AutomationState(), AutomationStateCodec.decode(null))
    }
}
