package pl.hejtownik.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RankLadderTest {

    @Test
    fun theLadderHasTheTwentySixRanksOfTheGuideInOrder() {
        assertEquals(26, RankLadder.names.size)
        assertEquals("Statysta", RankLadder.names.first())
        assertEquals(3, RankLadder.indexOf("Kompan"))
        assertEquals(listOf("Specjalista", "Zawodowiec", "Twórca"), RankLadder.names.subList(4, 7))
        assertEquals("Ω", RankLadder.names.last())
        assertEquals(26, RankLadder.names.map { it.lowercase() }.toSet().size)
    }

    @Test
    fun aboveKompanMeansSpecjalistaAndUp() {
        assertTrue(RankLadder.isAbove("Specjalista", TINDER_MIN_RANK_EXCLUSIVE))
        assertTrue(RankLadder.isAbove("Zawodowiec", TINDER_MIN_RANK_EXCLUSIVE))
        assertFalse(RankLadder.isAbove("Kompan", TINDER_MIN_RANK_EXCLUSIVE))
        assertFalse(RankLadder.isAbove("Praktykant", TINDER_MIN_RANK_EXCLUSIVE))
        assertFalse(RankLadder.isAbove("Debiutant", TINDER_MIN_RANK_EXCLUSIVE))
        assertFalse(RankLadder.isAbove("Statysta", TINDER_MIN_RANK_EXCLUSIVE))
    }

    @Test
    fun anUnknownRankOrReferenceIsNeverAbove() {
        assertFalse(RankLadder.isAbove("Test rank", "Kompan"))
        assertFalse(RankLadder.isAbove(null, "Kompan"))
        assertFalse(RankLadder.isAbove("", "Kompan"))
        assertFalse(RankLadder.isAbove("Mistrz Kompan", "Kompan"))
        assertFalse(RankLadder.isAbove("GURU", "Nie ma takiej"))
        assertNull(RankLadder.indexOf("Test rank"))
    }

    @Test
    fun theCompareIgnoresCaseSpacesAndTheSitesCasing() {
        assertTrue(RankLadder.isAbove("guru", "Kompan"))
        assertTrue(RankLadder.isAbove("  GURU ", "Kompan"))
        assertTrue(RankLadder.isAbove("Lider", "Kompan"))
        assertTrue(RankLadder.isAbove("gruba ryba", "Kompan"))
        assertEquals(RankLadder.indexOf("LIDER"), RankLadder.indexOf("Lider"))
    }

    @Test
    fun osobistoscMatchesLiteralAndAsTheEscapedJsonFormAndDecomposed() {
        val literal = "Osobistość"
        val escaped = "Osobisto\u015b\u0107"
        val decomposed = "Osobisto" + "s\u0301" + "c\u0301"
        val index = RankLadder.indexOf(literal)
        assertTrue(index != null)
        assertEquals(index, RankLadder.indexOf(escaped))
        assertEquals(index, RankLadder.indexOf(decomposed))
        assertEquals(index, RankLadder.indexOf("OSOBISTOŚĆ"))
        assertTrue(RankLadder.isAbove(escaped, "Kompan"))
    }

    @Test
    fun theCompareDoesNotDependOnTheDeviceLocale() {

        assertEquals(RankLadder.indexOf("Mistrz"), RankLadder.indexOf("MISTRZ"))
        assertEquals(RankLadder.indexOf("Ikona"), RankLadder.indexOf("IKONA"))
        assertEquals(RankLadder.indexOf("IKONA"), RankLadder.indexOf("\u0130KONA"))
    }
}
