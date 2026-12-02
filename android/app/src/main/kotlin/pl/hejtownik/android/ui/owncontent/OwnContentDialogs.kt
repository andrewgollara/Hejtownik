package pl.hejtownik.android.ui.owncontent

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import pl.hejtownik.android.R
import pl.hejtownik.android.owncontent.DeleteTarget
import pl.hejtownik.android.owncontent.EditProblem
import pl.hejtownik.android.owncontent.PostEditUi
import pl.hejtownik.designsystem.theme.HejtoSpacing

@Composable
fun DeleteOwnContentDialog(target: DeleteTarget, deleting: Boolean, onConfirm: () -> Unit, onCancel: () -> Unit) {
    val isPost = target == DeleteTarget.ThePost
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(stringResource(if (isPost) R.string.own_delete_post_title else R.string.own_delete_comment_title)) },
        text = { Text(stringResource(if (isPost) R.string.own_delete_post_body else R.string.own_delete_comment_body)) },
        confirmButton = {

            TextButton(onClick = onConfirm, enabled = !deleting) {
                Text(
                    text = stringResource(if (deleting) R.string.own_delete_working else R.string.own_delete_confirm),
                    color = MaterialTheme.colorScheme.error,
                )
            }
        },
        dismissButton = { TextButton(onClick = onCancel, enabled = !deleting) { Text(stringResource(R.string.own_cancel)) } },
    )
}

@Composable
fun EditPostDialog(
    edit: PostEditUi,
    onTitleChange: (String) -> Unit,
    onTextChange: (String) -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(stringResource(R.string.own_edit_post_title)) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(HejtoSpacing.s),
            ) {
                if (edit.title != null) {
                    OutlinedTextField(
                        value = edit.title,
                        onValueChange = onTitleChange,
                        label = { Text(stringResource(R.string.own_edit_title_label)) },
                        singleLine = true,
                        readOnly = edit.saving,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                OutlinedTextField(
                    value = edit.text,
                    onValueChange = onTextChange,
                    label = { Text(stringResource(R.string.own_edit_text_label)) },
                    readOnly = edit.saving,
                    minLines = 4,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    text = stringResource(R.string.own_edit_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                edit.problem?.let {
                    Text(
                        text = stringResource(it.messageRes),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = HejtoSpacing.xs),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onSave, enabled = edit.canSave) {
                Text(stringResource(if (edit.saving) R.string.own_edit_saving else R.string.own_edit_save))
            }
        },
        dismissButton = { TextButton(onClick = onCancel, enabled = !edit.saving) { Text(stringResource(R.string.own_cancel)) } },
    )
}

val EditProblem.messageRes: Int
    get() = when (this) {
        EditProblem.Network -> R.string.own_problem_network
        EditProblem.Busy -> R.string.own_problem_busy
        EditProblem.Server -> R.string.own_problem_server
        EditProblem.NotAllowed -> R.string.own_problem_not_allowed
        EditProblem.Gone -> R.string.own_problem_gone
        EditProblem.Invalid -> R.string.own_problem_invalid
    }
