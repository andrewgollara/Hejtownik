package pl.hejtownik.android.settings

enum class MessageTextMode(val stored: String) {
    HiddenOnLockScreen("hidden"),
    Always("always"),
    Never("never"),
    ;

    companion object {
        fun fromStored(value: String?): MessageTextMode = entries.firstOrNull { it.stored == value } ?: HiddenOnLockScreen
    }
}

enum class PollInterval(val stored: String, val minutes: Int) {
    Quarter("15", 15),
    Half("30", 30),
    Hour("60", 60),
    TwoHours("120", 120),
    ;

    companion object {
        fun fromStored(value: String?): PollInterval = entries.firstOrNull { it.stored == value } ?: Quarter
    }
}

data class QuietHoursSetting(
    val enabled: Boolean = false,
    val fromMinute: Int = 22 * 60,
    val toMinute: Int = 7 * 60,
) {

    val crossesMidnight: Boolean get() = fromMinute > toMinute

    val isEmptyWindow: Boolean get() = fromMinute == toMinute

    companion object {
        const val MINUTES_PER_DAY = 24 * 60

        fun minuteOrDefault(value: Int?, fallback: Int): Int = value?.takeIf { it in 0 until MINUTES_PER_DAY } ?: fallback

        fun format(minute: Int): String {
            val safe = minuteOrDefault(minute, 0)
            return "${(safe / 60).toString().padStart(2, '0')}:${(safe % 60).toString().padStart(2, '0')}"
        }

        fun minuteOf(hour: Int, minute: Int): Int = (hour.coerceIn(0, 23) * 60 + minute.coerceIn(0, 59))
    }
}

data class MessagingSettings(
    val messagingEnabledByUser: Boolean = false,
    val repliesEnabled: Boolean = false,
    val onlyFromFollowed: Boolean = false,
    val quietHours: QuietHoursSetting = QuietHoursSetting(),
    val pollInterval: PollInterval = PollInterval.Quarter,
    val textMode: MessageTextMode = MessageTextMode.HiddenOnLockScreen,
    val bubblesEnabled: Boolean = false,
) {

    val anyKindOn: Boolean get() = messagingEnabledByUser || repliesEnabled
}
