package pl.hejtownik.android.ui.standing

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import pl.hejtownik.android.R
import pl.hejtownik.android.standing.AccountRecordsViewModel
import pl.hejtownik.android.standing.BanNotice
import pl.hejtownik.android.standing.RecordRowUi
import pl.hejtownik.android.standing.RecordsKind
import pl.hejtownik.android.standing.RecordsState
import pl.hejtownik.android.standing.WarningSheetState
import pl.hejtownik.android.standing.formatDay
import pl.hejtownik.android.ui.ShellSnackbarHost
import pl.hejtownik.android.ui.common.LoadingPanel
import pl.hejtownik.android.ui.feed.FeedErrorState
import pl.hejtownik.designsystem.component.HejtoDetailTopBar
import pl.hejtownik.designsystem.theme.MinTouchTarget
import java.time.ZoneId

@Composable
fun BanNoticeCard(notice: BanNotice, modifier: Modifier = Modifier) {
    val ends = notice.endsAt?.let { formatDay(it, ZoneId.systemDefault()) }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Polite }
            .padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = stringResource(R.string.ban_notice_title),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.error,
        )
        Text(
            text = if (ends != null) stringResource(R.string.ban_notice_until, ends) else stringResource(R.string.ban_notice_no_end),
            style = MaterialTheme.typography.bodyMedium,
        )
        notice.reason?.let { Text(text = stringResource(R.string.ban_notice_reason, it), style = MaterialTheme.typography.bodyMedium) }
    }
}

@Composable
fun AccountRecordsScreen(
    kind: RecordsKind,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: AccountRecordsViewModel = koinViewModel(key = "records-${kind.name}", parameters = { parametersOf(kind) }),
    ban: BanNotice? = null,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val title = stringResource(if (kind == RecordsKind.Warnings) R.string.warnings_title else R.string.bans_title)
    Scaffold(
        modifier = modifier,
        topBar = { HejtoDetailTopBar(title = title, onBack = onBack) },
        snackbarHost = { ShellSnackbarHost() },
    ) { innerPadding ->
        AccountRecordsContent(kind, state, ban, viewModel::retry, viewModel::loadMore, Modifier.padding(innerPadding))
    }
}

@Composable
fun AccountRecordsContent(
    kind: RecordsKind,
    state: RecordsState,
    ban: BanNotice?,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    when (state) {
        RecordsState.Loading -> LoadingPanel(stringResource(R.string.records_loading), modifier)
        RecordsState.LoggedOut -> Box(modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.TopCenter) {
            Text(stringResource(R.string.records_logged_out), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
        }
        is RecordsState.Failed -> Box(modifier.fillMaxSize()) {
            FeedErrorState(kind = state.kind, onRetry = onRetry, modifier = Modifier.align(Alignment.TopCenter))
        }
        is RecordsState.Content -> LazyColumn(modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 8.dp)) {
            if (ban != null) item(key = "#ban") { BanNoticeCard(ban) }
            if (state.rows.isEmpty()) {
                item(key = "#empty") {
                    Text(
                        text = stringResource(if (kind == RecordsKind.Warnings) R.string.warnings_empty else R.string.bans_empty),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.padding(vertical = 24.dp).semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
            }
            items(items = state.rows, key = { it.id }) { row -> RecordRow(kind, row) }
            if (state.hasMore) {
                item(key = "#more") {
                    Column(Modifier.fillMaxWidth().padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        if (state.moreFailed) Text(stringResource(R.string.records_more_failed), style = MaterialTheme.typography.bodySmall)
                        TextButton(onClick = onLoadMore, enabled = !state.loadingMore, modifier = Modifier.heightIn(min = MinTouchTarget)) {
                            Text(stringResource(R.string.records_more))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RecordRow(kind: RecordsKind, row: RecordRowUi) {
    Column(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        val head = when (kind) {
            RecordsKind.Warnings -> listOfNotNull(
                row.by?.let { stringResource(R.string.warning_row_from, it) } ?: stringResource(R.string.warning_row_title),
                row.day,
            ).joinToString(" · ")
            RecordsKind.Bans -> listOfNotNull(
                stringResource(if (row.active) R.string.ban_row_active else R.string.ban_row_over),
                row.day,
            ).joinToString(" · ")
        }
        Text(head, style = MaterialTheme.typography.titleSmall)
        row.reason?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
        row.note?.let { Text(stringResource(R.string.ban_row_note, it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        if (kind == RecordsKind.Bans) {
            Text(
                text = row.endsAtDay?.let { stringResource(R.string.ban_row_until, it) } ?: stringResource(R.string.ban_row_no_end),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WarningSheet(state: WarningSheetState, onDismiss: () -> Unit, onRetry: () -> Unit) {
    if (state == WarningSheetState.Hidden) return
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {

        Column(
            Modifier.fillMaxWidth().navigationBarsPadding().heightIn(min = 200.dp).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when (state) {
                WarningSheetState.Hidden -> Unit
                WarningSheetState.Loading -> LoadingPanel(stringResource(R.string.warning_loading), Modifier.heightIn(min = 120.dp))
                is WarningSheetState.Failed -> FeedErrorState(kind = state.kind, onRetry = onRetry)
                is WarningSheetState.Loaded -> {
                    val w = state.warning
                    val title = when {
                        w.author != null && w.day != null -> stringResource(R.string.warning_sheet_title, w.author, w.day)
                        w.author != null -> stringResource(R.string.warning_row_from, w.author)
                        w.day != null -> stringResource(R.string.warning_sheet_title_no_author, w.day)
                        else -> stringResource(R.string.warning_row_title)
                    }
                    Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
                    Text(w.reason ?: stringResource(R.string.warning_no_reason), style = MaterialTheme.typography.bodyLarge)
                }
            }
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = MinTouchTarget).align(Alignment.End)) {
                Text(stringResource(R.string.warning_close))
            }
        }
    }
}
