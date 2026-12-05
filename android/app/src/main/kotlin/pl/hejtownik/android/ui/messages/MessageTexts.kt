package pl.hejtownik.android.ui.messages

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.res.stringResource
import pl.hejtownik.android.R
import pl.hejtownik.android.messages.MessageText
import pl.hejtownik.android.newpost.UploadFailure
import pl.hejtownik.core.repo.MessagingProblem
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.MinTouchTarget

private const val REASON_MAX_CHARS = 200

@Composable
fun MessagingProblem.text(): String = when (this) {
    MessagingProblem.SignedOut -> stringResource(R.string.messages_problem_signed_out)
    MessagingProblem.NotAllowed -> stringResource(R.string.messages_problem_not_allowed)
    MessagingProblem.Missing -> stringResource(R.string.messages_problem_missing)
    is MessagingProblem.Invalid -> {
        val reason = MessageText.inline(fields.values.firstOrNull()?.firstOrNull() ?: detail, REASON_MAX_CHARS)
        if (reason.isEmpty()) stringResource(R.string.messages_problem_invalid_plain) else stringResource(R.string.messages_problem_invalid, reason)
    }
    is MessagingProblem.TooFast -> stringResource(R.string.messages_problem_too_fast)
    MessagingProblem.Offline -> stringResource(R.string.messages_problem_offline)
    MessagingProblem.Unavailable -> stringResource(R.string.messages_problem_unavailable)
    MessagingProblem.NoAccess -> stringResource(R.string.messages_problem_no_access)
}

@Composable
fun UploadFailure.text(): String = stringResource(
    when (this) {
        UploadFailure.Unreadable -> R.string.conversation_upload_unreadable
        UploadFailure.TooLarge -> R.string.conversation_upload_too_large
        UploadFailure.Network -> R.string.conversation_upload_network
        UploadFailure.Server -> R.string.conversation_upload_server
        UploadFailure.Rejected -> R.string.conversation_upload_rejected
        UploadFailure.Unconfirmed -> R.string.conversation_upload_unconfirmed
    },
)

@Composable
fun LinkConfirmDialog(host: String, internationalised: Boolean, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.link_confirm_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(HejtoSpacing.s)) {
                Text(stringResource(R.string.link_confirm_text, host))

                if (internationalised) Text(stringResource(R.string.link_confirm_idn_warning), color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm, modifier = Modifier.heightIn(min = MinTouchTarget)) { Text(stringResource(R.string.link_confirm_open)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = MinTouchTarget)) { Text(stringResource(R.string.messages_cancel)) }
        },
    )
}
