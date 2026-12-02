package pl.hejtownik.core.api

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PageTest {

    @Serializable
    data class Item(val slug: String, val title: String)

    private val envelope = """
        {"page":2,"limit":3,"pages":36,"total":108,
         "_links":{"self":{"href":"/posts?page=2&limit=3"},"next":{"href":"/posts?page=3&limit=3"}},
         "_embedded":{"items":[
            {"slug":"a","title":"A","unknown_key":1},
            {"slug":"b","title":"B"},
            {"slug":"c","title":"C"}
         ]}}
    """.trimIndent()

    @Test
    fun envelopeDecodesIntoTypedItems() {
        val page = HejtoJson.default.decodeFromString(Page.serializer(Item.serializer()), envelope)
        assertEquals(2, page.page)
        assertEquals(3, page.limit)
        assertEquals(36, page.pages)
        assertEquals(108, page.total)
        assertEquals(listOf("a", "b", "c"), page.items.map { it.slug })
        assertTrue(page.hasNext)
    }

    @Test
    fun lastPageHasNoNext() {
        val last = envelope.replace(""""page":2""", """"page":36""")
        val page = HejtoJson.default.decodeFromString(Page.serializer(Item.serializer()), last)
        assertFalse(page.hasNext)
    }

    @Test
    fun itemsCanStayRawJsonUntilModelsExist() {
        val page = HejtoJson.default.decodeFromString(Page.serializer(JsonObject.serializer()), envelope)
        assertEquals("A", page.items.first()["title"]?.jsonPrimitive?.content)
    }

    @Test
    fun emptyItemsIsAValidPage() {
        val empty = """{"page":1,"limit":10,"pages":0,"total":0,"_embedded":{"items":[]}}"""
        val page = HejtoJson.default.decodeFromString(Page.serializer(Item.serializer()), empty)
        assertTrue(page.items.isEmpty())
        assertFalse(page.hasNext)
    }
}
