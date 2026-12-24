package pl.hejtownik.android.messages.notify

import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import pl.hejtownik.android.MainActivity
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class QuestNotificationAdapterTest {

    private lateinit var context: Context
    private lateinit var manager: NotificationManager
    private lateinit var adapter: QuestNotificationAdapter

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        adapter = QuestNotificationAdapter(context, NotificationChannels(context), PendingIntents(context))
    }

    private fun posted(id: Int): Notification? = manager.activeNotifications.firstOrNull { it.id == id }?.notification

    private fun Notification.title() = extras.getCharSequence(Notification.EXTRA_TITLE).toString()
    private fun Notification.text() = extras.getCharSequence(Notification.EXTRA_TEXT).toString()

    @Test
    fun theOfferReminderIsOneQuietNotificationWithFixedWords() {
        adapter.offerReady()
        val n = assertNotNull(posted(NotificationIds.QUEST_OFFER_ID))
        assertEquals("Możesz rozpocząć kolejne wyzwanie", n.title())
        assertEquals("Otwórz aplikację i rozpocznij je sam, jeśli chcesz. Nic nie zacznie się samo.", n.text())
        assertEquals(NotificationIds.CHANNEL_QUESTS, n.channelId)
        assertEquals(Notification.CATEGORY_REMINDER, n.category)
        assertEquals(Notification.VISIBILITY_PRIVATE, n.visibility, "nothing of it on a lock screen")
        assertTrue(n.flags and Notification.FLAG_AUTO_CANCEL != 0)
        assertTrue(n.flags and Notification.FLAG_ONLY_ALERT_ONCE != 0)
        assertEquals(0, n.actions?.size ?: 0, "no button: nothing is started or liked from a notification")
        assertNull(n.fullScreenIntent)
    }

    @Test
    fun theEndingReminderHasItsOwnIdAndWords() {
        adapter.endingSoon()
        val n = assertNotNull(posted(NotificationIds.QUEST_ENDING_ID))
        assertEquals("Wyzwanie kończy się za około 3 godziny", n.title())
        assertTrue("Pioruny dajesz sam" in n.text(), n.text())
        assertNull(posted(NotificationIds.QUEST_OFFER_ID))
    }

    @Test
    fun aTapOnlyOpensTheAppThroughItsOwnActivityAndCarriesNothing() {
        adapter.offerReady()
        val n = assertNotNull(posted(NotificationIds.QUEST_OFFER_ID))
        val intent = shadowOf(assertNotNull(n.contentIntent)).savedIntent
        assertEquals(MainActivity::class.java.name, intent.component?.className)
        assertNull(intent.extras?.keySet()?.takeIf { it.isNotEmpty() }, "no extra: the exported activity learns nothing from it")
        assertTrue(shadowOf(n.contentIntent).isActivity)
    }

    @Test
    fun theChannelIsCreatedAtDefaultImportanceWithPolishWords() {
        adapter.offerReady()
        val channel = assertNotNull(manager.getNotificationChannel(NotificationIds.CHANNEL_QUESTS))
        assertEquals(NotificationManager.IMPORTANCE_DEFAULT, channel.importance)
        assertEquals("Przypomnienia o wyzwaniach", channel.name.toString())
    }

    @Test
    fun aNewReminderReplacesTheOldOneInsteadOfPilingUp() {
        adapter.offerReady()
        adapter.offerReady()
        assertEquals(1, manager.activeNotifications.count { it.id == NotificationIds.QUEST_OFFER_ID })
    }

    @Test
    fun cancelTakesDownOnlyItsOwnReminder() {
        adapter.offerReady()
        adapter.endingSoon()
        adapter.cancelOffer()
        assertNull(posted(NotificationIds.QUEST_OFFER_ID))
        assertNotNull(posted(NotificationIds.QUEST_ENDING_ID))
        adapter.cancelEnding()
        assertEquals(0, manager.activeNotifications.size)
    }

    @Test
    fun nothingIsPostedWhileTheSystemHasNotificationsOff() {
        shadowOf(manager).setNotificationsEnabled(false)
        adapter.offerReady()
        adapter.endingSoon()
        assertEquals(0, manager.activeNotifications.size)
    }
}
