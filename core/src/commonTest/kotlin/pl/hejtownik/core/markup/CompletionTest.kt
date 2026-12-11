package pl.hejtownik.core.markup

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull

private fun wordAt(spec: String): CompletionWord? {
    val caret = spec.indexOf('¦')
    return Completion.at(spec.replace("¦", ""), caret)
}

private fun shown(spec: String): String? = wordAt(spec)?.let { "${it.kind}:${it.query}:${it.start}-${it.end}" }

class CompletionTest {

    @Test
    fun aMentionAtTheCaretIsFoundWithItsQueryAndRange() {
        assertEquals("Mention:ala:4-8", shown("Hej @ala¦"))
        assertEquals("Mention::0-1", shown("@¦"))
        assertEquals("Mention:al:0-4", shown("@al¦a"), "the rest of the word is part of the range")
        assertEquals("Mention:ala:0-4", shown("@ala¦ i ktos"))
        assertEquals("Mention:jan.kowalski-2:0-15", shown("@jan.kowalski-2¦"))
    }

    @Test
    fun aTagAtTheCaretIsFound() {
        assertEquals("Tag:kot:0-4", shown("#kot¦"))
        assertEquals("Tag:ko:6-10", shown("Lubie #ko¦t"))
        assertEquals("Tag::0-1", shown("#¦"))
        assertEquals("Tag:kot_2:0-6", shown("#kot_2¦"))
    }

    @Test
    fun polishLettersAndDigitsAreWordCharacters() {
        assertEquals("Tag:żółć:7-12", shown("Mam to #żółć¦"))
        assertEquals("Mention:gęś:0-4", shown("@gęś¦"))
        assertEquals("Tag:2024:0-5", shown("#2024¦"))
    }

    @Test
    fun theTriggerNeedsALineStartABlankOrAnOpeningMarkBeforeIt() {
        assertEquals("Mention:ala:2-6", shown("a\n@ala¦"))
        assertEquals("Tag:kot:2-6", shown("a\n#kot¦"))
        assertEquals("Tag:kot:2-6", shown("a\t#kot¦"))
        assertEquals("Tag:kot:2-6", shown("a #kot¦"))
        assertEquals("Tag:kot:2-6", shown("a\u00A0#kot¦"))
        assertEquals("Mention:ala:1-5", shown("(@ala¦"))
        assertEquals("Mention:ala:1-5", shown("*@ala¦"))
        assertEquals("Tag:kot:1-5", shown("„#kot¦"))
        assertEquals("Mention:ala:2-6", shown("> @ala¦"))
        assertEquals("Tag:kot:2-6", shown("- #kot¦"))
    }

    @Test
    fun emojiAreHandledByTheirTextPosition() {
        assertEquals("Mention:ala:3-7", shown("😀 @ala¦"))
        assertEquals("Tag:kot:3-7", shown("😀 #kot¦"))
        assertNull(wordAt("😀@ala¦"), "a symbol right before the @ is not a boundary")
        assertNull(wordAt("@ala😀¦"), "an emoji is not part of the word")
        assertEquals("Mention:ala:0-4", shown("@ala¦😀"))
    }

    @Test
    fun anAddressOrTextInsideAWordNeverTriggers() {
        assertNull(wordAt("a@b.pl¦"))
        assertNull(wordAt("a@b¦"))
        assertNull(wordAt("pisz na jan@example.com¦"))
        assertNull(wordAt("x#kot¦"))
        assertNull(wordAt("https://example.com/#frag¦"))
        assertNull(wordAt("https://example.com/@ala¦"))
        assertNull(wordAt("@@ala¦"))
        assertNull(wordAt("##kot¦"))
        assertNull(wordAt("a1@ala¦"))
    }

    @Test
    fun aHeadingAndAFinishedWordAreNotCompleted() {
        assertNull(wordAt("# Naglowek¦"))
        assertNull(wordAt("# ¦"))
        assertNull(wordAt("Hej ¦"))
        assertNull(wordAt("Hej ala¦"))
        assertNull(wordAt("@ala ¦"))
        assertNull(wordAt("#kot-x¦"))
        assertNull(wordAt("#ko.t¦"))
        assertNull(wordAt(""))
    }

    @Test
    fun theCaretMustBeInsideTheText() {
        assertNull(Completion.at("@ala", -1))
        assertNull(Completion.at("@ala", 5))
        assertNotNull(Completion.at("@ala", 4))
        assertNotNull(Completion.at("@ala", 1))
    }

    @Test
    fun aFullStopOrDashEndingTheWordIsNotPartOfIt() {
        assertEquals("Mention:an:4-7", shown("Hej @an¦. Dalej"))
        assertEquals("Mention:an:4-7", shown("Hej @an¦-"))
        assertEquals("Mention:jan.k:0-6", shown("@jan.k¦."))
        assertNull(wordAt("Hej @an.¦ Dalej"), "the caret is after the sentence's full stop")
        assertNull(wordAt("@ala-¦"))
    }

    @Test
    fun anOpeningBracketIsNoBoundaryBecauseLinkTextIsLiteral() {
        assertNull(wordAt("[@ala¦"))
        assertNull(wordAt("[#kot¦"))
    }

    @Test
    fun inlineCodeIsLiteral() {
        assertNull(wordAt("`@ala¦`"))
        assertNull(wordAt("`x @ala¦` dalej"))
        assertNull(wordAt("`x #kot¦"), "an unclosed span is still code being written")
        assertNull(wordAt("``a ` @ala¦ b`` dalej"))
        assertEquals("Mention:ala:4-8", shown("`a` @ala¦"))
        assertEquals("Tag:kot:4-8", shown("`a` #kot¦ `b`"))
        assertEquals("Mention:ala:11-15", shown("`a`\n`b @x` @ala¦"))
    }

    @Test
    fun fencedBlocksAreLiteral() {
        assertNull(wordAt("```\n@ala¦\n```"))
        assertNull(wordAt("```kotlin\nfun x() = 1\n #kot¦"))
        assertNull(wordAt("~~~\n#kot¦\n~~~"))
        assertEquals("Mention:ala:13-17", shown("```\ncode\n```\n@ala¦"))
        assertEquals("Tag:kot:0-4", shown("#kot¦\n```\ncode\n```"))
    }

    @Test
    fun linkTextAndAddressAreLiteral() {
        assertNull(wordAt("[kliknij @ala¦](http://example.com)"))
        assertNull(wordAt("[a](http://example.com/#kot¦)"))
        assertNull(wordAt("[@ala¦](/uzytkownik/ala)"))
        assertNull(wordAt("[kliknij @ala¦"), "link text still being written")
        assertNull(wordAt("[a](http://example.com #kot¦"))
        assertEquals("Mention:ala:12-16", shown("[a](x.pl/b) @ala¦"))
        assertEquals("Mention:ala:4-8", shown("[x] @ala¦"))
    }

    @Test
    fun theTriggerNearestTheCaretWins() {
        assertEquals("Tag:kot:7-11", shown("@ala i #kot¦"))
        assertEquals("Mention:ala:0-4", shown("@ala¦ i #kot"))
        assertEquals("Mention:bo:5-8", shown("#kot @bo¦"))
        assertEquals("Tag:b:3-5", shown("#a #b¦ #c"))
    }

    @Test
    fun insertionUsesThePlainFormWithATrailingSpace() {
        assertEquals("@Ala ", Completion.insertion(CompletionKind.Mention, "Ala"))
        assertEquals("#kot ", Completion.insertion(CompletionKind.Tag, "kot"))
        assertNull(Completion.insertion(CompletionKind.Tag, "ko t"))
        assertNull(Completion.insertion(CompletionKind.Mention, ""))
        assertNull(Completion.insertion(CompletionKind.Tag, "ko-t"))
        assertEquals("@Jan.K-2 ", Completion.insertion(CompletionKind.Mention, "Jan.K-2"))
        assertEquals("#żółć ", Completion.insertion(CompletionKind.Tag, "żółć"))
    }

    @Test
    fun applyingAPickReplacesTheWordAndPutsTheCaretAfterTheSpace() {
        fun apply(spec: String, kind: CompletionKind, value: String): String {
            val word = wordAt(spec)!!
            val edit = Completion.apply(spec.replace("¦", ""), word, value)
            return edit.text.substring(0, edit.start) + "¦" + edit.text.substring(edit.end)
        }
        assertEquals("Hej @Alicja ¦", apply("Hej @al¦", CompletionKind.Mention, "Alicja"))
        assertEquals("Hej @Alicja ¦i tak", apply("Hej @al¦ i tak", CompletionKind.Mention, "Alicja"), "an existing space is reused")
        assertEquals("Hej @Alicja ¦ala", apply("Hej @al¦a ala", CompletionKind.Mention, "Alicja"))
        assertEquals("#kot ¦", apply("#ko¦", CompletionKind.Tag, "kot"))
        assertEquals("a #kot ¦\nb", apply("a #k¦\nb", CompletionKind.Tag, "kot"))
        assertEquals("😀 @Ala ¦", apply("😀 @a¦", CompletionKind.Mention, "Ala"))
        assertEquals("@ala ¦", apply("@al¦ai", CompletionKind.Mention, "ala"))
    }

    @Test
    fun aPickBeforePunctuationKeepsTheMarkAndAddsNoSpace() {
        fun apply(spec: String, value: String): String {
            val word = wordAt(spec)!!
            val edit = Completion.apply(spec.replace("¦", ""), word, value)
            return edit.text.substring(0, edit.start) + "¦" + edit.text.substring(edit.end)
        }
        assertEquals("Hej @Anna¦. Dalej", apply("Hej @an¦. Dalej", "Anna"))
        assertEquals("Hej (#kot¦)", apply("Hej (#ko¦)", "kot"))
        assertEquals("Hej @Anna ¦Dalej", apply("Hej @an¦ Dalej", "Anna"))
    }

    @Test
    fun aPickThatIsNotAPlainWordChangesNothing() {
        val word = wordAt("Hej @al¦")!!
        val edit = Completion.apply("Hej @al", word, "a b")
        assertFalse(edit.changed)
        assertEquals("Hej @al", edit.text)
    }

    @Test
    fun aStaleWordChangesNothing() {
        val word = wordAt("Hej @al¦")!!
        val edit = Completion.apply("Hej", word, "Alicja")
        assertFalse(edit.changed)
    }
}
