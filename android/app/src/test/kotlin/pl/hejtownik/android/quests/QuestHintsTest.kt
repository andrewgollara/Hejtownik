package pl.hejtownik.android.quests

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

class QuestHintsTest {
    @Test
    fun aGiveQuestIsRecognisedByItsTextOnlyAsAHint() {
        assertTrue(QuestHints.isGiveQuest(userQuest(name = "Rozdaj 50 piorunów", description = "")))
        assertTrue(QuestHints.isGiveQuest(userQuest(name = "Zapiorunuj 30 wpisów", description = "")))
        assertTrue(QuestHints.isGiveQuest(userQuest(name = "Wyzwanie", description = "Rozdaj 10 piorunów")))
        assertFalse(QuestHints.isGiveQuest(userQuest(name = "Zdobądź 50 piorunów", description = "Zdobądź 50 piorunów.")))
        assertFalse(QuestHints.isGiveQuest(userQuest(name = "Zapiorunuj 50 komentarzy", description = "")), "comments are not in the posts list")
        assertFalse(QuestHints.isGiveQuest(userQuest(name = "", description = "")))
    }

    @Test
    fun aSpanRoundsUpToTheMinute() {
        assertEquals(QuestSpan(0, 1), QuestSpan.of(1.seconds))
        assertEquals(QuestSpan(1, 1), QuestSpan.of(61.minutes))
        assertEquals(QuestSpan(23, 59), QuestSpan.of((23 * 60 + 59).minutes))
        assertTrue(QuestSpan.of(0.seconds).lessThanAMinute)
        assertTrue(QuestSpan.of((-5L).seconds).lessThanAMinute)
    }
}
