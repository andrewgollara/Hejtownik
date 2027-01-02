package pl.hejtownik.designsystem.component

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.delay
import pl.hejtownik.designsystem.R
import pl.hejtownik.designsystem.text.polishPluralString

@Composable
internal fun hejtoAgeShort(age: HejtoAge): String = stringResource(
    when (age.unit) {
        HejtoAgeUnit.Seconds -> R.string.ds_dv_age_s
        HejtoAgeUnit.Minutes -> R.string.ds_dv_age_min
        HejtoAgeUnit.Hours -> R.string.ds_dv_age_h
        HejtoAgeUnit.Days -> R.string.ds_dv_age_d
    },
    age.value.toString(),
)

@Composable
internal fun hejtoAgeSpokenAgo(age: HejtoAge): String = when (age.unit) {
    HejtoAgeUnit.Seconds -> polishPluralString(age.value, R.string.ds_dv_ago_seconds_one, R.string.ds_dv_ago_seconds_few, R.string.ds_dv_ago_seconds_many)
    HejtoAgeUnit.Minutes -> polishPluralString(age.value, R.string.ds_dv_ago_minutes_one, R.string.ds_dv_ago_minutes_few, R.string.ds_dv_ago_minutes_many)
    HejtoAgeUnit.Hours -> polishPluralString(age.value, R.string.ds_dv_ago_hours_one, R.string.ds_dv_ago_hours_few, R.string.ds_dv_ago_hours_many)
    HejtoAgeUnit.Days -> polishPluralString(age.value, R.string.ds_dv_ago_days_one, R.string.ds_dv_ago_days_few, R.string.ds_dv_ago_days_many)
}

@Composable
internal fun hejtoAgeSpokenFrom(age: HejtoAge): String = when (age.unit) {
    HejtoAgeUnit.Seconds -> polishPluralString(age.value, R.string.ds_dv_from_seconds_one, R.string.ds_dv_from_seconds_few, R.string.ds_dv_from_seconds_many)
    HejtoAgeUnit.Minutes -> polishPluralString(age.value, R.string.ds_dv_from_minutes_one, R.string.ds_dv_from_minutes_few, R.string.ds_dv_from_minutes_many)
    HejtoAgeUnit.Hours -> polishPluralString(age.value, R.string.ds_dv_from_hours_one, R.string.ds_dv_from_hours_few, R.string.ds_dv_from_hours_many)
    HejtoAgeUnit.Days -> polishPluralString(age.value, R.string.ds_dv_from_days_one, R.string.ds_dv_from_days_few, R.string.ds_dv_from_days_many)
}

@Composable
internal fun rememberTickingNow(nowMillis: () -> Long, resetKey: Any?, enabled: Boolean = true): Long {
    val clock by rememberUpdatedState(nowMillis)
    var now by remember { mutableLongStateOf(nowMillis()) }
    LaunchedEffect(resetKey, enabled) {
        now = clock()
        while (enabled) {
            delay(1000L)
            withFrameMillis { }
            now = clock()
        }
    }
    return now
}

class HejtoAnnouncementGate(private val intervalMillis: Long = HejtoAnnouncementIntervalMillis) {
    private var lastAt: Long? = null

    fun waitMillis(nowMillis: Long): Long = announcementDelayMillis(lastAt, nowMillis, intervalMillis)

    fun mark(nowMillis: Long) {
        lastAt = nowMillis
    }
}

val LocalHejtoAnnouncementGate = staticCompositionLocalOf<HejtoAnnouncementGate?> { null }

@Composable
fun rememberThrottledAnnouncement(text: String, intervalMillis: Long = HejtoAnnouncementIntervalMillis): String {
    var shown by remember { mutableStateOf(text) }
    var announcedAt by remember { mutableStateOf<Long?>(null) }
    val gate = LocalHejtoAnnouncementGate.current
    LaunchedEffect(text) {
        var now = withFrameMillis { it }
        if (text == shown) {
            if (announcedAt == null) announcedAt = now
            return@LaunchedEffect
        }
        while (true) {
            val wait = maxOf(announcementDelayMillis(announcedAt, now, intervalMillis), gate?.waitMillis(now) ?: 0L)
            if (wait <= 0L) break
            delay(wait)
            now = withFrameMillis { it }
        }
        gate?.mark(now)
        shown = text
        announcedAt = now
    }
    return shown
}
