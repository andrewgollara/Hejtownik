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
    fun theRealQuestNamesOfTheOwnersHistoryAreClassifiedOnTwoAxes() {
        data class Row(val name: String, val axis: QuestAxis, val target: QuestTarget, val task: QuestTask)
        val table = listOf(
            Row("Zapiorunuj 30 komentarzy", QuestAxis.Give, QuestTarget.Comments, QuestTask.GivePiorunyToComments),
            Row("Zapiorunuj 30 wpisów", QuestAxis.Give, QuestTarget.Posts, QuestTask.GivePioruny),
            Row("Rozdaj 30 piorunów", QuestAxis.Give, QuestTarget.Unspecified, QuestTask.GivePioruny),
            Row("Zdobądź 20 piorunów", QuestAxis.Earn, QuestTarget.Unspecified, QuestTask.Other),
            Row("Zdobądź 50 piorunów za wpisy", QuestAxis.Earn, QuestTarget.Posts, QuestTask.Other),
            Row("Zdobądź 20 piorunów za komentarze", QuestAxis.Earn, QuestTarget.Comments, QuestTask.Other),
            Row("Otrzymaj 10 piorunów za komentarze", QuestAxis.Earn, QuestTarget.Comments, QuestTask.Other),
            Row("Skomentuj 5 wpisów", QuestAxis.Write, QuestTarget.Posts, QuestTask.WriteComments),
            Row("Napisz 10 komentarzy", QuestAxis.Write, QuestTarget.Comments, QuestTask.WriteComments),
            Row("Rozdaj 20 piorunów pod komentarzami", QuestAxis.Give, QuestTarget.Comments, QuestTask.GivePiorunyToComments),
            Row("Zapiorunuj 30 wpisów i komentarzy", QuestAxis.Give, QuestTarget.Mixed, QuestTask.Other),
            Row("Coś nowego", QuestAxis.Unknown, QuestTarget.Unspecified, QuestTask.Other),
        )
        for (row in table) {
            val wording = QuestWordings.read(quest(row.name))
            assertEquals(row.axis, wording.axis, row.name)
            assertEquals(row.target, wording.target, row.name)
            assertEquals(row.task, wording.task, row.name)
            assertEquals(row.task, QuestTask.of(quest(row.name)), row.name)
        }
    }

    @Test
    fun earningQuestsAreNeverGiveQuestsWhateverTheyMention() {
        for (name in listOf("Zdobądź 30 piorunów", "Zdobądź 50 piorunów za komentarze", "Zbierz 10 piorunów, rozdaj 5")) {
            assertEquals(QuestTask.Other, QuestTask.of(quest(name)), name)
            assertEquals(QuestAxis.Earn, QuestWordings.read(quest(name)).axis, name)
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
