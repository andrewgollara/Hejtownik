package pl.hejtownik.android.messages.notify

import pl.hejtownik.android.messages.MessageCandidate
import pl.hejtownik.android.settings.MessageTextMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class BubbleSpecTest {

    private val candidate = MessageCandidate("c1", "m1", "anna_test", "Treść", Instant.parse("2026-11-17T11:00:00+01:00"))

    private fun spec(context: BubbleContext, mode: MessageTextMode = MessageTextMode.HiddenOnLockScreen) =
        assertNotNull(buildMessageSpec(candidate, mode, TestNotifyStrings, alreadyShown = false, bubbles = context))

    @Test
    fun aBubbleExistsOnlyFromApi30AndOnlyWithTheSettingOn() {
        for (sdk in listOf(28, 29)) assertNull(spec(BubbleContext(sdk, true)).bubble, "API $sdk has no usable bubbles")
        for (sdk in listOf(30, 31, 33, 36)) {
            assertNotNull(spec(BubbleContext(sdk, true)).bubble, "API $sdk with the switch on")
            assertNull(spec(BubbleContext(sdk, false)).bubble, "API $sdk with the switch off")
        }
        assertNull(spec(BubbleContext.Off).bubble, "the default is no bubble")
    }

    @Test
    fun theBubbleNeverOpensByItselfAndDoesNotHideTheNotification() {
        val bubble = assertNotNull(spec(BubbleContext(34, true)).bubble)
        assertFalse(bubble.autoExpand, "a bubble never pops open by itself")
        assertFalse(bubble.suppressNotification)
        assertTrue(bubble.desiredHeightDp > 0)
    }

    @Test
    fun theBubbleIntentIsTheMutableExplicitOneOfThisConversationAlone() {
        val bubble = assertNotNull(spec(BubbleContext(34, true)).bubble)
        assertEquals(PendingIntentSpec.bubble("c1"), bubble.intent)
        assertTrue(bubble.intent.mutable)
        assertEquals(PendingIntentTarget.ConversationActivity, bubble.intent.target)
        assertFalse(bubble.intent.filterEquals(assertNotNull(PendingIntentSpec.openConversation("c1"))), "not the content intent")
        assertEquals("ShortcutSpec(id=conv:c1)", spec(BubbleContext(34, true)).shortcut.toString())
    }

    @Test
    fun theBubbleAndItsShortcutComeTogetherOrNotAtAll() {
        for (sdk in listOf(28, 30, 34)) for (enabled in listOf(true, false)) {
            val s = spec(BubbleContext(sdk, enabled))
            assertEquals(s.bubble != null, s.shortcut != null, "API $sdk enabled=$enabled")
            assertEquals(s.shortcut?.id, s.bubble?.shortcutId)
        }
    }

    @Test
    fun withoutABubbleTheNotificationIsTheSameNotificationByConstruction() {
        for (mode in MessageTextMode.entries) {
            val plain = spec(BubbleContext.Off, mode)
            val bubbled = spec(BubbleContext(34, true), mode)
            assertEquals(plain.lineText, bubbled.lineText, "$mode")
            assertEquals(plain.visibility, bubbled.visibility)
            assertEquals(plain.publicText, bubbled.publicText)
            assertEquals(plain.tag, bubbled.tag)
            assertEquals(plain.channel, bubbled.channel)
            assertEquals(plain.group, bubbled.group)
            assertEquals(plain.contentIntent, bubbled.contentIntent)
            assertEquals(plain.actions.map { it.kind }, bubbled.actions.map { it.kind })
            assertNull(plain.shortcut)
        }
    }

    @Test
    fun anOddConversationIdBuildsNoBubbleAndNoNotification() {
        val odd = MessageCandidate("c1/x", "m1", "anna_test", "x", null)
        assertNull(buildMessageSpec(odd, MessageTextMode.Always, TestNotifyStrings, false, BubbleContext(34, true)))
    }

    @Test
    fun theBubbleSettingsLinkIsOfferedWhereBubblesExistAtAll() {
        assertFalse(BubblePolicy.available(29))
        assertTrue(BubblePolicy.available(30))
    }
}
