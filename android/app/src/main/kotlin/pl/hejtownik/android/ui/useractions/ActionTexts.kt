package pl.hejtownik.android.ui.useractions

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import pl.hejtownik.android.R
import pl.hejtownik.android.interact.FailureReason
import pl.hejtownik.android.useractions.ActionRefusal

@Composable
fun ActionRefusal.message(): String {
    val sentence = when {
        validation && serverText.isNotBlank() -> return stringResource(R.string.action_error_rejected, serverText)
        validation -> return stringResource(R.string.action_error_rejected_empty)
        notFound -> stringResource(R.string.action_error_not_found)
        else -> stringResource(
            when (reason) {
                FailureReason.Network -> R.string.action_error_network
                FailureReason.RateLimited -> R.string.action_error_rate_limited
                FailureReason.Server -> R.string.action_error_server
                FailureReason.Forbidden -> R.string.action_error_forbidden
                FailureReason.Other -> R.string.action_error_other
            },
        )
    }
    return if (serverText.isBlank()) sentence else sentence + " " + stringResource(R.string.action_error_server_said, serverText)
}
