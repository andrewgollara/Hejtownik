package pl.hejtownik.android.ui

import androidx.annotation.StringRes
import pl.hejtownik.android.R
import pl.hejtownik.core.auth.LoginError
import pl.hejtownik.core.route.RouteMode
import pl.hejtownik.designsystem.text.PolishPlural
import pl.hejtownik.designsystem.text.PolishPluralForm
import kotlin.time.Duration

private const val MaxHintMinutes = 24 * 60

@StringRes
fun loginErrorMessageRes(error: LoginError): Int = when (error) {
    LoginError.InvalidCredentials -> R.string.login_error_invalid_credentials
    is LoginError.FlowChanged -> R.string.login_error_flow_changed
    LoginError.BotProtection -> R.string.login_error_bot_protection
    is LoginError.RateLimited -> when (val minutes = waitMinutes(error)) {
        null -> R.string.login_error_rate_limited
        else -> when (PolishPlural.form(minutes)) {
            PolishPluralForm.One -> R.string.login_error_rate_limited_minutes_one
            PolishPluralForm.Few -> R.string.login_error_rate_limited_minutes_few
            PolishPluralForm.Many -> R.string.login_error_rate_limited_minutes_many
        }
    }
    is LoginError.Network -> R.string.login_error_network
}

@StringRes
fun loginWebHeldNoteRes(error: LoginError, mode: RouteMode): Int? =
    if (error is LoginError.FlowChanged || error == LoginError.BotProtection) {
        when (mode) {
            RouteMode.Tor -> R.string.login_web_held_tor
            RouteMode.Proxy -> R.string.login_web_held_proxy
            RouteMode.Off, RouteMode.WireGuard -> null
        }
    } else {
        null
    }

fun loginErrorMinutes(error: LoginError): Int? = (error as? LoginError.RateLimited)?.let(::waitMinutes)

private fun waitMinutes(error: LoginError.RateLimited): Int? {
    val wait: Duration = error.retryAfter ?: return null
    if (!wait.isFinite() || !wait.isPositive()) return null
    val minutes = ((wait.inWholeSeconds + 59) / 60).coerceAtLeast(1)
    return if (minutes <= MaxHintMinutes) minutes.toInt() else null
}
