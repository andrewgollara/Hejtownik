package pl.hejtownik.android.ui.commandcenter

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import pl.hejtownik.android.R
import pl.hejtownik.android.commandcenter.NewContentStream
import pl.hejtownik.android.commandcenter.StreamFilter
import pl.hejtownik.android.commandcenter.StreamRow
import pl.hejtownik.android.commandcenter.TileMode
import pl.hejtownik.android.commandcenter.TileView
import pl.hejtownik.android.commandcenter.streamWidgetView
import pl.hejtownik.android.commandcenter.widgetView
import pl.hejtownik.core.livewatch.LivePhase
import pl.hejtownik.core.livewatch.SourceStatus
import pl.hejtownik.core.livewatch.source.LiveComment
import pl.hejtownik.core.livewatch.source.LiveFlags
import pl.hejtownik.core.livewatch.source.LivePost
import pl.hejtownik.core.livewatch.source.StreamState
import pl.hejtownik.designsystem.component.HejtoNewItemsPill
import pl.hejtownik.designsystem.icon.HejtoIcons
import pl.hejtownik.android.commandcenter.NeedsYou
import pl.hejtownik.android.commandcenter.handledKeyOf
import pl.hejtownik.designsystem.motion.LocalReducedMotion
import pl.hejtownik.designsystem.text.polishPluralString
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.MinTouchTarget
import kotlin.time.Duration
import kotlin.time.Instant

private const val STALE_ALPHA = 0.6f
private const val HANDLED_ALPHA = 0.6f

internal val StreamFilterSaver = listSaver<StreamFilter, Boolean>(save = { listOf(it.posts, it.comments, it.flaggedOnly) }, restore = { StreamFilter(it[0], it[1], it[2]) })
private const val SPOKEN_TEXT_MAX = 100

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun NewContentStreamWidget(
    posts: StreamState<LivePost>,
    comments: StreamState<LiveComment>,
    postsSource: SourceStatus?,
    commentsSource: SourceStatus?,
    phase: LivePhase,
    now: Instant,
    links: CommandCenterLinks,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    filter: StreamFilter? = null,
    onFilter: (StreamFilter) -> Unit = {},
) {
    val postsView = postsSource?.let { widgetView(posts.updatedAt != null, it, now, phase) } ?: TileView(if (posts.updatedAt != null) TileMode.Normal else TileMode.Loading, null, null)
    val commentsView = commentsSource?.let { widgetView(comments.updatedAt != null, it, now, phase) } ?: TileView(if (comments.updatedAt != null) TileMode.Normal else TileMode.Loading, null, null)
    val widget = streamWidgetView(postsView, commentsView)
    if (widget.mode == TileMode.Hidden) return

    var ownFilter by rememberSaveable(stateSaver = StreamFilterSaver) { mutableStateOf(StreamFilter()) }
    val hoisted = filter != null
    val activeFilter = filter ?: ownFilter
    val changeFilter: (StreamFilter) -> Unit = { if (hoisted) onFilter(it) else ownFilter = it }
    val marks = LocalPanelMarks.current
    val markActions = LocalPanelMarkActions.current
    var shown by remember { mutableStateOf(emptyList<String>()) }
    val postItems = if (widget.postsHidden) emptyList() else posts.items
    val commentItems = if (widget.commentsHidden) emptyList() else comments.items
    val latest = remember(postItems, commentItems, activeFilter) { NewContentStream.rows(postItems, commentItems, activeFilter) }
    val view = NewContentStream.view(latest, shown, marks.seen)
    val ready = widget.mode == TileMode.Normal || widget.mode == TileMode.Stale

    LaunchedEffect(activeFilter) { shown = emptyList() }
    if (ready) LaunchedEffect(view.shownKeys) { if (view.shownKeys != shown) shown = view.shownKeys }

    val title = stringResource(R.string.command_center_stream_title)
    val scope = rememberCoroutineScope()
    val listTop = remember { BringIntoViewRequester() }
    WidgetCard(modifier) {
        Row(Modifier.fillMaxWidth().heightIn(min = MinTouchTarget), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.s)) {
            Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f).semantics { heading() })
            if (ready) {
                HejtoNewItemsPill(
                    count = view.pending,
                    onClick = {
                        shown = NewContentStream.showNew(latest)
                        scope.launch { listTop.bringIntoView() }
                    },
                )
            }
        }
        if (!hoisted) StreamFilterChips(activeFilter, changeFilter)
        if (widget.commentsHidden) Note(stringResource(R.string.command_center_stream_comments_unavailable))
        if (widget.postsHidden) Note(stringResource(R.string.command_center_stream_posts_unavailable))
        when (widget.mode) {
            TileMode.Loading -> WidgetSkeleton(rows = 4, description = stringResource(R.string.command_center_stream_loading))
            TileMode.Error -> WidgetError(title, TileView(TileMode.Error, widget.age, widget.failure), onRetry)
            TileMode.Hidden -> Unit
            TileMode.Normal, TileMode.Stale -> {
                val stale = widget.mode == TileMode.Stale
                val missed = posts.missedAtLeast + comments.missedAtLeast
                if (view.rows.isEmpty()) {
                    Text(
                        stringResource(
                            when {
                                !activeFilter.posts && !activeFilter.comments -> R.string.command_center_stream_empty_filter
                                activeFilter.flaggedOnly -> R.string.command_center_stream_empty_flagged
                                else -> R.string.command_center_stream_empty
                            },
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = HejtoSpacing.s),
                    )
                } else {
                    val motion = if (LocalReducedMotion.current) Modifier else Modifier.animateContentSize()
                    SeenBar(unseen = view.rows.count { !marks.isSeen(it.key) }, onMarkAll = { markActions.onSeen(latest.map { it.key }) })
                    Column(Modifier.bringIntoViewRequester(listTop).then(motion).seenAfterDwell(view.rows.map { it.key }).alpha(if (stale) STALE_ALPHA else 1f)) {
                        view.rows.forEachIndexed { index, row ->
                            key(row.key) {
                                if (index > 0) HorizontalDivider()
                                StreamRowView(row, now, links)
                            }
                        }
                    }
                }
                if (missed > 0) Note(stringResource(R.string.command_center_stream_gap, missed))
                if (stale) StaleNote(widget.age)
            }
        }
    }
}

private fun String.spoken(): String = if (length <= SPOKEN_TEXT_MAX) this else take(SPOKEN_TEXT_MAX).trimEnd() + "…"

@Composable
private fun Note(text: String) {
    Text(text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
internal fun StreamFilterChips(filter: StreamFilter, onFilter: (StreamFilter) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.s)) {
        StreamChip(stringResource(R.string.command_center_stream_filter_posts), filter.posts) { onFilter(filter.togglePosts()) }
        StreamChip(stringResource(R.string.command_center_stream_filter_comments), filter.comments) { onFilter(filter.toggleComments()) }
        StreamChip(stringResource(R.string.command_center_stream_filter_flagged), filter.flaggedOnly) { onFilter(filter.toggleFlagged()) }
    }
}

@Composable
private fun StreamChip(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        modifier = Modifier.heightIn(min = MinTouchTarget),
        label = { Text(label) },
        leadingIcon = if (selected) ({ Icon(HejtoIcons.Check, contentDescription = null, modifier = Modifier.padding(0.dp)) }) else null,
    )
}

@Composable
private fun flagLabels(flags: LiveFlags, accent: Boolean): List<Pair<String, ChipTone>> = buildList {

    val urgent = if (accent) ChipTone.Bad else ChipTone.Neutral
    if (flags.deleted) add(stringResource(R.string.command_center_flag_deleted) to urgent)
    if (flags.pendingReports > 0) {
        add(
            polishPluralString(flags.pendingReports, R.string.command_center_flag_reports_one, R.string.command_center_flag_reports_few, R.string.command_center_flag_reports_many) to urgent,
        )
    }
    if (flags.explicitLanguage) add(stringResource(R.string.command_center_flag_explicit) to ChipTone.Notice)
    if (flags.nsfw) add(stringResource(R.string.command_center_flag_nsfw) to ChipTone.Notice)
    if (flags.controversial) add(stringResource(R.string.command_center_flag_controversial) to ChipTone.Notice)
    if (flags.warContent) add(stringResource(R.string.command_center_flag_war) to ChipTone.Notice)
    if (flags.automoderator) add(stringResource(R.string.command_center_flag_automoderator) to ChipTone.Neutral)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StreamRowView(row: StreamRow, now: Instant, links: CommandCenterLinks) {
    val kind = stringResource(if (row.isComment) R.string.command_center_stream_comment else R.string.command_center_stream_post)
    val age = (now - row.at).coerceAtLeast(Duration.ZERO)
    val text = if (row.isComment) row.excerpt else row.title.ifEmpty { row.excerpt }
    val marks = LocalPanelMarks.current
    val flags = flagLabels(row.flags, accent = NeedsYou.stream(row.key) in LocalNeedsYou.current)
    val handled = marks.isHandled(row.postSlug?.let { handledKeyOf(row.isComment, if (row.isComment) row.commentUuid.orEmpty() else it) })
    val unseen = !marks.isSeen(row.key)
    val sentence = buildString {
        append(stringResource(R.string.command_center_stream_row_sentence, kind, row.author, spokenAge(age), text.spoken()))
        if (flags.isNotEmpty()) append(" ").append(stringResource(R.string.command_center_stream_row_flags, flags.joinToString(", ") { it.first }))
        if (handled) append(" ").append(stringResource(R.string.command_center_handled_spoken))
        if (unseen) append(" ").append(stringResource(R.string.command_center_seen_new_spoken))
    }
    val open: (() -> Unit)? = row.postSlug?.let { slug -> if (row.isComment) row.commentUuid?.let { uuid -> { links.openComment(slug, uuid) } } else ({ links.openPost(slug) }) }
    val request = row.postSlug?.let { slug ->
        ModerateRequest(row.isComment, if (row.isComment) row.commentUuid.orEmpty() else slug, slug, row.author, row.flags.deleted)
    }?.takeIf { it.id.isNotEmpty() }
    Row(Modifier.fillMaxWidth().alpha(if (handled) HANDLED_ALPHA else 1f), verticalAlignment = Alignment.Top) {
        var body = Modifier.weight(1f)
        if (open != null) body = body.clickable(onClickLabel = stringResource(R.string.command_center_stream_open), role = Role.Button, onClick = open)
        Column(
            body.heightIn(min = MinTouchTarget).clearAndSetSemantics { contentDescription = sentence }.padding(vertical = HejtoSpacing.s),
            verticalArrangement = Arrangement.spacedBy(HejtoSpacing.xs),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.s), verticalAlignment = Alignment.CenterVertically) {
                Text(kind, style = MaterialTheme.typography.labelLarge)
                Text(row.author, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, modifier = Modifier.weight(1f, fill = false))
                Text(ageShort(age), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
            if (row.isComment && row.title.isNotEmpty()) {
                Text(stringResource(R.string.command_center_stream_under_post, row.title), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
            if (text.isNotEmpty()) Text(text, style = MaterialTheme.typography.bodyMedium, maxLines = 2)
            if (flags.isNotEmpty() || handled || unseen) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.xs), verticalArrangement = Arrangement.spacedBy(HejtoSpacing.xs)) {
                    if (unseen) LabelChip(stringResource(R.string.command_center_seen_new))
                    if (handled) LabelChip(stringResource(R.string.command_center_handled))
                    flags.forEach { (label, tone) -> LabelChip(label, tone) }
                }
            }
        }
        if (request != null && !handled && links.canModerate(request)) {
            val description = stringResource(if (row.isComment) R.string.command_center_stream_moderate_comment else R.string.command_center_stream_moderate_post)
            TextButton(onClick = { links.moderate(request) }, modifier = Modifier.heightIn(min = MinTouchTarget).semantics { contentDescription = description }) {
                Text(stringResource(R.string.command_center_stream_moderate))
            }
        }
    }
}
