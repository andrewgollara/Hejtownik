package pl.hejtownik.android.ui.commandcenter

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import pl.hejtownik.android.R
import pl.hejtownik.android.commandcenter.NeedsYou
import pl.hejtownik.android.commandcenter.TileMode
import pl.hejtownik.android.commandcenter.handledKeyOf
import pl.hejtownik.android.commandcenter.TileView
import pl.hejtownik.android.commandcenter.WatchActions
import pl.hejtownik.android.commandcenter.WatchFeedList
import pl.hejtownik.android.commandcenter.WatchPresence
import pl.hejtownik.android.commandcenter.WatchWidgetState
import pl.hejtownik.android.commandcenter.streamWidgetView
import pl.hejtownik.android.commandcenter.widgetView
import pl.hejtownik.core.livewatch.LivePhase
import pl.hejtownik.core.livewatch.SourceStatus
import pl.hejtownik.core.livewatch.hits.WatchCardView
import pl.hejtownik.core.livewatch.hits.WatchFeedItem
import pl.hejtownik.core.livewatch.hits.WatchSeriesView
import pl.hejtownik.core.watch.ContentKind
import pl.hejtownik.core.watch.WatchIntent
import pl.hejtownik.designsystem.component.HejtoNewItemsPill
import pl.hejtownik.designsystem.component.HejtoSeverityChip
import pl.hejtownik.designsystem.component.rememberThrottledAnnouncement
import pl.hejtownik.designsystem.text.polishPluralString
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.MinTouchTarget
import kotlin.time.Duration
import kotlin.time.Instant

private const val STALE_ALPHA = 0.6f
private const val HANDLED_ALPHA = 0.6f

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WatchFeedWidget(
    watch: WatchWidgetState,
    postsSource: SourceStatus?,
    commentsSource: SourceStatus?,
    postsLoaded: Boolean,
    commentsLoaded: Boolean,
    phase: LivePhase,
    paused: Boolean,
    now: Instant,
    links: CommandCenterLinks,
    actions: WatchActions,
    onOpenEditor: (() -> Unit)?,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (watch.presence == WatchPresence.Hidden) return
    val postsView = postsSource?.let { widgetView(postsLoaded, it, now, phase) } ?: TileView(if (postsLoaded) TileMode.Normal else TileMode.Loading, null, null)
    val commentsView = commentsSource?.let { widgetView(commentsLoaded, it, now, phase) } ?: TileView(if (commentsLoaded) TileMode.Normal else TileMode.Loading, null, null)
    val streams = streamWidgetView(postsView, commentsView)
    if (streams.mode == TileMode.Hidden) return

    AlertHaptics(watch.alertSerial, enabled = !paused)
    var expanded by remember { mutableStateOf(false) }
    var shown by remember { mutableStateOf(emptyList<String>()) }
    var opened by remember { mutableStateOf<String?>(null) }
    var member by remember { mutableStateOf<String?>(null) }
    val limit = if (expanded) WatchFeedList.EXPANDED else WatchFeedList.COLLAPSED
    val marks = LocalPanelMarks.current
    val markActions = LocalPanelMarkActions.current
    val view = remember(watch.items, shown, limit, marks.seen) { WatchFeedList.view(watch.items, shown, limit, marks.seen) }
    val ready = watch.presence == WatchPresence.Ready && (streams.mode == TileMode.Normal || streams.mode == TileMode.Stale)
    if (ready) LaunchedEffect(view.shownKeys) { if (view.shownKeys != shown) shown = view.shownKeys }

    val title = stringResource(R.string.command_center_watch_title)
    WidgetCard(modifier) {
        Row(Modifier.fillMaxWidth().heightIn(min = MinTouchTarget), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.s)) {
            Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f).semantics { heading() })
            if (ready) HejtoNewItemsPill(count = view.pending, onClick = { shown = WatchFeedList.showNew(watch.items, limit) })
            if (onOpenEditor != null && watch.presence != WatchPresence.Loading) {
                TextButton(onClick = onOpenEditor, modifier = Modifier.heightIn(min = MinTouchTarget)) { Text(stringResource(R.string.command_center_watch_list_link)) }
            }
        }
        when {
            watch.presence == WatchPresence.Loading -> WidgetSkeleton(rows = 2, description = stringResource(R.string.command_center_watch_loading))
            watch.presence == WatchPresence.NoList -> NoList(onOpenEditor)
            streams.mode == TileMode.Loading -> WidgetSkeleton(rows = 2, description = stringResource(R.string.command_center_watch_loading))
            streams.mode == TileMode.Error -> WidgetError(title, TileView(TileMode.Error, streams.age, streams.failure), onRetry)
            else -> {
                val stale = streams.mode == TileMode.Stale
                if (paused) Note(stringResource(R.string.command_center_watch_paused))
                if (view.rows.isEmpty()) {
                    Text(
                        stringResource(R.string.command_center_watch_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(vertical = HejtoSpacing.xs),
                    )
                } else {
                    SeenBar(unseen = view.rows.count { !marks.isSeen(it.key) }, onMarkAll = { markActions.onSeen(watch.items.map { it.key }) })
                    Column(Modifier.seenAfterDwell(view.rows.map { it.key }).alpha(if (stale) STALE_ALPHA else 1f)) {
                        view.rows.forEachIndexed { index, item ->
                            key(item.key) {
                                if (index > 0) HorizontalDivider()
                                WatchFeedRow(item, now) { opened = item.key; member = null }
                            }
                        }
                    }
                    if (watch.items.size > WatchFeedList.COLLAPSED) {
                        TextButton(
                            onClick = { expanded = !expanded; shown = emptyList() },
                            modifier = Modifier.heightIn(min = MinTouchTarget),
                        ) {
                            Text(if (expanded) stringResource(R.string.command_center_watch_show_less) else stringResource(R.string.command_center_watch_show_all, watch.items.size))
                        }
                    }
                }
                CheckedLine(watch.checked)
                if (stale) StaleNote(streams.age)
            }
        }
    }

    val item = opened?.let { id -> watch.items.firstOrNull { it.key == id } }
    val card = when (item) {
        is WatchCardView -> item
        is WatchSeriesView -> member?.let { id -> item.members.firstOrNull { it.key == id } }
        null -> null
    }
    val close = { opened = null; member = null }
    val gone = opened != null && item == null
    LaunchedEffect(gone) { if (gone) close() }
    if (item is WatchSeriesView && card == null) {
        WatchSeriesSheet(series = item, now = now, actions = actions, onOpenMember = { member = it }, onClose = close, links = links)
    } else if (card != null) {
        WatchMatchSheet(
            card = card,
            suggestions = watch.suggestions,
            now = now,
            links = links,
            actions = actions,
            onBackToSeries = if (item is WatchSeriesView) ({ member = null }) else null,
            onClose = close,
        )
    }
}

@Composable
private fun NoList(onOpenEditor: (() -> Unit)?) {
    Text(stringResource(R.string.command_center_watch_no_list), style = MaterialTheme.typography.bodyMedium)
    if (onOpenEditor != null) {
        Button(onClick = onOpenEditor, modifier = Modifier.heightIn(min = MinTouchTarget)) { Text(stringResource(R.string.command_center_watch_add_words)) }
    }
}

@Composable
private fun CheckedLine(checked: Int) {
    val text = if (checked <= 0) {
        stringResource(R.string.command_center_watch_checked_none)
    } else {
        polishPluralString(checked, R.string.command_center_watch_checked_one, R.string.command_center_watch_checked_few, R.string.command_center_watch_checked_many)
    }
    val announced = rememberThrottledAnnouncement(text)
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.clearAndSetSemantics {
            contentDescription = announced
            liveRegion = LiveRegionMode.Polite
        },
    )
}

@Composable
private fun Note(text: String) {
    Text(text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun AlertHaptics(serial: Long, enabled: Boolean) {
    val haptics = LocalHapticFeedback.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var seen by remember { mutableLongStateOf(serial) }
    LaunchedEffect(serial) {
        if (serial > seen && enabled && lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        }
        seen = serial
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WatchFeedRow(item: WatchFeedItem, now: Instant, onOpen: () -> Unit) {
    val age = (now - item.at).coerceAtLeast(Duration.ZERO)
    val marks = LocalPanelMarks.current
    val handled = item is WatchCardView && marks.isHandled(
        (if (item.kind == ContentKind.Comment) item.contentId else item.postSlug)?.takeIf { it.isNotEmpty() }?.let { handledKeyOf(item.kind == ContentKind.Comment, it) },
    )
    val unseen = !marks.isSeen(item.key)
    val sentence = buildString {
        append(
            when (item) {
                is WatchCardView -> cardSentence(item, age)
                is WatchSeriesView -> seriesSentence(item, age)
            },
        )
        if (handled) append(" ").append(stringResource(R.string.command_center_handled_spoken))
        if (unseen) append(" ").append(stringResource(R.string.command_center_seen_new_spoken))
    }
    Column(
        Modifier.fillMaxWidth().alpha(if (handled) HANDLED_ALPHA else 1f).heightIn(min = MinTouchTarget)
            .clickable(onClickLabel = stringResource(if (item is WatchSeriesView) R.string.command_center_watch_series_open else R.string.command_center_watch_sheet_title), role = Role.Button, onClick = onOpen)
            .clearAndSetSemantics { contentDescription = sentence }
            .padding(vertical = HejtoSpacing.s),
        verticalArrangement = Arrangement.spacedBy(HejtoSpacing.xs),
    ) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.s), verticalArrangement = Arrangement.spacedBy(HejtoSpacing.xs), itemVerticalAlignment = Alignment.CenterVertically) {
            HejtoSeverityChip(item.severity.toChip(), calm = NeedsYou.watch(item.key) !in LocalNeedsYou.current)
            LabelChip(intentWord(item.intent), if (item.intent == WatchIntent.Act) ChipTone.Notice else ChipTone.Neutral)
            if (unseen) LabelChip(stringResource(R.string.command_center_seen_new))
            if (handled) LabelChip(stringResource(R.string.command_center_handled))
            when (item) {
                is WatchCardView -> {
                    Text(item.author.orEmpty(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                }
                is WatchSeriesView -> Text(
                    stringResource(R.string.command_center_watch_series, item.author, item.members.size),
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                )
            }
            Text(ageShort(age), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
        when (item) {
            is WatchCardView -> {
                SnippetText(item.snippet, maxLines = 3)
                if (item.reasons.size > 1) {
                    Text(
                        polishPluralString(item.reasons.size, R.string.command_center_watch_words_one, R.string.command_center_watch_words_few, R.string.command_center_watch_words_many),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            is WatchSeriesView -> Text(stringResource(R.string.command_center_watch_series_open), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun cardSentence(card: WatchCardView, age: Duration): String {
    val kind = stringResource(if (card.kind == ContentKind.Comment) R.string.command_center_stream_comment else R.string.command_center_stream_post)
    return buildString {
        append(stringResource(R.string.command_center_watch_row_sentence, severityWord(card.severity), intentWord(card.intent), kind, card.author.orEmpty(), spokenAge(age), card.snippet.text.spokenSnippet()))
        if (card.reasons.size > 1) append(" ").append(stringResource(R.string.command_center_watch_row_words, card.reasons.size))
    }
}

@Composable
private fun seriesSentence(series: WatchSeriesView, age: Duration): String = stringResource(
    R.string.command_center_watch_series_sentence,
    series.author,
    polishPluralString(series.members.size, R.string.command_center_watch_hits_one, R.string.command_center_watch_hits_few, R.string.command_center_watch_hits_many),
    spokenAge(age),
)
