package pl.hejtownik.android.editor

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.ui.text.TextRange
import pl.hejtownik.core.markup.CompletionKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CompletionEditorTest {

    private fun editor(text: String, caret: Int = text.length) =
        MarkupEditorState(TextFieldState(text, TextRange(caret)), nowMillis = { 0L })

    @Test
    fun aPickReplacesTheWordPutsTheCaretAfterTheSpaceAndCanBeUndone() {
        val editor = editor("Hej @al i tak", caret = 7)
        assertTrue(editor.complete(CompletionKind.Mention, "Alicja"))
        assertEquals("Hej @Alicja i tak", editor.textState.text.toString())
        assertEquals(TextRange(12), editor.textState.selection)
        editor.undo()
        assertEquals("Hej @al i tak", editor.textState.text.toString())
    }

    @Test
    fun aPickOfTheOtherKindOrOutsideAWordChangesNothing() {
        val editor = editor("Hej @al")
        assertFalse(editor.complete(CompletionKind.Tag, "kot"))
        assertEquals("Hej @al", editor.textState.text.toString())
        val plain = editor("Hej al")
        assertFalse(plain.complete(CompletionKind.Mention, "Alicja"))
    }

    @Test
    fun nothingIsCompletedWhileARangeIsSelected() {
        val editor = MarkupEditorState(TextFieldState("Hej @al", TextRange(4, 7)), nowMillis = { 0L })
        assertFalse(editor.complete(CompletionKind.Mention, "Alicja"))
    }
}

class KnownPeopleTest {

    @Test
    fun peopleStartingWithTheQueryComeBeforeThoseContainingItAndTheLatestSeenFirst() {
        val known = KnownPeople()
        known.note(KnownPerson("Marian"))
        known.note(KnownPerson("Alan"))
        known.note(KnownPerson("alicja"))
        assertEquals(listOf("alicja", "Alan"), known.matching("AL", 10).map { it.name })
        assertEquals(listOf("Alan", "Marian"), known.matching("an", 10).map { it.name }, "contained, latest first")
        known.note(KnownPerson("Anna"))
        assertEquals(listOf("Anna", "Alan", "Marian"), known.matching("an", 10).map { it.name }, "the start of the name wins")
    }

    @Test
    fun aBlankQueryMatchesNothingAndTheOldestAreDroppedPastTheCapacity() {
        val known = KnownPeople(capacity = 2)
        known.note(KnownPerson("a1"))
        known.note(KnownPerson("a2"))
        known.note(KnownPerson("a3"))
        assertEquals(emptyList(), known.matching("", 5))
        assertEquals(listOf("a3", "a2"), known.matching("a", 5).map { it.name })
    }

    @Test
    fun seeingSomeoneAgainMovesThemUpAndKeepsOneEntry() {
        val known = KnownPeople()
        known.note(KnownPerson("Ala", rank = "Lider"))
        known.note(KnownPerson("Ola"))
        known.note(KnownPerson("ala", rank = "Tytan"))
        assertEquals(listOf("ala" to "Tytan", "Ola" to null), known.matching("la", 5).map { it.name to it.rank })
    }
}
