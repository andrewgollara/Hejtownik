package pl.hejtownik.core.repo

import pl.hejtownik.core.model.TagRef
import kotlin.test.Test
import kotlin.test.assertEquals

class EditableTextTest {

    private fun roundTrip(stored: String): String = EditableText.of(stored).let { it.toStored(it.text) }

    @Test
    fun markdownTheAuthorWroteIsLeftByteForByte() {
        val samples = listOf(
            "Zobacz [artykuł](https://example.com/a?b=1&c=2) i [wpis](/wpis/jakis-slug).",
            "- jeden\n- dwa\n  - zagnieżdżony\n\n1. pierwszy\n2. drugi",
            "To jest **pogrubione**, _pochylone_ i ~skreślone~ oraz ||spoiler||.",
            "> cytat pierwszy\n> cytat drugi\n\nPo cytacie.",
            "Kod `inline` i blok:\n\n```kotlin\nval x = 1 // #nie_tag @nie_wzmianka\n```\n",
            "Linia z backslashem \\_ i znakami \\# oraz \\* w tekście",
            "Mail ala@example.com i adres https://example.com/#sekcja nie są wzmiankami",
        )
        for (stored in samples) {
            val editable = EditableText.of(stored)
            assertEquals(stored, editable.text, "the field shows the markdown untouched: $stored")
            assertEquals(stored, editable.toStored(editable.text), "saved unchanged it is the same: $stored")
        }
    }

    @Test
    fun aMentionAndAHashtagShowAsTheyWereTypedAndComeBackAsTheirOwnWrappers() {
        val stored = "Hej [@ala](/uzytkownik/ala), lubisz [\\#kotlin](https://www.hejto.pl/tag/kotlin) i [#android](/tag/android)?"
        val editable = EditableText.of(stored)
        assertEquals("Hej @ala, lubisz #kotlin i #android?", editable.text)
        assertEquals(stored, editable.toStored(editable.text), "each wrapper returns in the very form it had")
    }

    @Test
    fun editedTextKeepsTheWrappersOfWhatIsStillThereAndLeavesNewMentionsPlain() {
        val stored = "[@ala](/uzytkownik/ala) pisze o [#kot](/tag/kot) **ważne**"
        val editable = EditableText.of(stored)
        assertEquals(
            "[@ala](/uzytkownik/ala) pisze o [#kot](/tag/kot) i #pies oraz @jan **ważne**",
            editable.toStored("@ala pisze o #kot i #pies oraz @jan **ważne**"),
        )
        assertEquals("Bez nikogo", editable.toStored("Bez nikogo"), "a removed mention takes its wrapper with it")
    }

    @Test
    fun aNameRepeatedInTheTextReturnsInOrderAndAnExtraCopyReusesTheLastWrapper() {
        val stored = "[#kot](/tag/kot) i [\\#kot](https://www.hejto.pl/tag/kot)"
        val editable = EditableText.of(stored)
        assertEquals("#kot i #kot", editable.text)
        assertEquals(stored, editable.toStored(editable.text))
        assertEquals("[#kot](/tag/kot) i [\\#kot](https://www.hejto.pl/tag/kot) i [\\#kot](https://www.hejto.pl/tag/kot)", editable.toStored("#kot i #kot i #kot"))
    }

    @Test
    fun aHashtagInsideAWordOrAnAddressIsNotRewritten() {
        val editable = EditableText.of("[#kot](/tag/kot)")
        assertEquals("a#kot https://x.pl/#kot [#kot](/tag/kot)", editable.toStored("a#kot https://x.pl/#kot #kot"))
    }

    @Test
    fun aTextWithNoWrappersIsReturnedAsIs() {
        assertEquals("Samo #tag i @ktos", roundTrip("Samo #tag i @ktos"))
        assertEquals("zmieniony", EditableText.of("Samo #tag").toStored("zmieniony"))
    }

    @Test
    fun aTagThePostHasButTheTextDoesNotNameIsAppendedLikeTheWebClientDoes() {
        val tags = listOf(TagRef("kot"), TagRef("pies"), TagRef("Android"))
        assertEquals("Tekst o #kot", EditableText.withMissingTags("Tekst o #kot", listOf(TagRef("kot"), TagRef("KOT"))))
        assertEquals(
            "Tekst o #kot\n\n[#pies](/tag/pies) [#Android](/tag/Android)",
            EditableText.withMissingTags("Tekst o #kot", tags),
        )
        assertEquals("[#pies](/tag/pies) i #android\n\n[#kot](/tag/kot)", EditableText.withMissingTags("[#pies](/tag/pies) i #android", tags))
        assertEquals("x", EditableText.withMissingTags("x", emptyList()))
    }

    @Test
    fun namesWithUnderscoresAndDashesShowAsTypedAndRoundTripExactly() {
        val stored = "[@Rybka\\_z\\_mordom\\_jenota](/uzytkownik/Rybka_z_mordom_jenota) i [@\\_lead](/uzytkownik/_lead) " +
            "[@dbl\\_\\_x](/uzytkownik/dbl__x) [@a\\_1\\-b\\.c](/uzytkownik/a_1-b.c) [\\#kot\\_pies](https://www.hejto.pl/tag/kot_pies)"
        val editable = EditableText.of(stored)
        assertEquals("@Rybka_z_mordom_jenota i @_lead @dbl__x @a_1-b.c #kot_pies", editable.text)
        assertEquals(stored, editable.toStored(editable.text))
    }

    @Test
    fun emojiShortcodesStayAsStoredWhenEditedAndSaved() {
        val stored = ":zap: Tytuł\\\n:fr: MISTRAL :flag-eu: :+1::skin-tone-3: 12:30 :)"
        val editable = EditableText.of(stored)
        assertEquals(stored, editable.text, "the field shows the shortcodes the site stores")
        assertEquals(stored, editable.toStored(editable.text))
    }
}
