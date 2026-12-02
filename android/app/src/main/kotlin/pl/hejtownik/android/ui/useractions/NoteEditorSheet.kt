@file:OptIn(ExperimentalMaterial3Api::class)

package pl.hejtownik.android.ui.useractions

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.PreviewFontScale
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import pl.hejtownik.android.R
import pl.hejtownik.android.profile.NoteEditorUi
import pl.hejtownik.core.repo.USER_NOTE_MAX_LENGTH
import pl.hejtownik.designsystem.component.HejtoSheetDefaults
import pl.hejtownik.designsystem.theme.HejtownikTheme
import pl.hejtownik.designsystem.theme.MinTouchTarget

@Composable
fun NoteEditorSheet(
    username: String,
    editor: NoteEditorUi,
    onDraft: (String) -> Unit,
    onSave: () -> Unit,
    onDelete: () -> Unit,
    onClose: () -> Unit,
) {

    val busy by rememberUpdatedState(editor.busy)
    val sheetState = rememberModalBottomSheetState(confirmValueChange = { it != SheetValue.Hidden || !busy })
    ModalBottomSheet(
        onDismissRequest = { if (!editor.busy) onClose() },
        sheetState = sheetState,
        containerColor = HejtoSheetDefaults.containerColor,
        tonalElevation = HejtoSheetDefaults.tonalElevation,
        scrimColor = HejtoSheetDefaults.scrimColor,
    ) {
        NoteEditorContent(username = username, editor = editor, onDraft = onDraft, onSave = onSave, onDelete = onDelete, onClose = onClose)
    }
}

@Composable
fun NoteEditorContent(
    username: String,
    editor: NoteEditorUi,
    onDraft: (String) -> Unit,
    onSave: () -> Unit,
    onDelete: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var askingToDelete by rememberSaveable { mutableStateOf(false) }
    val length = editor.draft.trim().length
    val tooLong = length > USER_NOTE_MAX_LENGTH
    Column(
        modifier = modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = stringResource(R.string.note_editor_title, username),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            text = stringResource(R.string.note_editor_private),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
            value = editor.draft,
            onValueChange = onDraft,
            enabled = !editor.busy,
            label = { Text(stringResource(R.string.note_editor_label)) },

            supportingText = { Text(stringResource(R.string.note_editor_counter, length, USER_NOTE_MAX_LENGTH)) },
            isError = tooLong,

            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Text, capitalization = KeyboardCapitalization.Sentences),
            minLines = 4,
            modifier = Modifier.fillMaxWidth(),
        )
        if (tooLong && editor.refusal == null) {

            Text(
                text = stringResource(R.string.note_editor_too_long, USER_NOTE_MAX_LENGTH),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        editor.refusal?.let { refusal ->
            Text(
                text = refusal.message(),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        Button(
            onClick = onSave,
            enabled = !editor.busy && editor.draft.isNotBlank() && !tooLong,
            modifier = Modifier.fillMaxWidth().heightIn(min = MinTouchTarget),
        ) {
            Text(stringResource(if (editor.busy) R.string.note_editor_busy else R.string.note_editor_save))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onClose, enabled = !editor.busy, modifier = Modifier.weight(1f).heightIn(min = MinTouchTarget)) {
                Text(stringResource(R.string.note_editor_cancel))
            }
            if (editor.hasNote) {
                OutlinedButton(onClick = { askingToDelete = true }, enabled = !editor.busy, modifier = Modifier.weight(1f).heightIn(min = MinTouchTarget)) {
                    Text(stringResource(R.string.note_editor_delete))
                }
            }
        }
    }
    if (askingToDelete) {
        AlertDialog(
            onDismissRequest = { askingToDelete = false },
            title = { Text(stringResource(R.string.note_delete_title)) },
            text = { Text(stringResource(R.string.note_delete_text, username)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        askingToDelete = false
                        onDelete()
                    },
                    modifier = Modifier.heightIn(min = MinTouchTarget),
                ) { Text(stringResource(R.string.note_delete_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { askingToDelete = false }, modifier = Modifier.heightIn(min = MinTouchTarget)) {
                    Text(stringResource(R.string.note_editor_cancel))
                }
            },
        )
    }
}

@PreviewLightDark
@PreviewFontScale
@Composable
private fun NoteEditorPreview() {
    HejtownikTheme(dynamicColor = false) {
        Surface {
            NoteEditorContent(
                username = "kasia_k",
                editor = NoteEditorUi(draft = "Poznana na zlocie w Gdańsku, poleca dobre kawiarnie.", hasNote = true),
                onDraft = {}, onSave = {}, onDelete = {}, onClose = {},
            )
        }
    }
}
