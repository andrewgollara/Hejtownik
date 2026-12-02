package pl.hejtownik.core.api

import kotlinx.serialization.builtins.serializer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class OffsetPageTest {

    private fun decode(text: String): OffsetPage<String> =
        HejtoJson.default.decodeFromString(OffsetPage.serializer(String.serializer()), text)

    @Test
    fun readsTheOffsetEnvelopeAsSent() {
        val page = decode("""{"offset":20,"limit":10,"total":45,"_links":{},"_embedded":{"items":["a","b"]}}""")
        assertEquals(OffsetPage(offset = 20, limit = 10, total = 45, items = listOf("a", "b")), page)
        assertEquals(22, page.nextOffset)
    }

    @Test
    fun theLastPageHasNoNextOffset() {
        val page = decode("""{"offset":40,"limit":10,"total":42,"_embedded":{"items":["a","b"]}}""")
        assertNull(page.nextOffset)
    }

    @Test
    fun anEmptyPageAlwaysEnds() {

        val page = decode("""{"offset":0,"limit":10,"total":100,"_embedded":{"items":[]}}""")
        assertEquals(emptyList(), page.items)
        assertNull(page.nextOffset)
    }

    @Test
    fun aMissingTotalMeansContinueUntilAnEmptyPage() {
        val page = decode("""{"offset":0,"limit":2,"_embedded":{"items":["a","b"]}}""")
        assertNull(page.total)
        assertEquals(2, page.nextOffset)
    }

    @Test
    fun phpsEmptyObjectOrAMissingEmbeddedBlockIsAnEmptyPage() {
        for (text in listOf(
            """{"offset":0,"limit":10,"total":0,"_embedded":{"items":{}}}""",
            """{"offset":0,"limit":10,"total":0,"_embedded":{}}""",
            """{"offset":0,"limit":10,"total":0,"_embedded":[]}""",
            """{"offset":0,"limit":10,"total":0}""",
            """{}""",
        )) {
            val page = decode(text)
            assertEquals(emptyList(), page.items, text)
            assertNull(page.nextOffset, text)
        }
    }

    @Test
    fun aPageNumberEnvelopeIsAcceptedAndTurnedIntoAnOffset() {
        val page = decode("""{"page":3,"limit":10,"pages":4,"total":35,"_embedded":{"items":["a","b"]}}""")
        assertEquals(20, page.offset)
        assertEquals(10, page.limit)
        assertEquals(35, page.total)
        assertEquals(22, page.nextOffset)
    }

    @Test
    fun theOffsetEnvelopeWinsWhenBothAreThere() {
        val page = decode("""{"offset":5,"page":3,"limit":10,"total":35,"_embedded":{"items":["a"]}}""")
        assertEquals(5, page.offset)
    }

    @Test
    fun oddNumbersDoNotFailThePage() {
        val page = decode("""{"offset":"x","limit":null,"total":"many","_embedded":{"items":["a"]}}""")
        assertEquals(0, page.offset)
        assertEquals(0, page.limit)
        assertNull(page.total)
        assertEquals(1, page.nextOffset)
    }
}
