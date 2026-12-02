package pl.hejtownik.core.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import pl.hejtownik.core.api.HejtoJson
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class LenientListSerializerTest {

    @Serializable
    data class Item(val id: Int)

    @Serializable
    data class Holder(
        @Serializable(with = LenientListSerializer::class) val strict: List<Item> = emptyList(),
        @Serializable(with = SkippingListSerializer::class) val skipping: List<Item> = emptyList(),
    )

    private val json = HejtoJson.default

    private fun holder(strict: String? = null, skipping: String? = null): Holder = json.decodeFromString(
        Holder.serializer(),
        listOfNotNull(strict?.let { """"strict":$it""" }, skipping?.let { """"skipping":$it""" }).joinToString(",", "{", "}"),
    )

    private fun both(value: String): Pair<List<Item>, List<Item>> = holder(strict = value, skipping = value).let { it.strict to it.skipping }

    private fun ids(vararg id: Int) = id.map { Item(it) }

    @Test
    fun anArrayDecodesInOrder() {
        assertEquals(ids(3, 1, 2) to ids(3, 1, 2), both("""[{"id":3},{"id":1},{"id":2}]"""))
    }

    @Test
    fun anEmptyArrayIsEmpty() {
        assertEquals(emptyList<Item>() to emptyList(), both("[]"))
    }

    @Test
    fun anEmptyObjectIsAnEmptyList() {
        assertEquals(emptyList<Item>() to emptyList(), both("{}"))
    }

    @Test
    fun nullAndMissingAreEmptyLists() {
        assertEquals(emptyList<Item>() to emptyList(), both("null"))
        assertEquals(Holder(), holder())
    }

    @Test
    fun aValueThatIsNeitherAnArrayNorAnObjectIsAnEmptyList() {
        for (value in listOf("false", "true", "0", "12", "\"\"", "\"text\"")) {
            assertEquals(emptyList<Item>() to emptyList(), both(value), value)
        }
    }

    @Test
    fun anObjectWithNamedKeysIsAnEmptyListNotAnElement() {

        assertEquals(emptyList<Item>() to emptyList(), both("""{"id":1}"""))
        assertEquals(emptyList<Item>() to emptyList(), both("""{"0":{"id":1},"name":{"id":2}}"""))
        assertEquals(emptyList<Item>() to emptyList(), both("""{"-1":{"id":1}}"""))
    }

    @Test
    fun aPhpArrayWithGapsInItsIndexesIsReadAsTheListItWas() {

        assertEquals(
            ids(1, 2, 3) to ids(1, 2, 3),
            both("""{"10":{"id":3},"0":{"id":1},"2":{"id":2}}"""),
        )
    }

    @Test
    fun skippingDropsElementsThatDoNotDecodeAndKeepsTheRest() {
        val value = """[{"id":1},5,{"name":"no id"},[],null,{"id":"x"},{"id":2}]"""
        assertEquals(ids(1, 2), holder(skipping = value).skipping)
    }

    @Test
    fun skippingAlsoAppliesToThePhpIndexedObject() {
        assertEquals(ids(2), holder(skipping = """{"0":5,"3":{"id":2}}""").skipping)
    }

    @Test
    fun strictFailsOnABrokenElementAndSaysWhichOne() {
        val error = assertFailsWith<SerializationException> { holder(strict = """[{"id":1},{"name":"no id"},{"id":2}]""") }
        assertTrue(error.message.orEmpty().contains("element 1"), error.message)
        assertTrue(error.message.orEmpty().contains("id"), error.message)
    }

    @Test
    fun strictStillAcceptsTheEmptyShapes() {
        assertEquals(Holder(), holder(strict = "{}"))
        assertEquals(Holder(), holder(strict = "null"))
    }

    @Test
    fun theSerializersWorkOnATreeNotOnlyOnText() {
        val tree = JsonObject(
            mapOf(
                "strict" to JsonObject(emptyMap()),
                "skipping" to JsonArray(listOf(JsonObject(mapOf("id" to JsonPrimitive(7))), JsonPrimitive("x"))),
            ),
        )
        assertEquals(Holder(strict = emptyList(), skipping = ids(7)), json.decodeFromJsonElement(Holder.serializer(), tree))
    }

    @Test
    fun theyCanBeUsedDirectlyOnAListType() {
        val serializer = SkippingListSerializer(Item.serializer())
        assertEquals(ids(1), json.decodeFromString(serializer, """[{"id":1},"x"]"""))
        assertEquals(emptyList(), json.decodeFromString(serializer, "{}"))
        assertEquals(emptyList(), json.decodeFromString(LenientListSerializer(Item.serializer()), "{}"))
    }

    @Test
    fun encodingWritesAPlainArray() {
        val holder = Holder(strict = ids(1), skipping = ids(2, 3))
        assertEquals("""{"strict":[{"id":1}],"skipping":[{"id":2},{"id":3}]}""", json.encodeToString(Holder.serializer(), holder))
        assertEquals(holder, json.decodeFromString(Holder.serializer(), json.encodeToString(Holder.serializer(), holder)))
    }
}
