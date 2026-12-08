package pl.hejtownik.android.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.viewmodel.koinViewModel
import pl.hejtownik.android.R
import pl.hejtownik.android.memorial.MEMORIAL_MAX_TEXTS
import pl.hejtownik.android.memorial.MEMORIAL_TEXT_MAX_LENGTH
import pl.hejtownik.android.memorial.MemorialRefusal
import pl.hejtownik.android.memorial.MemorialTexts
import pl.hejtownik.android.memorial.MemorialTextsUi
import pl.hejtownik.android.memorial.MemorialTextsViewModel
import pl.hejtownik.android.ui.ShellSnackbarHost
import pl.hejtownik.designsystem.component.HejtoDetailTopBar
import pl.hejtownik.designsystem.icon.HejtoIcons
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.HejtownikTheme
import pl.hejtownik.designsystem.theme.MinTouchTarget

@Composable
fun MemorialTextsScreen(onBack: () -> Unit, modifier: Modifier = Modifier, viewModel: MemorialTextsViewModel = koinViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    Scaffold(
        modifier = modifier,
        topBar = { HejtoDetailTopBar(title = stringResource(R.string.memorial_title), onBack = onBack) },
        snackbarHost = { ShellSnackbarHost() },
    ) { innerPadding ->
        MemorialTextsContent(
            state = state,
            onAdd = viewModel::add,
            onEdit = viewModel::edit,
            onDelete = viewModel::delete,
            onReset = viewModel::reset,
            onDismissRefusal = viewModel::dismissRefusal,
            modifier = Modifier.padding(innerPadding),
        )
    }
}

@Composable
fun MemorialTextsContent(
    state: MemorialTextsUi,
    onAdd: (String) -> Boolean,
    onEdit: (index: Int, text: String) -> Boolean,
    onDelete: (index: Int) -> Unit,
    onReset: () -> Unit,
    onDismissRefusal: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var draft by rememberSaveable { mutableStateOf("") }

    var editing by rememberSaveable { mutableStateOf(-1) }
    var editDraft by rememberSaveable { mutableStateOf("") }

    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = HejtoSpacing.screenMargin, vertical = HejtoSpacing.l),
        verticalArrangement = Arrangement.spacedBy(HejtoSpacing.s),
    ) {
        item(key = "#intro") {
            Text(
                text = stringResource(R.string.memorial_intro),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        item(key = "#add") {
            Column(verticalArrangement = Arrangement.spacedBy(HejtoSpacing.xs)) {
                OutlinedTextField(
                    value = draft,
                    onValueChange = {
                        draft = it.take(MEMORIAL_TEXT_MAX_LENGTH)
                        if (state.refusal != null) onDismissRefusal()
                    },
                    label = { Text(stringResource(R.string.memorial_add_label)) },
                    singleLine = true,
                    isError = state.refusal != null,
                    supportingText = {
                        Text(refusalText(state.refusal) ?: stringResource(R.string.memorial_count, state.texts.size.toString(), MEMORIAL_MAX_TEXTS.toString()))
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { if (onAdd(draft)) draft = "" }),
                    modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
                )
                Button(
                    onClick = { if (onAdd(draft)) draft = "" },
                    modifier = Modifier.heightIn(min = MinTouchTarget),
                ) { Text(stringResource(R.string.memorial_add)) }
            }
        }
        if (state.texts.isEmpty()) {
            item(key = "#empty") {
                Text(
                    text = stringResource(R.string.memorial_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = HejtoSpacing.m),
                )
            }
        }
        itemsIndexed(state.texts, key = { index, text -> "$index:$text" }) { index, text ->
            MemorialTextRow(
                text = text,
                onEdit = {
                    editing = index
                    editDraft = text
                },
                onDelete = { onDelete(index) },
            )
        }
        item(key = "#reset") {
            OutlinedButton(
                onClick = onReset,
                enabled = !state.isDefault,
                modifier = Modifier.heightIn(min = MinTouchTarget).padding(top = HejtoSpacing.m),
            ) { Text(stringResource(R.string.memorial_reset)) }
        }
    }

    if (editing in state.texts.indices) {
        AlertDialog(
            onDismissRequest = {
                editing = -1
                onDismissRefusal()
            },
            title = { Text(stringResource(R.string.memorial_edit_title)) },
            text = {
                OutlinedTextField(
                    value = editDraft,
                    onValueChange = {
                        editDraft = it.take(MEMORIAL_TEXT_MAX_LENGTH)
                        if (state.refusal != null) onDismissRefusal()
                    },
                    singleLine = true,
                    isError = state.refusal != null,
                    supportingText = { refusalText(state.refusal)?.let { Text(it) } },
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(

                    onClick = { if (onEdit(editing, editDraft)) editing = -1 },
                    modifier = Modifier.heightIn(min = MinTouchTarget),
                ) { Text(stringResource(R.string.memorial_save)) }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        editing = -1
                        onDismissRefusal()
                    },
                    modifier = Modifier.heightIn(min = MinTouchTarget),
                ) { Text(stringResource(R.string.memorial_cancel)) }
            },
        )
    }
}

@Composable
private fun MemorialTextRow(text: String, onEdit: () -> Unit, onDelete: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(text = text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        IconButton(onClick = onEdit, modifier = Modifier.size(MinTouchTarget)) {
            Icon(HejtoIcons.Edit, contentDescription = stringResource(R.string.memorial_edit_cd, text))
        }
        IconButton(onClick = onDelete, modifier = Modifier.size(MinTouchTarget)) {
            Icon(HejtoIcons.Close, contentDescription = stringResource(R.string.memorial_delete_cd, text))
        }
    }
}

@Composable
private fun refusalText(refusal: MemorialRefusal?): String? = when (refusal) {
    null -> null
    MemorialRefusal.Empty -> stringResource(R.string.memorial_refused_empty)
    MemorialRefusal.Duplicate -> stringResource(R.string.memorial_refused_duplicate)
    MemorialRefusal.TooMany -> stringResource(R.string.memorial_refused_too_many, MEMORIAL_MAX_TEXTS.toString())
}

@PreviewLightDark
@Composable
private fun MemorialTextsPreview() {
    HejtownikTheme(dynamicColor = false) {
        Surface {
            MemorialTextsContent(
                state = MemorialTextsUi(texts = MemorialTexts.Defaults, isDefault = true),
                onAdd = { true }, onEdit = { _, _ -> true }, onDelete = {}, onReset = {}, onDismissRefusal = {},
            )
        }
    }
}
