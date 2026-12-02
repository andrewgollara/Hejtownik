package pl.hejtownik.android.standing

import pl.hejtownik.android.profile.cleanedOrNull
import pl.hejtownik.android.profile.clipText
import pl.hejtownik.core.model.Account
import pl.hejtownik.core.model.UserStatus
import pl.hejtownik.core.model.accountStatus
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.time.Instant

data class BanNotice(val endsAt: Instant?, val reason: String?) {
    override fun toString(): String = "BanNotice(endsAt=$endsAt)"
}

internal const val RECORD_TEXT_MAX_CHARS = 1_000

fun Account.toBanNotice(now: Instant): BanNotice? {
    val ban = activeBan?.takeIf { it.isActiveAt(now) }
    if (ban != null) {
        return BanNotice(endsAt = ban.expireAt, reason = ban.reason.cleanedOrNull()?.let { clipText(it, RECORD_TEXT_MAX_CHARS) })
    }
    return if (accountStatus == UserStatus.Banned && activeBan == null) BanNotice(endsAt = null, reason = null) else null
}

private val DayFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.forLanguageTag("pl"))

fun formatDay(instant: Instant, zone: ZoneId): String =
    DayFormat.format(java.time.Instant.ofEpochMilli(instant.toEpochMilliseconds()).atZone(zone))
