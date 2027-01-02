package pl.hejtownik.android.ui.watch

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import pl.hejtownik.android.R
import pl.hejtownik.android.watch.WatchEditorUi
import pl.hejtownik.android.watch.WatchFilter
import pl.hejtownik.android.watch.WatchNotice
import pl.hejtownik.android.watch.WatchRow
import pl.hejtownik.core.watch.EntryKind
import pl.hejtownik.core.watch.WatchScope
import pl.hejtownik.designsystem.component.HejtoState
import pl.hejtownik.designsystem.component.HejtoStateAction
import pl.hejtownik.designsystem.component.HejtoStateKind
import pl.hejtownik.designsystem.icon.HejtoIcons
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.MinTouchTarget

class WatchListActions(
    val onAdd: () -> Unit = {},
    val onOpenEntry: (String) -> Unit = {},
    val onToggle: (String) -> Unit = {},
    val onFilter: (WatchFilter) -> Unit = {},
    val onTester: () -> Unit = {},
    val onIgnored: () -> Unit = {},
    val onStarter: () -> Unit = {},
    val onDismissNotice: () -> Unit = {},
)

@Composable
internal fun WatchListContent(ui: WatchEditorUi, actions: WatchListActions, modifier: Modifier = Modifier) {
    if (ui.total == 0) {
        LazyColumn(modifier.fillMaxWidth(), contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = HejtoSpacing.xl)) {
            item(key = "promise") { PromiseNote(Modifier.padding(HejtoSpacing.screenMargin)) }
            ui.notice?.let { item(key = "notice") { NoticeLine(it, actions.onDismissNotice) } }
            item(key = "empty") {
                HejtoState(
                    kind = HejtoStateKind.Empty,
                    title = stringResource(R.string.watch_empty_title),
                    body = stringResource(R.string.watch_empty_body),
                    action = {
                        Column(verticalArrangement = Arrangement.spacedBy(HejtoSpacing.s), horizontalAlignment = Alignment.CenterHorizontally) {
                            HejtoStateAction(stringResource(R.string.watch_empty_add), actions.onAdd)
                            OutlinedButton(onClick = actions.onStarter, modifier = Modifier.heightIn(min = MinTouchTarget)) {
                                Text(stringResource(R.string.watch_empty_starter))
                            }
                        }
                    },
                )
            }
            item(key = "ignored") { IgnoredLink(ui, actions) }
        }
        return
    }
    LazyColumn(modifier.fillMaxWidth(), contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = HejtoSpacing.xl)) {
        item(key = "promise") { PromiseNote(Modifier.padding(HejtoSpacing.screenMargin)) }
        ui.notice?.let { item(key = "notice") { NoticeLine(it, actions.onDismissNotice) } }
        if (ui.saveFailed) item(key = "not-kept") { WarningLine(stringResource(R.string.watch_not_kept), Modifier.padding(horizontal = HejtoSpacing.screenMargin)) }
        if (ui.skipped > 0) item(key = "skipped") { WarningLine(stringResource(R.string.watch_skipped_on_load, ui.skipped), Modifier.padding(horizontal = HejtoSpacing.screenMargin)) }
        item(key = "buttons") {
            @OptIn(ExperimentalLayoutApi::class)
            FlowRow(
                Modifier.fillMaxWidth().padding(horizontal = HejtoSpacing.screenMargin),
                horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.s),
                verticalArrangement = Arrangement.spacedBy(HejtoSpacing.s),
            ) {
                Button(onClick = actions.onAdd, modifier = Modifier.heightIn(min = MinTouchTarget)) {
                    Icon(HejtoIcons.Add, contentDescription = null)
                    Text(stringResource(R.string.watch_add), modifier = Modifier.padding(start = HejtoSpacing.xs))
                }
                OutlinedButton(onClick = actions.onTester, modifier = Modifier.heightIn(min = MinTouchTarget)) { Text(stringResource(R.string.watch_test)) }
            }
        }
        item(key = "filters") { Filters(ui, actions.onFilter) }
        if (ui.rows.isEmpty()) {
            item(key = "none") {
                Text(
                    stringResource(R.string.watch_filter_none),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(HejtoSpacing.screenMargin).semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
        }
        items(items = ui.rows, key = { it.id }) { row ->
            EntryRow(row, onOpen = { actions.onOpenEntry(row.id) }, onToggle = { actions.onToggle(row.id) })
            HorizontalDivider(Modifier.padding(horizontal = HejtoSpacing.screenMargin))
        }
        item(key = "ignored") { IgnoredLink(ui, actions) }
    }
}

@Composable
internal fun PromiseNote(modifier: Modifier = Modifier) {
    Surface(modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = MaterialTheme.shapes.medium) {
        Row(Modifier.padding(HejtoSpacing.m), horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.m), verticalAlignment = Alignment.Top) {
            Icon(HejtoIcons.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Column(verticalArrangement = Arrangement.spacedBy(HejtoSpacing.xs)) {
                Text(stringResource(R.string.watch_note_readonly), style = MaterialTheme.typography.titleSmall)
                Text(stringResource(R.string.watch_note_private), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
internal fun NoticeLine(notice: WatchNotice, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().padding(horizontal = HejtoSpacing.screenMargin).semantics { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(notice.text(), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = MinTouchTarget)) { Text(stringResource(R.string.watch_ok)) }
    }
}

@Composable
internal fun WarningLine(text: String, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().padding(vertical = HejtoSpacing.xs),
        horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.s),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(HejtoIcons.Error, contentDescription = null, tint = MaterialTheme.colorScheme.error)
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error, modifier = Modifier.weight(1f))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Filters(ui: WatchEditorUi, onFilter: (WatchFilter) -> Unit) {
    FlowRow(
        Modifier.fillMaxWidth().padding(horizontal = HejtoSpacing.screenMargin, vertical = HejtoSpacing.s),
        horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.s),
    ) {
        for (filter in WatchFilter.entries) {
            val count = when (filter) {
                WatchFilter.All -> ui.total
                WatchFilter.Act -> ui.actCount
                WatchFilter.Watch -> ui.watchCount
            }
            FilterChip(
                selected = ui.filter == filter,
                onClick = { onFilter(filter) },
                label = { Text(stringResource(filter.labelRes(), count)) },
                modifier = Modifier.heightIn(min = MinTouchTarget),
            )
        }
    }
}

@Composable
private fun IgnoredLink(ui: WatchEditorUi, actions: WatchListActions) {
    val count = ui.ignoredAuthors.size + ui.ignoredPosts.size
    TextButton(
        onClick = actions.onIgnored,
        modifier = Modifier.padding(horizontal = HejtoSpacing.s, vertical = HejtoSpacing.s).heightIn(min = MinTouchTarget),
    ) {
        Text(stringResource(R.string.watch_ignored_link, count))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EntryRow(row: WatchRow, onOpen: () -> Unit, onToggle: () -> Unit, modifier: Modifier = Modifier) {
    val dim = if (row.enabled) 1f else 0.6f
    Row(
        modifier.fillMaxWidth().padding(start = HejtoSpacing.screenMargin),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            Modifier.weight(1f)
                .clickable(onClickLabel = stringResource(R.string.watch_row_edit), role = Role.Button, onClick = onOpen)
                .heightIn(min = MinTouchTarget)
                .padding(vertical = HejtoSpacing.s)
                .alpha(dim),
            verticalArrangement = Arrangement.spacedBy(HejtoSpacing.xs),
        ) {
            Text(row.text, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.s), verticalArrangement = Arrangement.spacedBy(HejtoSpacing.xs)) {
                IntentChip(row.intent)
                SeverityChip(row.severity)
            }
            Text(details(row), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            val until = row.snoozedUntil
            if (!row.enabled) {
                Text(stringResource(R.string.watch_row_disabled), style = MaterialTheme.typography.bodySmall)
            } else if (until != null) {
                Text(stringResource(R.string.watch_row_snoozed, formatUntil(until)), style = MaterialTheme.typography.bodySmall)
            }
        }
        val toggleName = stringResource(R.string.watch_row_toggle, row.text)
        Switch(
            checked = row.enabled,
            onCheckedChange = null,
            modifier = Modifier
                .heightIn(min = MinTouchTarget)
                .toggleable(value = row.enabled, role = Role.Switch, onValueChange = { onToggle() })
                .padding(horizontal = HejtoSpacing.m)
                .semantics { contentDescription = toggleName },
        )
    }
}

@Composable
private fun details(row: WatchRow): String {
    val parts = buildList {
        if (row.kind != EntryKind.Word) add(stringResource(row.kind.labelRes()))
        if (row.kind != EntryKind.Domain) add(stringResource(row.match.labelRes()))
        if (row.scope != WatchScope.Both) add(stringResource(row.scope.labelRes()))
        if (row.hasExceptions) add(stringResource(R.string.watch_row_exceptions))
        if (row.hasNote) add(stringResource(R.string.watch_row_note))
    }
    return parts.joinToString(" · ")
}
