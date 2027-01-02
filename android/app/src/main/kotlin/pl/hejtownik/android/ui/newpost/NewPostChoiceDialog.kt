package pl.hejtownik.android.ui.newpost

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import pl.hejtownik.android.R
import pl.hejtownik.android.editor.NewPostEntry

@Composable
fun NewPostChoiceDialog(ask: NewPostEntry.Ask, onResume: () -> Unit, onStartOver: () -> Unit, onDismiss: () -> Unit) {
    val many = ask.count > 1
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (many) stringResource(R.string.new_post_choice_title_many, ask.count) else stringResource(R.string.new_post_choice_title_one)) },
        text = {
            Text(
                when {
                    ask.full -> stringResource(R.string.new_post_choice_body_full, ask.count)
                    many -> stringResource(R.string.new_post_choice_body_many)
                    else -> stringResource(R.string.new_post_choice_body_one)
                },
            )
        },
        confirmButton = { TextButton(onClick = onResume) { Text(stringResource(R.string.new_post_choice_resume)) } },
        dismissButton = {
            if (ask.full) {
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.new_post_choice_cancel)) }
            } else {
                TextButton(onClick = onStartOver) { Text(stringResource(R.string.new_post_choice_start_over)) }
            }
        },
    )
}
