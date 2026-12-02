package pl.hejtownik.designsystem.markdown

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class HejtoMarkdownHostileInputTest {

    private val budgetMillis = 4_000L

    private fun assertFast(name: String, text: String) {
        for (label in listOf<String?>("Spoiler", null)) {
            val start = System.nanoTime()
            prepareHejtoMarkdown(text, label)
            val millis = (System.nanoTime() - start) / 1_000_000
            assertTrue(millis < budgetMillis, "$name (${text.length} chars, label=$label) took $millis ms")
        }
    }

    @Test
    fun manyOpeningBracketsAfterAColon() = assertFast("[", ":" + "[".repeat(24_000))

    @Test
    fun manyOpeningAngleBrackets() = assertFast("<", "<".repeat(50_000) + "#")

    @Test
    fun manyUnclosedSpoilers() = assertFast("||", "||x ".repeat(12_500))

    @Test
    fun manyOpenSpoilersWithoutAnyContentBetween() = assertFast("|| ||", "||" + "x".repeat(50_000))

    @Test
    fun nestedLinkStarts() = assertFast("[a](", "[a](".repeat(12_500) + "@")

    @Test
    fun linkLabelsThatNeverClose() = assertFast("[a", "[a ".repeat(16_000) + "#")

    @Test
    fun manyBackticks() = assertFast("`", "`a".repeat(25_000) + "#")

    @Test
    fun manyDoubleBackticks() = assertFast("``", "``a ".repeat(12_500) + "#")

    @Test
    fun manyUrlStarts() = assertFast("http", "http://".repeat(7_000) + "#")

    @Test
    fun manyColons() = assertFast(":", ":".repeat(50_000))

    @Test
    fun manyEmojiLikeNames() = assertFast(":a", ":a".repeat(25_000))

    @Test
    fun aHugeEmojiName() = assertFast(":aaa", ":" + "a".repeat(50_000))

    @Test
    fun manyHashesAndOneHugeTag() = assertFast("#", " #" + "1".repeat(50_000) + " #".repeat(10_000))

    @Test
    fun aHugeTagName() = assertFast("#a", " #" + "a".repeat(50_000))

    @Test
    fun aHugeMentionWithManySegments() = assertFast("@", " @" + "a-".repeat(25_000))

    @Test
    fun manyMentionStarts() = assertFast("@a", " @a".repeat(16_000))

    @Test
    fun manyLinesOfHostileText() = assertFast("lines", (":" + "[".repeat(1_900) + "\n").repeat(25))

    @Test
    fun aLongLineIsCopiedAsWritten() {
        val line = "#tag " + "x".repeat(20_000) + " @user :wink:"
        assertEquals(line, prepareHejtoMarkdown(line, "Spoiler"))
    }

    @Test
    fun anOrdinaryLongParagraphIsStillRewritten() {
        val line = "Dzień dobry. ".repeat(250) + "#tag @user :wink:"
        assertTrue(line.length < 4_000)
        val out = prepareHejtoMarkdown(line, "Spoiler")
        assertTrue(out.endsWith("[\\#tag](https://www.hejto.pl/tag/tag) [@user](/uzytkownik/user) 😉"), out.takeLast(120))
    }

    @Test
    fun aNameLongerThanTheLimitStaysPlainText() {
        val long = "a".repeat(200)
        assertEquals("#$long @$long", prepareHejtoMarkdown("#$long @$long", "Spoiler"))
    }

    @Test
    fun aGeneratedLinkAfterAnExclamationMarkIsNotAnImage() {
        assertEquals("Hej\\![\\#tag](https://www.hejto.pl/tag/tag)", prepareHejtoMarkdown("Hej!#tag", "Spoiler"))
        assertEquals("Hej\\![@kasia](/uzytkownik/kasia)", prepareHejtoMarkdown("Hej!@kasia", "Spoiler"))
        assertEquals("Hej\\![Spoiler]($SPOILER_REVEAL_URI)", prepareHejtoMarkdown("Hej!||x||", "Spoiler"))
    }

    @Test
    fun aRevealedSpoilerThatStartsWithATagAfterAnExclamationMarkIsNotAnImage() {
        assertEquals("Hej\\![\\#tag](https://www.hejto.pl/tag/tag)", prepareHejtoMarkdown("Hej!||#tag||", null))
    }

    @Test
    fun anAlreadyEscapedExclamationMarkIsNotEscapedTwice() {
        assertEquals("Hej\\![\\#tag](https://www.hejto.pl/tag/tag)", prepareHejtoMarkdown("Hej\\!#tag", "Spoiler"))
    }
}
