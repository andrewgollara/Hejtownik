package pl.hejtownik.android.ui.drafts

import androidx.compose.foundation.clickable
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.viewmodel.koinViewModel
import pl.hejtownik.android.R
import pl.hejtownik.android.drafts.DraftsUiState
import pl.hejtownik.android.drafts.DraftsViewModel
import pl.hejtownik.android.editor.DraftKind
import pl.hejtownik.android.editor.DraftRow
import pl.hejtownik.android.editor.readableSlug
import pl.hejtownik.android.feed.RelativeTimeStrings
import pl.hejtownik.android.feed.ResourceFeedStrings
import pl.hejtownik.android.feed.formatRelativeTime
import pl.hejtownik.android.ui.ShellSnackbarHost
import pl.hejtownik.android.ui.feed.LoginRequiredState
import pl.hejtownik.designsystem.component.HejtoDetailTopBar
import pl.hejtownik.designsystem.component.HejtoState
import pl.hejtownik.designsystem.component.HejtoStateKind
import pl.hejtownik.designsystem.icon.HejtoIcons
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.MinTouchTarget
import java.time.ZoneId
import kotlin.time.Instant

class DraftsActions(
    val onBack: () -> Unit = {},
    val onOpen: (DraftRow) -> Unit = {},
    val onDelete: (String) -> Unit = {},
    val onAskDeleteAll: () -> Unit = {},
    val onConfirmDeleteAll: () -> Unit = {},
    val onDismissDeleteAll: () -> Unit = {},
    val onLogin: () -> Unit = {},
)

@Composable
fun DraftsScreen(
    onBack: () -> Unit,
    onOpenNewPost: (slot: String) -> Unit,
    onOpenPost: (String) -> Unit,
    onOpenEdit: (String) -> Unit,
    onRequireLogin: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: DraftsViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LifecycleResumeEffect(viewModel) {
        viewModel.refresh()
        onPauseOrDispose { }
    }
    DraftsContent(
        state = state,
        actions = remember(viewModel, onBack, onOpenNewPost, onOpenPost, onOpenEdit, onRequireLogin) {
            DraftsActions(
                onBack = onBack,
                onOpen = { row ->
                    val slug = row.slug
                    when {
                        row.kind == DraftKind.NewPost -> row.postSlot?.let(onOpenNewPost)
                        slug == null -> Unit
                        row.kind == DraftKind.Comment -> onOpenPost(slug)
                        else -> onOpenEdit(slug)
                    }
                },
                onDelete = viewModel::delete,
                onAskDeleteAll = viewModel::askDeleteAll,
                onConfirmDeleteAll = viewModel::confirmDeleteAll,
                onDismissDeleteAll = viewModel::dismissDeleteAll,
                onLogin = onRequireLogin,
            )
        },
        modifier = modifier,
    )
}

@Composable
fun DraftsContent(
    state: DraftsUiState,
    actions: DraftsActions,
    modifier: Modifier = Modifier,
    times: RelativeTimeStrings = ResourceFeedStrings(LocalContext.current),
    zone: ZoneId = ZoneId.systemDefault(),
) {
    Scaffold(
        modifier = modifier,
        topBar = {
            HejtoDetailTopBar(
                title = stringResource(R.string.drafts_title),
                onBack = actions.onBack,
                actions = {
                    if (state.loggedIn && state.rows.isNotEmpty()) {
                        TextButton(onClick = actions.onAskDeleteAll, modifier = Modifier.heightIn(min = MinTouchTarget)) {
                            Text(stringResource(R.string.drafts_delete_all))
                        }
                    }
                },
            )
        },
        snackbarHost = { ShellSnackbarHost() },
    ) { inner ->
        Surface(Modifier.fillMaxSize().padding(inner)) {
            when {
                !state.loggedIn -> LoginRequiredState(message = stringResource(R.string.drafts_login_required), onLogin = actions.onLogin)
                state.rows.isEmpty() -> HejtoState(
                    kind = HejtoStateKind.Empty,
                    title = stringResource(R.string.drafts_empty_title),
                    body = stringResource(R.string.drafts_empty_body),
                )
                else -> DraftsList(state, actions, times, zone)
            }
        }
    }
    if (state.confirmDeleteAll) {
        AlertDialog(
            onDismissRequest = actions.onDismissDeleteAll,
            title = { Text(stringResource(R.string.drafts_delete_all_title)) },
            text = { Text(stringResource(R.string.drafts_delete_all_body)) },
            confirmButton = {
                TextButton(onClick = actions.onConfirmDeleteAll, modifier = Modifier.heightIn(min = MinTouchTarget)) { Text(stringResource(R.string.drafts_delete_all)) }
            },
            dismissButton = {
                TextButton(onClick = actions.onDismissDeleteAll, modifier = Modifier.heightIn(min = MinTouchTarget)) { Text(stringResource(R.string.drafts_delete_all_cancel)) }
            },
        )
    }
}

@Composable
private fun DraftsList(state: DraftsUiState, actions: DraftsActions, times: RelativeTimeStrings, zone: ZoneId) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = HejtoSpacing.l),
    ) {
        items(state.rows, key = { it.id }) { row ->
            DraftRowItem(row, age = row.age(state.now, times, zone), onOpen = { actions.onOpen(row) }, onDelete = { actions.onDelete(row.id) })
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
        item(key = "note") {
            Text(
                text = stringResource(R.string.drafts_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(HejtoSpacing.screenMargin),
            )
        }
    }
}

private fun DraftRow.age(now: Long, times: RelativeTimeStrings, zone: ZoneId): String =
    if (writtenAt <= 0L) "" else formatRelativeTime(Instant.fromEpochMilliseconds(writtenAt), Instant.fromEpochMilliseconds(now), zone, times)

@Composable
private fun DraftRow.title(): String = when (kind) {
    DraftKind.NewPost -> stringResource(R.string.drafts_kind_new_post)
    DraftKind.Comment -> stringResource(R.string.drafts_kind_comment, readableSlug(slug.orEmpty()))
    DraftKind.PostEdit -> stringResource(R.string.drafts_kind_edit, readableSlug(slug.orEmpty()))
}

@Composable
private fun DraftRowItem(row: DraftRow, age: String, onOpen: () -> Unit, onDelete: () -> Unit) {
    val title = row.title()
    val openLabel = stringResource(R.string.drafts_open_description)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(
            Modifier
                .weight(1f)
                .clickable(onClickLabel = openLabel, onClick = onOpen)
                .heightIn(min = MinTouchTarget)
                .padding(start = HejtoSpacing.screenMargin, top = HejtoSpacing.m, bottom = HejtoSpacing.m)
                .semantics(mergeDescendants = true) {},
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                text = row.preview.ifEmpty { stringResource(R.string.drafts_no_text) },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (age.isNotEmpty()) Text(age, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        IconButton(onClick = onDelete, modifier = Modifier.heightIn(min = MinTouchTarget)) {
            Icon(HejtoIcons.Close, contentDescription = stringResource(R.string.drafts_delete_description, title))
        }
    }
}
