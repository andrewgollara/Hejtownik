package pl.hejtownik.android.messages

import pl.hejtownik.android.settings.QuietHoursSetting
import java.time.ZoneId
import kotlin.time.Instant

object QuietHours {
    fun isQuiet(setting: QuietHoursSetting, now: Instant, zone: ZoneId): Boolean {
        if (!setting.enabled) return false
        val local = java.time.Instant.ofEpochMilli(now.toEpochMilliseconds()).atZone(zone).toLocalTime()
        val minute = local.hour * 60 + local.minute
        val from = setting.fromMinute
        val to = setting.toMinute
        return when {
            from == to -> false
            from < to -> minute in from until to
            else -> minute >= from || minute < to
        }
    }
}
