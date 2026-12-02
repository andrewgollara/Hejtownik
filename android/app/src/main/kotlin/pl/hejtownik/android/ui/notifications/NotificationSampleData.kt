package pl.hejtownik.android.ui.notifications

import pl.hejtownik.android.feed.FeedLoadState
import pl.hejtownik.android.notifications.NotificationDay
import pl.hejtownik.android.notifications.NotificationItem
import pl.hejtownik.android.notifications.NotificationKind
import pl.hejtownik.android.notifications.NotificationTarget
import pl.hejtownik.android.notifications.NotificationsUiState
import kotlin.time.Instant

internal object NotificationSampleData {
    private val epoch = Instant.fromEpochMilliseconds(0)

    private fun row(
        id: String,
        kind: NotificationKind,
        sender: String?,
        title: String,
        excerpt: String?,
        unread: Boolean,
        time: String,
        day: NotificationDay,
        target: NotificationTarget? = NotificationTarget.Post("wpis"),
        groupCount: Int = 1,
    ) = NotificationItem(
        id = id, kind = kind, title = title, excerpt = excerpt, unread = unread, timeLabel = time, createdAt = epoch, target = target,
        senderName = sender, senderAvatarUrl = null, groupCount = groupCount, day = day,
    )

    val items: List<NotificationItem> = listOf(
        row("1", NotificationKind.Comment, "kasia", "Nowy komentarz od @kasia", "Świetny wpis, dzięki za podzielenie się tym z nami!", true, "5 min temu", NotificationDay.Today),
        row("2", NotificationKind.Like, "jan_kowalski", "Nowe polubienie od @jan_kowalski", null, true, "1 godz. temu", NotificationDay.Today, groupCount = 3),
        row("3", NotificationKind.Mention, "marek", "Wzmianka o Tobie od @marek", "@ty zobacz, to chyba rozwiązuje problem z początku tygodnia", false, "3 godz. temu", NotificationDay.Today),
        row("4", NotificationKind.Follow, "ola", "Nowy obserwujący: @ola", null, false, "wczoraj", NotificationDay.Yesterday, NotificationTarget.Profile("ola")),
        row(
            "5", NotificationKind.Comment, "piotr", "Nowy komentarz od @piotr",
            "Nie zgodzę się z tym w całości, bo w praktyce wygląda to zupełnie inaczej, a przykłady z komentarzy pokazują coś innego.",
            false, "wczoraj", NotificationDay.Yesterday,
        ),
        row("6", NotificationKind.Other, null, "Nowe powiadomienie", null, true, "3 dni temu", NotificationDay.Earlier, target = null),
        row("7", NotificationKind.Like, "ewa", "Nowe polubienie od @ewa", null, false, "5 dni temu", NotificationDay.Earlier),
    )

    val state = NotificationsUiState(loggedIn = true, items = items, loadState = FeedLoadState.Content, endReached = true)
}
