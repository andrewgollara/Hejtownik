package pl.hejtownik.android.notifications

import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

class UnreadFallbackTest {

    private fun rows(vararg unread: Boolean) = unread.mapIndexed { i, u ->
        testNotification(uuid = "n$i", readAt = if (u) null else Instant.parse("2026-10-04T11:30:00+02:00"), unreadCount = 0)
            .toItem(NotificationNow, ZoneId.of("Europe/Warsaw"), TestNotificationStrings)
    }

    @Test
    fun theNewestRowsUpToTheBadgeAreUnread() {
        assertEquals(listOf(true, true, false, false), withBadgeFallback(rows(false, false, false, false), 2).map { it.unread })
    }

    @Test
    fun neverMoreRowsThanTheBadgeNorThanThereAre() {
        assertEquals(listOf(true, true), withBadgeFallback(rows(false, false), 4).map { it.unread })
        assertEquals(listOf(true, false, false), withBadgeFallback(rows(false, false, false), 1).map { it.unread })
    }

    @Test
    fun rowsThatAlreadySayTheirStateAreTrustedAsTheyAre() {
        assertEquals(listOf(false, true, false), withBadgeFallback(rows(false, true, false), 3).map { it.unread })
        assertEquals(listOf(false, false), withBadgeFallback(rows(false, false), 0).map { it.unread })
    }
}
