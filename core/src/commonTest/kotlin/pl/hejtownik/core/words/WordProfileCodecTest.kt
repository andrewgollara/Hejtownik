package pl.hejtownik.core.words

import kotlin.test.Test
import kotlin.test.assertEquals

class WordProfileCodecTest {

    @Test
    fun roundTrips() {
        val stems = linkedMapOf("rower" to StemCount(4, "rowerów"), "gitar" to StemCount(2, "gitara"))
        assertEquals(stems, WordProfileCodec.decode(WordProfileCodec.encode(stems), 10))
    }

    @Test
    fun damagedLinesAreDroppedAndTheListIsCut() {
        val text = listOf(
            "rower|rowery|3", "bad line", "ab|ab|3", "x y z|abc|1", "gitar|gitara|zero", "gitar|gitara|0", "ogrod|ogród|2|extra",
            "kawa|kawa|20000", "herbat|herbata|2", "ksiazk|książka|2",
        ).joinToString("\n")
        assertEquals(listOf("rower", "herbat", "ksiazk"), WordProfileCodec.decode(text, 10).keys.toList())
        assertEquals(listOf("rower"), WordProfileCodec.decode(text, 1).keys.toList())
        assertEquals(emptyMap(), WordProfileCodec.decode(null, 10))
    }

    @Test
    fun aDeniedStemInAFileDoesNotComeBack() {
        val text = "depres|depresja|9\nrower|rower|3\nkoscio|kościół|4"
        assertEquals(listOf("rower"), WordProfileCodec.decode(text, 10).keys.toList())
    }

    @Test
    fun aSurfaceWithCombiningMarksSurvivesLikeItDoesInMemory() {
        val stems = linkedMapOf("rower" to StemCount(4, "rowero\u0301w"))
        assertEquals(stems, WordProfileCodec.decode(WordProfileCodec.encode(stems), 10))
    }
}
