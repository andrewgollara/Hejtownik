package pl.hejtownik.android.mute

import kotlin.test.Test
import kotlin.test.assertEquals

class MuteEntriesTest {

    @Test
    fun aWordIsKeptAsTypedWithTrimmedAndCollapsedBlanks() {
        assertEquals(MuteAdd.Added("Szybki kot"), MuteEntries.add(emptyList(), "  Szybki \n  kot  "))
    }

    @Test
    fun aTagKeepsOneHashAndNoBlanks() {
        assertEquals(MuteAdd.Added("#kawa"), MuteEntries.add(emptyList(), " ##kawa "))
        assertEquals(MuteAdd.Invalid, MuteEntries.add(emptyList(), "#dwa słowa"))
        assertEquals(MuteAdd.Invalid, MuteEntries.add(emptyList(), "#"))
    }

    @Test
    fun controlAndDirectionCharactersAreDropped() {
        assertEquals(MuteAdd.Added("kawa"), MuteEntries.add(emptyList(), "ka\u0000\u200Bw\u202Ea\u2066"))
    }

    @Test
    fun lengthIsTwoToFortyCharactersNotCountingTheHashOfATag() {
        assertEquals(MuteAdd.TooShort, MuteEntries.add(emptyList(), "a"))
        assertEquals(MuteAdd.TooShort, MuteEntries.add(emptyList(), "#a"))
        assertEquals(MuteAdd.TooShort, MuteEntries.add(emptyList(), "   "))
        assertEquals(MuteAdd.Added("ab"), MuteEntries.add(emptyList(), "ab"))
        assertEquals(MuteAdd.Added("a".repeat(40)), MuteEntries.add(emptyList(), "a".repeat(40)))
        assertEquals(MuteAdd.TooLong, MuteEntries.add(emptyList(), "a".repeat(41)))
        assertEquals(MuteAdd.Added("#" + "a".repeat(40)), MuteEntries.add(emptyList(), "#" + "a".repeat(40)))
        assertEquals(MuteAdd.TooLong, MuteEntries.add(emptyList(), "#" + "a".repeat(41)))
    }

    @Test
    fun anEntryNeedsALetterOrADigit() {
        assertEquals(MuteAdd.Invalid, MuteEntries.add(emptyList(), "!?!?"))
        assertEquals(MuteAdd.Added("c++"), MuteEntries.add(emptyList(), "c++"))
    }

    @Test
    fun theSameEntryInAnotherCaseOrWithoutPolishLettersIsADuplicate() {
        assertEquals(MuteAdd.Duplicate, MuteEntries.add(listOf("Żółć"), "zolc"))
        assertEquals(MuteAdd.Duplicate, MuteEntries.add(listOf("#Kawa"), "#KAWA"))
        assertEquals(MuteAdd.Added("kawa"), MuteEntries.add(listOf("#kawa"), "kawa"))
    }

    @Test
    fun theListHoldsAtMostOneHundredEntries() {
        val full = List(100) { "wpis$it" }
        assertEquals(MuteAdd.ListFull, MuteEntries.add(full, "jeszcze"))
        assertEquals(MuteAdd.Added("jeszcze"), MuteEntries.add(full.drop(1), "jeszcze"))
    }

    @Test
    fun theStoredTextIsReadBackCleanedAndLimited() {
        val stored = MuteEntries.encode(listOf("kawa", "#herbata"))
        assertEquals(listOf("kawa", "#herbata"), MuteEntries.decode(stored))
        assertEquals(listOf("kawa"), MuteEntries.decode("kawa\n\nKAWA\na\n" + "x".repeat(50)))
        assertEquals(emptyList(), MuteEntries.decode(null))
        assertEquals(100, MuteEntries.decode((1..150).joinToString("\n") { "wpis$it" }).size)
    }
}
