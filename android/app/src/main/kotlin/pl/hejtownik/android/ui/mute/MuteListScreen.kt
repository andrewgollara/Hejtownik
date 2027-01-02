package pl.hejtownik.android.ui.mute

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.viewmodel.koinViewModel
import pl.hejtownik.android.R
import pl.hejtownik.android.mute.HiddenPosts
import pl.hejtownik.android.mute.MuteEntries
import pl.hejtownik.android.mute.MuteNotice
import pl.hejtownik.android.mute.MuteSettingsState
import pl.hejtownik.android.mute.MuteSettingsViewModel
import pl.hejtownik.android.ui.ShellSnackbarHost
import pl.hejtownik.designsystem.component.HejtoDetailTopBar
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.MinTouchTarget

@Composable
fun MuteListScreen(onBack: () -> Unit, modifier: Modifier = Modifier, viewModel: MuteSettingsViewModel = koinViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    MuteListContent(
        state = state,
        onAdd = viewModel::add,
        onTyping = viewModel::dismissNotice,
        onRemove = viewModel::remove,
        onClear = viewModel::clear,
        onBack = onBack,
        onUnhide = viewModel::unhide,
        onClearHidden = viewModel::clearHidden,
        modifier = modifier,
    )
}

@Composable
fun MuteListContent(
    state: MuteSettingsState,
    onAdd: (String) -> Boolean,
    onTyping: () -> Unit,
    onRemove: (String) -> Unit,
    onClear: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onUnhide: (String) -> Unit = {},
    onClearHidden: () -> Unit = {},
) {
    var confirmingClearHidden by rememberSaveable { mutableStateOf(false) }
    var input by rememberSaveable { mutableStateOf("") }
    var confirmingClear by rememberSaveable { mutableStateOf(false) }
    val submit = { if (onAdd(input)) input = "" }
    Scaffold(
        modifier = modifier,
        topBar = { HejtoDetailTopBar(title = stringResource(R.string.mute_title), onBack = onBack) },
        snackbarHost = { ShellSnackbarHost() },
    ) { inner ->
        LazyColumn(
            modifier = Modifier.padding(inner).fillMaxSize(),
            contentPadding = PaddingValues(HejtoSpacing.screenMargin),
            verticalArrangement = Arrangement.spacedBy(HejtoSpacing.s),
        ) {
            item(key = "#note") {
                Text(stringResource(R.string.mute_note), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            item(key = "#input") {
                Column(verticalArrangement = Arrangement.spacedBy(HejtoSpacing.s)) {
                    OutlinedTextField(
                        value = input,
                        onValueChange = {
                            input = it
                            onTyping()
                        },
                        label = { Text(stringResource(R.string.mute_input_label)) },
                        singleLine = true,
                        isError = state.notice != null,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { submit() }),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    state.notice?.let { notice ->
                        Text(
                            text = stringResource(notice.messageRes()),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive },
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.m)) {
                        Button(onClick = submit, enabled = input.isNotBlank(), modifier = Modifier.heightIn(min = MinTouchTarget)) {
                            Text(stringResource(R.string.mute_add))
                        }
                        Text(
                            text = stringResource(R.string.mute_counter, state.entries.size.toString(), MuteEntries.MAX_ENTRIES.toString()),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            if (state.entries.isEmpty()) {
                item(key = "#empty") {
                    Text(
                        text = stringResource(R.string.mute_empty),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.padding(vertical = HejtoSpacing.l),
                    )
                }
            }
            items(items = state.entries, key = { it }) { entry -> EntryRow(entry, onRemove = { onRemove(entry) }) }
            if (state.entries.isNotEmpty()) {
                item(key = "#clear") {
                    OutlinedButton(onClick = { confirmingClear = true }, modifier = Modifier.heightIn(min = MinTouchTarget)) {
                        Text(stringResource(R.string.mute_clear))
                    }
                }
            }
            if (state.hidden.isNotEmpty()) {
                item(key = "#hidden-title") {
                    Text(
                        text = stringResource(R.string.mute_hidden_title),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(top = HejtoSpacing.l).semantics { heading() },
                    )
                }
                item(key = "#hidden-note") {
                    Text(stringResource(R.string.mute_hidden_note), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                item(key = "#hidden-counter") {
                    Text(
                        text = stringResource(R.string.mute_hidden_counter, state.hidden.size.toString(), HiddenPosts.MAX_SLUGS.toString()),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                items(items = state.hidden, key = { "#hidden:$it" }) { slug -> HiddenRow(slug, onShowAgain = { onUnhide(slug) }) }
                item(key = "#hidden-clear") {
                    OutlinedButton(onClick = { confirmingClearHidden = true }, modifier = Modifier.heightIn(min = MinTouchTarget)) {
                        Text(stringResource(R.string.mute_hidden_clear))
                    }
                }
            }
        }
    }
    if (confirmingClearHidden) {
        AlertDialog(
            onDismissRequest = { confirmingClearHidden = false },
            title = { Text(stringResource(R.string.mute_hidden_clear_title)) },
            text = { Text(stringResource(R.string.mute_hidden_clear_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmingClearHidden = false
                        onClearHidden()
                    },
                ) { Text(stringResource(R.string.mute_clear_confirm)) }
            },
            dismissButton = { TextButton(onClick = { confirmingClearHidden = false }) { Text(stringResource(R.string.mute_clear_cancel)) } },
        )
    }
    if (confirmingClear) {
        AlertDialog(
            onDismissRequest = { confirmingClear = false },
            title = { Text(stringResource(R.string.mute_clear_title)) },
            text = { Text(stringResource(R.string.mute_clear_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmingClear = false
                        onClear()
                    },
                ) { Text(stringResource(R.string.mute_clear_confirm)) }
            },
            dismissButton = { TextButton(onClick = { confirmingClear = false }) { Text(stringResource(R.string.mute_clear_cancel)) } },
        )
    }
}

@Composable
private fun HiddenRow(slug: String, onShowAgain: () -> Unit) {
    val description = stringResource(R.string.mute_hidden_show_again_for, slug)
    Row(Modifier.fillMaxWidth().heightIn(min = MinTouchTarget), verticalAlignment = Alignment.CenterVertically) {
        Text(slug, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        TextButton(onClick = onShowAgain, modifier = Modifier.heightIn(min = MinTouchTarget).semantics { contentDescription = description }) {
            Text(stringResource(R.string.mute_hidden_show_again))
        }
    }
}

@Composable
private fun EntryRow(entry: String, onRemove: () -> Unit) {
    val description = stringResource(R.string.mute_remove_for, entry)
    Row(Modifier.fillMaxWidth().heightIn(min = MinTouchTarget), verticalAlignment = Alignment.CenterVertically) {
        Text(entry, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        TextButton(onClick = onRemove, modifier = Modifier.heightIn(min = MinTouchTarget).semantics { contentDescription = description }) {
            Text(stringResource(R.string.mute_remove))
        }
    }
}

fun MuteNotice.messageRes(): Int = when (this) {
    MuteNotice.TooShort -> R.string.mute_error_short
    MuteNotice.TooLong -> R.string.mute_error_long
    MuteNotice.Invalid -> R.string.mute_error_invalid
    MuteNotice.Duplicate -> R.string.mute_error_duplicate
    MuteNotice.ListFull -> R.string.mute_error_full
}
