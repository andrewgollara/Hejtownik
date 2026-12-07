package pl.hejtownik.android.messages.notify

import pl.hejtownik.android.settings.MessagingSettings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BubbleDiagnosisTest {

    private val on = MessagingSettings(messagingEnabledByUser = true, bubblesEnabled = true)
    private val ok = SystemNotificationStatus(appAllowed = true, messagesChannelOn = true, bubblesAllowed = true)

    private fun link(sdk: Int = 34, settings: MessagingSettings = on, system: SystemNotificationStatus = ok) = BubbleDiagnosis.firstMissing(sdk, settings, system)

    @Test
    fun everythingOnIsReady() = assertEquals(BubbleLink.Ready, link())

    @Test
    fun androidBelow11HasNoBubblesAtAll() = assertEquals(BubbleLink.PlatformTooOld, link(sdk = 29))

    @Test
    fun theAppSwitchesComeFirstThenTheSystemOnes() {
        assertEquals(BubbleLink.MessagesOff, link(settings = on.copy(messagingEnabledByUser = false)))
        assertEquals(BubbleLink.BubblesSwitchOff, link(settings = on.copy(bubblesEnabled = false)))
        assertEquals(BubbleLink.NotificationsBlocked, link(system = ok.copy(appAllowed = false)))
        assertEquals(BubbleLink.ChannelOff, link(system = ok.copy(messagesChannelOn = false)))
        assertEquals(BubbleLink.SystemBubblesOff, link(system = ok.copy(bubblesAllowed = false)))
        assertEquals(BubbleLink.SystemBubblesSelectedOnly, link(system = ok.copy(bubblesSelectedOnly = true)))
    }

    @Test
    fun theSystemSayingNothingIsNotAMissingLink() = assertEquals(BubbleLink.Ready, link(system = ok.copy(bubblesAllowed = null)))

    @Test
    fun theTestBubbleIgnoresTheAppSwitchesButNotThePlatformOnes() {
        val test = { sdk: Int, s: SystemNotificationStatus -> BubbleDiagnosis.firstMissingForTest(sdk, s) }
        assertEquals(BubbleLink.Ready, test(34, ok))
        assertEquals(BubbleLink.NotificationsBlocked, test(34, ok.copy(appAllowed = false)))
        assertEquals(BubbleLink.PlatformTooOld, test(29, ok))
    }

    @Test
    fun onlyTheSystemLinksOfferTheSystemPage() {
        assertTrue(BubbleLink.SystemBubblesOff.opensSystemBubbleSettings)
        assertTrue(BubbleLink.SystemBubblesSelectedOnly.opensSystemBubbleSettings)
        assertTrue(BubbleLink.NotificationsBlocked.opensSystemNotificationSettings)
        assertTrue(BubbleLink.ChannelOff.opensSystemNotificationSettings)
        assertFalse(BubbleLink.Ready.opensSystemBubbleSettings)
    }

    @Test
    fun theTestBubbleIsACompleteBubbleOfAFixedLocalConversation() {
        val spec = assertNotNull(buildTestBubbleSpec(34, TestNotifyStrings))
        assertEquals(TEST_BUBBLE_CONVERSATION, spec.tag)
        assertNotNull(spec.bubble)
        assertEquals(spec.shortcut?.id, spec.bubble?.shortcutId)
        assertEquals(PendingIntentTarget.ConversationActivity, spec.bubble?.intent?.target)
        assertTrue(spec.actions.isEmpty(), "no reply and no mark-read: there is no conversation behind it")
        assertEquals(TestNotifyStrings.testBubbleLine, spec.lineText)
        assertEquals(NotificationIds.CHANNEL_MESSAGES, spec.channel)
    }

    @Test
    fun noTestBubbleBelowApi30() = assertNull(buildTestBubbleSpec(29, TestNotifyStrings))
}
