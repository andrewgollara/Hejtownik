package pl.hejtownik.core.stats

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ChallengeCatalogueTest {

    private val all = ChallengeCatalogue.challenges

    @Test
    fun hasTheTwelveCountersAndTheMeasurementChallengeOfTheSiteMenuAndAVersion() {
        assertEquals(13, all.size)
        assertEquals(13, all.map { it.tag }.toSet().size)
        assertEquals(12, all.count { it.direction != ChallengeDirection.Measurement })
        assertTrue(ChallengeCatalogue.version >= 1)
        assertEquals(
            setOf(
                "rowerowyrownik", "sztafeta", "ksiezycowyspacer", "stacjonarnyrownik", "pompujwpoprzekziemi", "rokmedytacji",
                "deskaprzezrok", "kaloryferniebojler", "przysiadznaolimpie", "pletwalztwarogu", "plyniemydojadraziemi", "oceankrwi",
                "bębensmalcu",
            ),
            all.map { it.tag }.toSet(),
        )
    }

    @Test
    fun unitsAndDirectionsFollowTheSpike() {
        fun c(tag: String) = assertNotNull(ChallengeCatalogue.byTag(tag), tag)
        assertEquals("km" to ChallengeDirection.Up, c("rowerowyrownik").unit to c("rowerowyrownik").direction)
        assertEquals("km" to ChallengeDirection.Up, c("sztafeta").unit to c("sztafeta").direction)
        assertEquals(2, c("sztafeta").decimals)
        assertEquals(ChallengeDirection.Down, c("ksiezycowyspacer").direction)
        assertEquals(2, c("ksiezycowyspacer").decimals)
        assertEquals(ChallengeDirection.Up, c("stacjonarnyrownik").direction)
        assertEquals(ChallengeDirection.Down, c("pompujwpoprzekziemi").direction)
        assertEquals("min" to ChallengeDirection.Down, c("rokmedytacji").unit to c("rokmedytacji").direction)
        assertEquals("sek" to ChallengeDirection.Down, c("deskaprzezrok").unit to c("deskaprzezrok").direction)
        assertEquals(ChallengeDirection.Up, c("kaloryferniebojler").direction)
        assertEquals(ChallengeDirection.Up, c("przysiadznaolimpie").direction)
        assertEquals("g" to ChallengeDirection.Down, c("pletwalztwarogu").unit to c("pletwalztwarogu").direction)
        assertEquals("m" to ChallengeDirection.Down, c("plyniemydojadraziemi").unit to c("plyniemydojadraziemi").direction)
        assertEquals("ml" to ChallengeDirection.Up, c("oceankrwi").unit to c("oceankrwi").direction)
    }

    @Test
    fun theWholeTableAsData() {

        val expected = listOf(
            listOf("rowerowyrownik", "km", "Up", "0", "rowerowy-rownik", "/rowerowyrownik/add", ""),
            listOf("sztafeta", "km", "Up", "2", "sztafeta", "/sztafeta/add", "bieganie"),
            listOf("ksiezycowyspacer", "km", "Down", "2", "ksiezycowy-spacer", "/ksiezycowyspacer/add", ""),
            listOf("stacjonarnyrownik", "km", "Up", "0", "stacjonarny-rownik", "/stacjonarnyrownik/add", ""),
            listOf("pompujwpoprzekziemi", "powt.", "Down", "0", "sport", "/pompujwpoprzekziemi/add", ""),
            listOf("rokmedytacji", "min", "Down", "0", "rozwoj", "/rokmedytacji/add", ""),
            listOf("deskaprzezrok", "sek", "Down", "0", "sport", "/deskaprzezrok/add", ""),
            listOf("kaloryferniebojler", "powt.", "Up", "0", "sport", "/kaloryferniebojler/add", ""),
            listOf("przysiadznaolimpie", "powt.", "Up", "0", "sport", "/przysiadznaolimpie/add", ""),
            listOf("pletwalztwarogu", "g", "Down", "0", "hydepark", "/pletwalztwarogu/add", ""),
            listOf("plyniemydojadraziemi", "m", "Down", "0", "hydepark", "/plyniemydojadraziemi/add", "plywanie"),
            listOf("oceankrwi", "ml", "Up", "0", "krwiodawstwo", "/oceankrwi/add", "krwiodawstwo,barylkakrwi"),
            listOf("bębensmalcu", "kg", "Measurement", "1", "chudnijzhejto", "/b%C4%99bensmalcu/add_custom", "swiniobicie"),
        )
        val actual = all.map { listOf(it.tag, it.unit, it.direction.name, it.decimals.toString(), it.community, it.addPath, it.extraTags.joinToString(",")) }
        assertEquals(expected, actual)
        assertEquals(1, ChallengeCatalogue.version, "bump the version when a row of the table changes")
    }

    @Test
    fun communitiesAndAddPaths() {
        assertEquals("rowerowy-rownik", ChallengeCatalogue.byTag("rowerowyrownik")!!.community)
        assertEquals("sport", ChallengeCatalogue.byTag("pompujwpoprzekziemi")!!.community)
        assertEquals("hydepark", ChallengeCatalogue.byTag("pletwalztwarogu")!!.community)
        assertEquals("krwiodawstwo", ChallengeCatalogue.byTag("oceankrwi")!!.community)
        assertEquals("/rowerowyrownik/add", ChallengeCatalogue.byTag("rowerowyrownik")!!.addPath)
        assertEquals("/b%C4%99bensmalcu/add_custom", ChallengeCatalogue.byTag("bębensmalcu")!!.addPath)
    }

    @Test
    fun bebensmalcuIsAMeasurementNotACounter() {
        val c = assertNotNull(ChallengeCatalogue.byTag("bębensmalcu"))
        assertEquals(ChallengeDirection.Measurement, c.direction)
        assertEquals("kg", c.unit)
        assertEquals("cm", c.secondaryUnit)
        assertEquals("b%C4%99bensmalcu", c.routeSegment)
        assertEquals(false, c.hasCheck)
        assertEquals(1, c.decimals)
        assertEquals(true, ChallengeCatalogue.byTag("rowerowyrownik")!!.hasCheck)
    }

    @Test
    fun lookupIsTolerantAboutHashCaseAndPolishLetters() {
        assertNotNull(ChallengeCatalogue.byTag("#RowerowyRownik"))
        assertNotNull(ChallengeCatalogue.byTag("bebensmalcu"))
        assertNotNull(ChallengeCatalogue.byTag("BĘBENSMALCU"))
        assertNotNull(ChallengeCatalogue.byTag(" #bębensmalcu "))
    }

    @Test
    fun anUnknownTagIsNullNotAnError() {
        assertNull(ChallengeCatalogue.byTag("nowywyzwaniaznikad"))
        assertNull(ChallengeCatalogue.byTag(""))
        assertNull(ChallengeCatalogue.byTag("#"))
    }

    @Test
    fun extraTagsOfTheScript() {
        assertEquals(listOf("bieganie"), ChallengeCatalogue.byTag("sztafeta")!!.extraTags)
        assertEquals(listOf("krwiodawstwo", "barylkakrwi"), ChallengeCatalogue.byTag("oceankrwi")!!.extraTags)
        assertEquals(emptyList(), ChallengeCatalogue.byTag("rowerowyrownik")!!.extraTags)
    }

    @Test
    fun everyRouteSegmentIsPlainAsciiPathText() {
        for (c in all) assertTrue(c.routeSegment.all { it in 'a'..'z' || it in '0'..'9' || it == '%' || it.isUpperCase() }, c.tag)
    }
}
