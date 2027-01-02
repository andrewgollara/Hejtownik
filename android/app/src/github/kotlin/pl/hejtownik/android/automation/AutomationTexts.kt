package pl.hejtownik.android.automation

import androidx.annotation.StringRes
import pl.hejtownik.android.R
import pl.hejtownik.core.automation.StopReason

@StringRes
internal fun StopReason.phraseRes(): Int = when (this) {
    StopReason.SignedOut -> R.string.qa_reason_signed_out
    StopReason.Forbidden -> R.string.qa_reason_forbidden
    StopReason.TooManyRequests -> R.string.qa_reason_too_many
    StopReason.Challenge -> R.string.qa_reason_challenge
    StopReason.BanHint -> R.string.qa_reason_ban_hint
    StopReason.NoProgress -> R.string.qa_reason_no_progress
    StopReason.Refused -> R.string.qa_reason_refused
    StopReason.ServerErrors -> R.string.qa_reason_server_errors
    StopReason.RouteClosed -> R.string.qa_reason_route_closed
    StopReason.StateLost -> R.string.qa_reason_state_lost
    StopReason.Manual -> R.string.qa_reason_manual
}
