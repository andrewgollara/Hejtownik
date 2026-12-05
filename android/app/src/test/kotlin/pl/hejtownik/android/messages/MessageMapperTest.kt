package pl.hejtownik.android.messages

import pl.hejtownik.android.newpost.AttachedImage
import pl.hejtownik.android.newpost.UploadFailure
import pl.hejtownik.core.model.AttachmentType
import pl.hejtownik.core.model.ConversationParticipant
import pl.hejtownik.core.model.ConversationStatus
import pl.hejtownik.core.model.ImageRef
import pl.hejtownik.core.model.MessageAttachment
import pl.hejtownik.core.model.UserSummary
import pl.hejtownik.core.repo.MessagingProblem
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class MessageMapperTest {

    private val now = Instant.parse("2026-11-17T12:00:00+01:00")
    private val zone = ZoneId.of("Europe/Warsaw")
    private val mapper = MessageMapper(me = "kasia", now = now, zone = zone, strings = TestMessageStrings)

    @Test
    fun aRowNamesTheOtherPersonAndShowsWhatWasLastSaidAndWhen() {
        val row = mapper.row(
            conversation("c1", last = message("m1", author = "anna_test", content = "Siema, **co** słychać?", excerpt = "Siema, co słychać?", createdAt = Instant.parse("2026-11-17T11:30:00+01:00"))),
        )
        assertEquals("c1", row.uuid)
        assertEquals("anna_test", row.name)
        assertEquals("Siema, co słychać?", row.preview, "the server's excerpt, not the raw markdown")
        assertEquals("30 min temu", row.timeLabel)
        assertFalse(row.unread)
        assertFalse(row.muted)
    }

    @Test
    fun anUnreadConversationAndAMutedOneAreMarked() {
        assertTrue(mapper.row(conversation("c1", isRead = false)).unread)
        assertTrue(mapper.row(conversation("c1", status = ConversationStatus.Blocked)).muted)
        assertTrue(mapper.row(conversation("c1", status = ConversationStatus.Left)).muted)
        assertFalse(mapper.row(conversation("c1", status = ConversationStatus.Archived)).muted, "archived is only elsewhere, not muted")
    }

    @Test
    fun whatIWroteLastIsPrefixedAndTheNameIsStillTheOtherPersons() {
        val row = mapper.row(conversation("c1", last = message("m1", author = "KASIA", content = "ok")))
        assertEquals("Ty: ok", row.preview)
        assertEquals("anna_test", row.name)
    }

    @Test
    fun aMessageWithOnlyAnAttachmentOrNothingGetsAWordNotABlankRow() {
        assertEquals("Zdjęcie", mapper.row(conversation("c1", last = message("m1", content = "", attachments = listOf(image())))).preview)
        assertEquals("Brak treści", mapper.row(conversation("c1", last = message("m1", content = "  "))).preview)
        assertEquals("Brak treści", mapper.row(conversation("c1", last = null)).preview)
    }

    @Test
    fun aLongPreviewIsCutAndMarkupAndLineBreaksAreFlattened() {
        val row = mapper.row(conversation("c1", last = message("m1", content = "linia 1\n\nlinia   2 " + "x".repeat(400))))
        assertTrue(row.preview.length <= MessageMapper.PREVIEW_MAX_CHARS)
        assertFalse('\n' in row.preview)
        assertTrue(row.preview.startsWith("linia 1 linia 2 "))
    }

    @Test
    fun aConversationWithNoReadableOtherPersonIsNamedByTheirAbsenceAndOpensNoProfile() {
        val odd = conversation("c1").copy(participants = listOf(ConversationParticipant(UserSummary("kasia")), ConversationParticipant(null)))
        val row = mapper.row(odd)
        assertEquals("Nieznany użytkownik", row.name)
        assertNull(row.counterpart)
        val weird = conversation("c2", with = "bad/../name")
        assertNull(mapper.row(weird).counterpart, "a name that is not a username is never an address")
    }

    @Test
    fun onlyAHejtoHttpsPictureBecomesAnAvatar() {
        fun avatar(url: String) = conversation("c1").copy(
            participants = listOf(ConversationParticipant(UserSummary("kasia")), ConversationParticipant(UserSummary("anna_test", avatar = ImageRef(urls = mapOf("250x250" to url))))),
        )
        assertEquals("https://static.hejto.pl/a.png", mapper.row(avatar("https://static.hejto.pl/a.png")).avatarUrl)
        assertNull(mapper.row(avatar("http://static.hejto.pl/a.png")).avatarUrl)
        assertNull(mapper.row(avatar("https://evil.example/a.png")).avatarUrl)
    }

    @Test
    fun theThreadIsOldestFirstWithADayLabelBeforeEachDay() {
        val items = mapper.chat(
            messages = listOf(
                message("m3", createdAt = Instant.parse("2026-11-17T11:00:00+01:00")),
                message("m1", createdAt = Instant.parse("2026-11-15T09:05:00+01:00")),
                message("m2", author = "kasia", createdAt = Instant.parse("2026-11-16T23:59:00+01:00")),
            ),
            pending = emptyList(),
        )
        assertEquals(listOf("day:2026-11-15", "m1", "day:2026-11-16", "m2", "day:2026-11-17", "m3"), items.map { it.key })
        assertEquals(listOf("15 listopada 2026", "Wczoraj", "Dzisiaj"), items.filterIsInstance<DayItem>().map { it.label })
        val first = items.filterIsInstance<BubbleItem>().first()
        assertEquals("09:05", first.time)
        assertFalse(first.mine)
        assertTrue(items.filterIsInstance<BubbleItem>()[1].mine)
    }

    @Test
    fun twoMessagesOfOneMinuteKeepTheServersOrderByUuid() {
        val at = Instant.parse("2026-11-17T10:00:00+01:00")
        val items = mapper.chat(listOf(message("b", createdAt = at), message("a", createdAt = at)), emptyList())
        assertEquals(listOf("day:2026-11-17", "a", "b"), items.map { it.key })
    }

    @Test
    fun aMessageWithoutATimeIsStillShownAndNeverCrashes() {
        val items = mapper.chat(listOf(message("m1", createdAt = null), message("m2")), emptyList())
        val bubbles = items.filterIsInstance<BubbleItem>()
        assertEquals(listOf("m1", "m2"), bubbles.map { it.key })
        assertNull(bubbles.first().time)
    }

    @Test
    fun aPendingMessageFollowsTheServersAndCarriesItsState() {
        val items = mapper.chat(
            messages = listOf(message("m1")),
            pending = listOf(
                PendingMessage("p1", "wysyłam", now, PendingState.Sending),
                PendingMessage("p2", "nie wyszło", now, PendingState.Failed(MessagingProblem.Offline, outcomeUnknown = true)),
            ),
        )
        val bubbles = items.filterIsInstance<BubbleItem>()
        assertEquals(listOf("m1", "pending:p1", "pending:p2"), bubbles.map { it.key })
        assertEquals(BubbleState.Sent, bubbles[0].state)
        assertEquals(BubbleState.Sending, bubbles[1].state)
        assertEquals(BubbleState.Failed(MessagingProblem.Offline), bubbles[2].state)
        assertTrue(bubbles[1].mine && bubbles[2].mine)
        assertNull(bubbles[1].uuid, "a pending message is not on the server yet")
    }

    @Test
    fun aLongMessageIsCappedForTheScreenAndHostileMarkupIsMadeSafe() {
        val long = message("m1", content = "![x](https://evil.example/p.png)" + "a".repeat(20_000))
        val bubble = mapper.chat(listOf(long), emptyList()).filterIsInstance<BubbleItem>().single()
        assertEquals(MessageText.RENDER_CAP, bubble.text.text.length)
        assertTrue(bubble.text.truncated)
        assertFalse("![" in bubble.text.text)
    }

    @Test
    fun anAttachmentIsNamedNotFetched() {
        val bubble = mapper.chat(listOf(message("m1", content = "", attachments = listOf(image(), image("b")))), emptyList()).filterIsInstance<BubbleItem>().single()
        assertEquals(listOf(AttachmentKind.Image, AttachmentKind.Image), bubble.attachments.map { it.kind })
    }

    @Test
    fun aPictureWithSizesIsDrawnSmallAndOpensLargeButOnlyFromAHejtoAddress() {
        val sized = MessageAttachment(AttachmentType.Image, "a", mapOf("250x250" to "https://cdn.hejto.pl/s.jpg", "1200x900" to "https://cdn.hejto.pl/l.jpg"))
        val foreign = MessageAttachment(AttachmentType.Image, "b", mapOf("500x500" to "https://evil.example/x.jpg"))
        val plain = MessageAttachment(AttachmentType.Image, "c", mapOf("500x500" to "http://cdn.hejto.pl/x.jpg"))

        val bubble = mapper.chat(listOf(message("m1", content = "", attachments = listOf(sized, foreign, plain))), emptyList()).filterIsInstance<BubbleItem>().single()

        assertEquals("https://cdn.hejto.pl/l.jpg", bubble.attachments[0].url, "the narrowest size that is at least 500 wide, else the widest")
        assertEquals("https://cdn.hejto.pl/l.jpg", bubble.attachments[0].fullUrl)
        assertNull(bubble.attachments[1].url, "another host is never drawn")
        assertNull(bubble.attachments[2].url, "nor a plain http address")
    }

    @Test
    fun aPictureWithoutSizesTakesWhatThisDeviceUploadedForIt() {
        val known = mapOf("att-1" to ImageRef(urls = mapOf("250x250" to "https://cdn.hejto.pl/u.jpg"), uuid = "att-1"))

        val bubble = mapper.chat(listOf(message("m1", content = "", attachments = listOf(image("att-1"), image("att-2")))), emptyList(), known).filterIsInstance<BubbleItem>().single()

        assertEquals("https://cdn.hejto.pl/u.jpg", bubble.attachments[0].url)
        assertNull(bubble.attachments[1].url)
    }

    @Test
    fun aPendingMessageShowsItsPicturesFromTheirLocalAddressesAndSaysWhyAnUploadFailed() {
        val picked = AttachedImage(id = 0, uri = "content://picker/1")
        val pending = PendingMessage("p1", "", now, PendingState.Failed(MessagingProblem.Offline, outcomeUnknown = false, upload = UploadFailure.Network), listOf(picked))

        val bubble = mapper.chat(emptyList(), listOf(pending)).filterIsInstance<BubbleItem>().single()

        assertEquals(listOf("content://picker/1"), bubble.attachments.map { it.localUri })
        assertEquals(BubbleState.Failed(MessagingProblem.Offline, UploadFailure.Network), bubble.state)
        assertFalse("content://" in bubble.attachments.single().toString(), "no uri is ever printed")
    }

    @Test
    fun theBubbleNeverPrintsItsText() {
        val bubble = mapper.chat(listOf(message("m1", content = "prywatna treść")), emptyList()).filterIsInstance<BubbleItem>().single()
        assertFalse("prywatna" in bubble.toString())
        assertIs<BubbleItem>(bubble)
    }
}
