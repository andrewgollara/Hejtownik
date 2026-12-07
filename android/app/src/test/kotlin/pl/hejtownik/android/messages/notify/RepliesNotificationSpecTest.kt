package pl.hejtownik.android.messages.notify

import pl.hejtownik.android.notifications.NotificationTarget
import pl.hejtownik.android.settings.MessageTextMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RepliesNotificationSpecTest {

    private fun items(n: Int) = (1..n).map { ReplyItem("Nowy komentarz od @u$it", "Treść $it") }

    private fun spec(n: Int, mode: MessageTextMode) = assertNotNull(buildRepliesSpec(items(n), mode, TestNotifyStrings))

    @Test
    fun nothingNewMeansNoNotification() {
        assertNull(buildRepliesSpec(emptyList(), MessageTextMode.Always, TestNotifyStrings))
    }

    @Test
    fun aSingleItemShowsItsOwnTitleAndExcerpt() {
        val spec = spec(1, MessageTextMode.Always)
        assertEquals("Nowy komentarz od @u1", spec.title)
        assertEquals("Treść 1", spec.text)
        assertTrue(spec.lines.isEmpty())
        assertEquals(NotificationIds.CHANNEL_REPLIES, spec.channel)
        assertEquals(PendingIntentSpec.openReplies(), spec.contentIntent)
    }

    @Test
    fun severalItemsShowACountAndAtMostFiveTitles() {
        val spec = spec(8, MessageTextMode.Always)
        assertEquals("8 nowych odpowiedzi", spec.title)
        assertNull(spec.text)
        assertEquals(MAX_REPLY_LINES, spec.lines.size)
        assertEquals("Nowy komentarz od @u1", spec.lines.first())
    }

    @Test
    fun theDefaultModeIsPrivateWithAGenericPublicVersion() {
        val one = spec(1, MessageTextMode.HiddenOnLockScreen)
        assertEquals(NotificationVisibility.Private, one.visibility)
        assertEquals("Nowa odpowiedź", one.publicText)
        assertEquals("Nowe odpowiedzi", spec(3, MessageTextMode.HiddenOnLockScreen).publicText)
    }

    @Test
    fun alwaysIsPublicWithoutAPublicVersion() {
        val spec = spec(2, MessageTextMode.Always)
        assertEquals(NotificationVisibility.Public, spec.visibility)
        assertNull(spec.publicText)
    }

    @Test
    fun neverShowsOnlyTheGenericWordingInEveryState() {
        val one = spec(1, MessageTextMode.Never)
        assertEquals("Nowa odpowiedź", one.title)
        assertNull(one.text)
        val many = spec(4, MessageTextMode.Never)
        assertEquals("Nowe odpowiedzi", many.title)
        assertTrue(many.lines.isEmpty(), "who wrote to me stays private")
        assertEquals(NotificationVisibility.Private, many.visibility)
    }

    @Test
    fun theSpecAndItsItemsNeverPrintTheirWords() {
        assertEquals("RepliesNotificationSpec(lines=5)", spec(8, MessageTextMode.Always).toString())
        assertEquals("ReplyItem", items(1).single().toString())
    }

    private fun reply(target: NotificationTarget?) = ReplyItem("Nowy komentarz od @u", "Treść", target)

    @Test
    fun aSingleReplyOpensItsPostDirectly() {
        val spec = assertNotNull(buildRepliesSpec(listOf(reply(NotificationTarget.Post("moj-wpis"))), MessageTextMode.Always, TestNotifyStrings))
        assertEquals(PendingIntentSpec.openPost("moj-wpis"), spec.contentIntent)
    }

    @Test
    fun theGenericTextModeStillOpensThePost() {
        val spec = assertNotNull(buildRepliesSpec(listOf(reply(NotificationTarget.Post("moj-wpis"))), MessageTextMode.Never, TestNotifyStrings))
        assertEquals(PendingIntentSpec.openPost("moj-wpis"), spec.contentIntent)
    }

    @Test
    fun aSingleReplyWithNoUsableTargetOpensTheList() {
        for (target in listOf(null, NotificationTarget.NotificationsList, NotificationTarget.Post("a/../b"))) {
            val spec = assertNotNull(buildRepliesSpec(listOf(reply(target)), MessageTextMode.Always, TestNotifyStrings))
            assertEquals(PendingIntentSpec.openReplies(), spec.contentIntent)
        }
    }

    @Test
    fun severalRepliesOpenTheListNotOneOfThem() {
        val two = listOf(reply(NotificationTarget.Post("a-wpis")), reply(NotificationTarget.Post("b-wpis")))
        assertEquals(PendingIntentSpec.openReplies(), assertNotNull(buildRepliesSpec(two, MessageTextMode.Always, TestNotifyStrings)).contentIntent)
    }
}
