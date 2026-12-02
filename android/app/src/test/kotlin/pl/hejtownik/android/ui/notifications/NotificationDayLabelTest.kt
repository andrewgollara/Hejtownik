package pl.hejtownik.android.ui.notifications

import pl.hejtownik.android.R
import pl.hejtownik.android.notifications.NotificationDay
import kotlin.test.Test
import kotlin.test.assertEquals

class NotificationDayLabelTest {

    private val names: Map<Int, String> = R.string::class.java.fields.associate { it.getInt(null) to it.name }

    @Test
    fun eachDayHasItsOwnHeader() {
        assertEquals(
            listOf("notifications_day_today", "notifications_day_yesterday", "notifications_day_earlier"),
            NotificationDay.entries.map { names.getValue(it.labelRes()) },
        )
    }

    @Test
    fun theHeadersAreInTheOrderTheyAreShown() {
        assertEquals(listOf(NotificationDay.Today, NotificationDay.Yesterday, NotificationDay.Earlier), NotificationDay.entries)
    }
}
