package pl.hejtownik.android.memorial

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

class MemorialTextListTest {

    private val base = listOf("a", "b", "c")

    private fun ok(edit: MemorialEdit) = assertIs<MemorialEdit.Done>(edit).texts
    private fun refused(edit: MemorialEdit) = assertIs<MemorialEdit.Refused>(edit).reason

    @Test
    fun aTextIsOneTrimmedLine() {
        assertEquals("a b c", cleanMemorialText("  a \n b\t c  "))
        assertNull(cleanMemorialText("   \n "))
    }

    @Test
    fun aLongTextIsCutAtTheCapWithoutBreakingACharacter() {
        val cut = cleanMemorialText("x".repeat(MEMORIAL_TEXT_MAX_LENGTH + 30))
        assertEquals(MEMORIAL_TEXT_MAX_LENGTH, cut?.length)
        val emoji = "👻".repeat(MEMORIAL_TEXT_MAX_LENGTH)
        val result = checkNotNull(cleanMemorialText(emoji))
        assert(!result.last().isHighSurrogate()) { "cut inside a surrogate pair" }
        assert(result.length <= MEMORIAL_TEXT_MAX_LENGTH)
    }

    @Test
    fun addingAppendsTheCleanedText() {
        assertEquals(base + "d e", ok(base.withAdded("  d\ne ")))
    }

    @Test
    fun addingNothingOrADuplicateIsRefused() {
        assertEquals(MemorialRefusal.Empty, refused(base.withAdded("  ")))
        assertEquals(MemorialRefusal.Duplicate, refused(base.withAdded("b")))
    }

    @Test
    fun theListHoldsAtMostFiftyTexts() {
        val full = List(MEMORIAL_MAX_TEXTS) { "t$it" }
        assertEquals(50, MEMORIAL_MAX_TEXTS)
        assertEquals(MemorialRefusal.TooMany, refused(full.withAdded("one more")))
        val almost = full.dropLast(1)
        assertEquals(full, ok(almost.withAdded("t49")))
    }

    @Test
    fun editingReplacesInPlaceAndIdenticalTextIsNoChange() {
        assertEquals(listOf("a", "B!", "c"), ok(base.withEdited(1, " B! ")))
        assertEquals(base, ok(base.withEdited(1, "b")), "saving it unchanged is fine")
        assertEquals(MemorialRefusal.Duplicate, refused(base.withEdited(1, "c")))
        assertEquals(MemorialRefusal.Empty, refused(base.withEdited(1, " ")))
    }

    @Test
    fun editingOrDeletingAnIndexThatIsNotThereChangesNothing() {
        assertEquals(base, ok(base.withEdited(7, "x")))
        assertEquals(base, base.withoutIndex(-1))
        assertEquals(base, base.withoutIndex(3))
    }

    @Test
    fun deletingRemovesJustThatTextAndTheListMayBecomeEmpty() {
        assertEquals(listOf("a", "c"), base.withoutIndex(1))
        assertEquals(emptyList(), listOf("a").withoutIndex(0))
    }

    @Test
    fun storingAndReadingGivesTheListBack() {
        val list = listOf("wpisujecie miasta...", "[*]", "z ąęłó")
        assertEquals(list, decodeMemorialTexts(encodeMemorialTexts(list)))
        assertEquals(emptyList(), decodeMemorialTexts(encodeMemorialTexts(emptyList())))
        assertNull(decodeMemorialTexts(null), "nothing stored means the defaults")
    }

    @Test
    fun aDamagedOrOversizedStoredValueIsCleanedAndCapped() {
        val raw = (List(80) { "t$it" } + listOf("", "  ", "t1")).joinToString("\n")
        val read = checkNotNull(decodeMemorialTexts(raw))
        assertEquals(MEMORIAL_MAX_TEXTS, read.size)
        assertEquals(read.toSet().size, read.size, "no duplicates")
    }
}
