package pl.hejtownik.android.notifications

import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class NotificationShapeTest {

    private val group = buildJsonObject {
        put("uuid", "4f7c3c1e-0000-4000-8000-000000000001")
        put("type", "post_comment_like")
        put("group_type", "like")
        put("status", "unread")
        put("excerpt", "tajny tekst wpisu")
        put("content", "Użytkownicy secretuser, other")
        put("unread_count", 4)
        put("read_at", "2026-10-04T11:30:00+02:00")
        putJsonObject("sender") {
            put("username", "secretuser")
            put("name", "tajne")
            putJsonObject("avatar") { put("urls", "https://x/y.png") }
        }
        put("flag", true)
        put("nothing", kotlinx.serialization.json.JsonNull)
        put("tags", buildJsonArray { add("sekret"); add("inny") })
    }

    private fun n(raw: kotlinx.serialization.json.JsonObject) = testNotification(raw = raw)

    @Test
    fun showsFieldNamesKindsAndTheEnumWordsOnly() {
        val text = describeShapes(listOf(n(group)))
        for (expected in listOf("type: string=post_comment_like", "status: string=unread", "unread_count: number=4", "read_at: string", "flag: bool=true", "nothing: null", "tags: list(2) of string", "username: string")) {
            assertTrue(expected in text, "$expected in $text")
        }
    }

    @Test
    fun leaksNoValueOfAnIdentityOrText() {
        val text = describeShapes(listOf(n(group)))
        for (secret in listOf("secretuser", "tajne", "tajny", "4f7c3c1e", "sekret", "inny", "https", "2026", "other", "Użytkownicy")) {
            assertFalse(secret in text, "$secret leaked: $text")
        }
    }

    @Test
    fun anEnumFieldWithATextLikeValueIsNotShown() {
        assertEquals("#1 {type: string}", describeShapes(listOf(n(buildJsonObject { put("type", "Jan Kowalski napisał") }))))
    }

    @Test
    fun describesOnlyTheFirstThree() {
        val text = describeShapes(List(5) { n(buildJsonObject { put("type", "a") }) })
        assertEquals(3, text.lines().size)
    }
}
