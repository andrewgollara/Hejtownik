package pl.hejtownik.core.model

import pl.hejtownik.core.api.HejtoJson
import pl.hejtownik.core.api.OffsetPage
import pl.hejtownik.core.testing.readFixture
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ConversationModelTest {

    private fun conversations(fixture: String): List<Conversation> =
        HejtoJson.default.decodeFromString(OffsetPage.serializer(Conversation.serializer()), readFixture(fixture)).items

    @Test
    fun readsTheListFixture() {
        val (unread, blocked) = conversations("conversation_list.json")

        assertEquals("c0000000-0000-4000-8000-000000000001", unread.uuid)
        assertEquals(ConversationStatus.Active, unread.status)
        assertFalse(unread.isRead)
        assertEquals(listOf("anna_test", "bartek_test"), unread.participants.map { it.user?.username })
        assertNotNull(unread.participants.first().readAt)
        assertNotNull(unread.createdAt)
        assertNotNull(unread.updatedAt)
        val last = assertNotNull(unread.lastMessage)
        assertEquals("m0000000-0000-4000-8000-000000000003", last.uuid)
        assertEquals("bartek_test", last.author?.username)
        assertEquals("Hej, jestes tam?", last.content)
        assertEquals("Hej, jestes tam?", last.excerpt)

        assertEquals(ConversationStatus.Blocked, blocked.status)
        assertTrue(blocked.isRead)
        assertNull(blocked.lastMessage)
    }

    @Test
    fun anAttachmentKeepsTheSizesTheServerSendsAndToleratesNone() {
        val json = """{"uuid":"m1","attachments":[{"type":"image","uuid":"a1","urls":{"250x250":"https://x/a.jpg"}},{"type":"image","uuid":"a2","urls":[]}]}"""

        val message = HejtoJson.default.decodeFromString(ConversationMessage.serializer(), json)

        assertEquals(mapOf("250x250" to "https://x/a.jpg"), message.attachments[0].urls)
        assertEquals(emptyMap(), message.attachments[1].urls)
    }

    @Test
    fun readsTheMessagesFixtureWithAnImageAttachment() {
        val page = HejtoJson.default.decodeFromString(OffsetPage.serializer(ConversationMessage.serializer()), readFixture("conversation_messages.json"))
        assertEquals(3, page.items.size)
        val withImage = page.items[1]
        assertEquals(listOf(MessageAttachment(AttachmentType.Image, "a0000000-0000-4000-8000-000000000001")), withImage.attachments)
        assertEquals("Czesc **Anna**", page.items[2].content, "content is kept exactly as received")
    }

    @Test
    fun oddValuesBecomeNullsAndDefaultsInsteadOfFailingThePage() {
        val items = conversations("conversation_odd_values.json")
        assertEquals(4, items.size)

        val first = items[0]
        assertEquals(ConversationStatus.Unknown("muted-by-future-version"), first.status)
        assertTrue(first.isRead, "an unreadable is_read must not invent an unread conversation")
        assertNull(first.createdAt)
        assertNull(first.updatedAt)
        assertEquals(2, first.participants.size, "the junk string participant is dropped")
        assertNull(first.participants[0].user)
        assertNull(first.participants[0].readAt)
        assertEquals("bartek_test", first.participants[1].user?.username)
        assertNull(first.lastMessage, "[] means no block")

        val second = items[1]
        assertEquals(ConversationStatus.Unknown(""), second.status)
        assertEquals(emptyList(), second.participants)
        val message = assertNotNull(second.lastMessage)
        assertNull(message.author)
        assertEquals("", message.content)
        assertEquals("42", message.excerpt)
        assertNull(message.createdAt)
        assertEquals(
            listOf(
                MessageAttachment(AttachmentType.Image, "a-1"),
                MessageAttachment(AttachmentType.Other, "a-2"),
                MessageAttachment(AttachmentType.Other, "a-3"),
            ),
            message.attachments,
            "an unknown type is Other; one without a uuid or not an object is dropped",
        )

        assertEquals(ConversationStatus.Left, items[2].status)
        assertFalse(items[2].isRead)

        assertEquals(ConversationStatus.Archived, items[3].status)
        assertEquals(listOf("anna_test", "bartek_test"), items[3].participants.map { it.user?.username }, "a gap-keyed PHP list is read in index order")
    }

    @Test
    fun statusIsAnOpenSet() {
        fun status(wire: String) = HejtoJson.default.decodeFromString(Conversation.serializer(), """{"uuid":"c1","status":"$wire"}""").status
        assertEquals(ConversationStatus.Active, status("active"))
        assertEquals(ConversationStatus.Archived, status("archived"))
        assertEquals(ConversationStatus.Left, status("leaved"))
        assertEquals(ConversationStatus.Blocked, status("blocked"))
        assertEquals(ConversationStatus.Unknown("something-new"), assertIs<ConversationStatus.Unknown>(status("something-new")))
    }

    @Test
    fun aConversationWithoutAUuidCannotBeRead() {
        assertFailsWith<kotlinx.serialization.SerializationException> {
            HejtoJson.default.decodeFromString(Conversation.serializer(), """{"status":"active"}""")
        }
    }

    @Test
    fun counterpartIsTheOtherParticipantIgnoringCase() {
        val c = conversations("conversation_list.json").first()
        assertEquals("bartek_test", c.counterpart("anna_test")?.username)
        assertEquals("bartek_test", c.counterpart("ANNA_Test")?.username)
        assertEquals("anna_test", c.counterpart("bartek_test")?.username)
    }

    @Test
    fun counterpartIsNullForASelfOrOddConversation() {
        val self = Conversation(
            uuid = "c", status = ConversationStatus.Active, isRead = true,
            participants = listOf(ConversationParticipant(UserSummary("anna_test"), null), ConversationParticipant(UserSummary("anna_test"), null)),
            lastMessage = null, createdAt = null, updatedAt = null,
        )
        assertNull(self.counterpart("anna_test"))
        val noUsers = self.copy(participants = listOf(ConversationParticipant(null, null)))
        assertNull(noUsers.counterpart("anna_test"))
        assertNull(self.copy(participants = emptyList()).counterpart("anna_test"))
    }

    @Test
    fun toStringNamesOnlyTheUuid() {
        val c = conversations("conversation_list.json").first()
        val text = c.toString()
        assertEquals("Conversation(uuid=c0000000-0000-4000-8000-000000000001)", text)
        val m = assertNotNull(c.lastMessage)
        assertEquals("ConversationMessage(uuid=m0000000-0000-4000-8000-000000000003)", m.toString())
        assertFalse("jestes" in text || "bartek" in text)
    }
}
