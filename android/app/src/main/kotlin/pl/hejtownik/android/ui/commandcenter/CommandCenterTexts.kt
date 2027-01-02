package pl.hejtownik.android.ui.commandcenter

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import pl.hejtownik.android.R
import pl.hejtownik.core.livewatch.FailureKind
import pl.hejtownik.core.livewatch.Freshness
import pl.hejtownik.designsystem.component.HejtoAgeUnit
import pl.hejtownik.designsystem.component.HejtoFreshnessState
import pl.hejtownik.designsystem.component.hejtoAge
import kotlin.time.Duration
import java.time.Instant as JavaInstant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.time.Instant

internal fun Freshness.toDesignState(): HejtoFreshnessState = when (this) {
    Freshness.Live -> HejtoFreshnessState.Live
    Freshness.Calm -> HejtoFreshnessState.Calm
    Freshness.Stale -> HejtoFreshnessState.Stale
    Freshness.Offline -> HejtoFreshnessState.Offline
    Freshness.Paused -> HejtoFreshnessState.Paused
    Freshness.DayLimit -> HejtoFreshnessState.DailyLimit
    Freshness.SessionExpired -> HejtoFreshnessState.SessionExpired
}

@Composable
internal fun ageShort(age: Duration): String {
    val parsed = hejtoAge(age.inWholeMilliseconds)
    return stringResource(
        when (parsed.unit) {
            HejtoAgeUnit.Seconds -> R.string.command_center_age_s
            HejtoAgeUnit.Minutes -> R.string.command_center_age_min
            HejtoAgeUnit.Hours -> R.string.command_center_age_h
            HejtoAgeUnit.Days -> R.string.command_center_age_d
        },
        parsed.value,
    )
}

@Composable
internal fun failureText(failure: FailureKind?): String = stringResource(
    when (failure) {
        FailureKind.Offline -> R.string.command_center_error_offline
        FailureKind.RateLimited -> R.string.command_center_error_rate
        FailureKind.BadShape -> R.string.command_center_error_shape
        FailureKind.ServerError, null -> R.string.command_center_error_server
    },
)

private val clockFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss")

internal fun clockTime(at: Instant): String =
    clockFormat.format(JavaInstant.ofEpochMilli(at.toEpochMilliseconds()).atZone(ZoneId.systemDefault()))
