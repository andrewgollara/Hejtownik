package pl.hejtownik.android.ui.commandcenter

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.window.SecureFlagPolicy
import pl.hejtownik.android.R
import pl.hejtownik.android.commandcenter.ExceptionOutcome
import pl.hejtownik.android.commandcenter.WatchActions
import pl.hejtownik.android.commandcenter.WatchSnooze
import pl.hejtownik.core.livewatch.hits.WatchCardView
import pl.hejtownik.core.livewatch.hits.WatchReason
import pl.hejtownik.core.livewatch.hits.WatchSeriesView
import pl.hejtownik.core.watch.ContentKind
import pl.hejtownik.core.watch.EntryKind
import pl.hejtownik.core.watch.WatchIntent
import pl.hejtownik.designsystem.component.HejtoSeverityChip
import pl.hejtownik.designsystem.component.HejtoSheetDefaults
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.MinTouchTarget
import java.time.ZoneId
import kotlin.time.Duration
import kotlin.time.Instant

private const val MAX_WORD_ROWS = 4

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WatchMatchSheet(
    card: WatchCardView,
    suggestions: Map<String, List<String>>,
    now: Instant,
    links: CommandCenterLinks,
    actions: WatchActions,
    onBackToSeries: (() -> Unit)?,
    onClose: () -> Unit,
    zone: ZoneId = ZoneId.systemDefault(),
) {
    ModalBottomSheet(
        onDismissRequest = onClose,
        containerColor = HejtoSheetDefaults.containerColor,
        tonalElevation = HejtoSheetDefaults.tonalElevation,
        scrimColor = HejtoSheetDefaults.scrimColor,
        properties = ModalBottomSheetProperties(securePolicy = SecureFlagPolicy.SecureOn),
    ) {
        WatchMatchSheetContent(card, suggestions, now, links, actions, onBackToSeries, onClose, zone)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WatchMatchSheetContent(
    card: WatchCardView,
    suggestions: Map<String, List<String>>,
    now: Instant,
    links: CommandCenterLinks,
    actions: WatchActions,
    onBackToSeries: (() -> Unit)?,
    onClose: () -> Unit,
    zone: ZoneId,
    modifier: Modifier = Modifier,
    falseAlarmOpen: Boolean = false,
) {
    var falseOpen by remember { mutableStateOf(falseAlarmOpen) }
    var outcome by remember { mutableStateOf<ExceptionOutcome?>(null) }
    val age = (now - card.at).coerceAtLeast(Duration.ZERO)
    val slug = card.postSlug
    val isComment = card.kind == ContentKind.Comment
    val open: (() -> Unit)? = slug?.let { if (isComment) ({ links.openComment(it, card.contentId) }) else ({ links.openPost(it) }) }
    val request = slug?.let { ModerateRequest(isComment, if (isComment) card.contentId else it, it, card.author.orEmpty(), deleted = card.deleted) }
        ?.takeIf { it.id.isNotEmpty() && links.canModerate(it) }
    Column(
        modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = HejtoSpacing.xl, vertical = HejtoSpacing.s),
        verticalArrangement = Arrangement.spacedBy(HejtoSpacing.m),
    ) {
        Text(stringResource(R.string.command_center_watch_sheet_title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
        FlowRow(horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.s), verticalArrangement = Arrangement.spacedBy(HejtoSpacing.xs), itemVerticalAlignment = Alignment.CenterVertically) {
            HejtoSeverityChip(card.severity.toChip())
            LabelChip(intentWord(card.intent), if (card.intent == WatchIntent.Act) ChipTone.Notice else ChipTone.Neutral)
            Text(stringResource(if (isComment) R.string.command_center_stream_comment else R.string.command_center_stream_post), style = MaterialTheme.typography.labelLarge)
            if (!card.author.isNullOrEmpty()) Text(card.author.orEmpty(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(ageShort(age), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        SectionTitle(R.string.command_center_watch_sheet_context)
        SnippetText(card.snippet)
        if (card.snippetInTitle) Text(stringResource(R.string.command_center_watch_sheet_in_title), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        SectionTitle(R.string.command_center_watch_sheet_why)
        card.reasons.take(MAX_WORD_ROWS).forEach { ReasonRow(it) }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.s), verticalArrangement = Arrangement.spacedBy(HejtoSpacing.s)) {
            if (open != null) {
                Button(onClick = { onClose(); open() }, modifier = Modifier.heightIn(min = MinTouchTarget)) { Text(stringResource(R.string.command_center_stream_open)) }
            }
            if (request != null) {
                val description = stringResource(if (isComment) R.string.command_center_stream_moderate_comment else R.string.command_center_stream_moderate_post)
                OutlinedButton(
                    onClick = { onClose(); links.moderate(request) },
                    modifier = Modifier.heightIn(min = MinTouchTarget).semantics { contentDescription = description },
                ) { Text(stringResource(R.string.command_center_stream_moderate)) }
            }
            AuthorProfileButton(card.author, links, onClose)
            if (onBackToSeries != null) {
                TextButton(onClick = onBackToSeries, modifier = Modifier.heightIn(min = MinTouchTarget)) { Text(stringResource(R.string.command_center_watch_series_open)) }
            }
        }
        HorizontalDivider()
        MuteSection(
            author = card.author?.takeIf { it.isNotEmpty() },
            slug = slug,
            reasons = card.reasons.take(MAX_WORD_ROWS),
            now = now,
            zone = zone,
            actions = actions,
            onDone = onClose,
        )
        HorizontalDivider()
        FalseAlarmSection(card, suggestions, falseOpen, { falseOpen = true }, outcome, actions, onResult = { outcome = it }, onDone = onClose)
        TextButton(onClick = onClose, modifier = Modifier.heightIn(min = MinTouchTarget)) { Text(stringResource(R.string.command_center_watch_close)) }
    }
}

@Composable
private fun SectionTitle(@StringRes text: Int) {
    Text(stringResource(text), style = MaterialTheme.typography.titleSmall, modifier = Modifier.semantics { heading() })
}

@Composable
private fun ReasonRow(reason: WatchReason) {
    val mode = modeWord(reason.mode)
    val label = when (reason.entryKind) {
        EntryKind.Word -> stringResource(R.string.command_center_watch_reason_word, isolated(reason.entryText), mode)
        EntryKind.Phrase -> stringResource(R.string.command_center_watch_reason_phrase, isolated(reason.entryText), mode)
        EntryKind.Domain -> stringResource(R.string.command_center_watch_reason_domain, isolated(reason.entryText))
    }
    val found = reason.matched?.let { stringResource(R.string.command_center_watch_reason_found, isolated(it)) }
    Column(Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = listOfNotNull(label, found).joinToString(". ") }) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        if (found != null) Text(found, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MuteSection(
    author: String?,
    slug: String?,
    reasons: List<WatchReason>,
    now: Instant,
    zone: ZoneId,
    actions: WatchActions,
    onDone: () -> Unit,
) {
    SectionTitle(R.string.command_center_watch_mute_title)
    Text(stringResource(R.string.command_center_watch_mute_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (author != null) {
        MuteGroup(stringResource(R.string.command_center_watch_mute_author, isolated(author))) {
            MuteButton(R.string.command_center_watch_mute_author_day) { actions.ignoreAuthor(author, now + WatchSnooze.Day); onDone() }
            MuteButton(R.string.command_center_watch_mute_author_week) { actions.ignoreAuthor(author, now + WatchSnooze.Week); onDone() }
            MuteButton(R.string.command_center_watch_mute_author_forever) { actions.ignoreAuthor(author, null); onDone() }
        }
    }
    if (slug != null) {
        MuteGroup(null) { MuteButton(R.string.command_center_watch_mute_thread) { actions.ignoreThread(slug, now + WatchSnooze.Week); onDone() } }
    }
    reasons.forEach { reason ->
        MuteGroup(stringResource(R.string.command_center_watch_mute_word, isolated(reason.entryText))) {
            MuteButton(R.string.command_center_watch_mute_word_hour) { actions.snoozeWord(reason.entryId, now + WatchSnooze.Hour); onDone() }
            MuteButton(R.string.command_center_watch_mute_word_tomorrow) { actions.snoozeWord(reason.entryId, WatchSnooze.untilTomorrow(now, zone)); onDone() }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MuteGroup(label: String?, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(HejtoSpacing.xs)) {
        if (label != null) Text(label, style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.s), verticalArrangement = Arrangement.spacedBy(HejtoSpacing.xs)) { content() }
    }
}

@Composable
private fun MuteButton(@StringRes label: Int, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, modifier = Modifier.heightIn(min = MinTouchTarget)) { Text(stringResource(label)) }
}

@Composable
private fun FalseAlarmSection(
    card: WatchCardView,
    suggestions: Map<String, List<String>>,
    open: Boolean,
    onOpen: () -> Unit,
    outcome: ExceptionOutcome?,
    actions: WatchActions,
    onResult: (ExceptionOutcome) -> Unit,
    onDone: () -> Unit,
) {
    if (!open) {
        OutlinedButton(onClick = onOpen, modifier = Modifier.heightIn(min = MinTouchTarget)) { Text(stringResource(R.string.command_center_watch_false_alarm)) }
        return
    }
    SectionTitle(R.string.command_center_watch_false_alarm)
    Text(stringResource(R.string.command_center_watch_false_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    card.reasons.take(MAX_WORD_ROWS).forEach { reason ->
        suggestions[reason.entryId]?.takeIf { it.isNotEmpty() }?.let { words ->
            Text(stringResource(R.string.command_center_watch_false_repeat, words.size, words.joinToString(", ") { "„${isolated(it)}”" }), style = MaterialTheme.typography.bodySmall)
        }
        val matched = reason.matched
        if (matched != null && !matched.equals(reason.entryText, ignoreCase = true)) {
            OutlinedButton(
                onClick = { actions.addException(card.key, reason.entryId, matched, card.kind, onResult) },
                modifier = Modifier.heightIn(min = MinTouchTarget),
            ) { Text(stringResource(R.string.command_center_watch_false_add, isolated(matched), isolated(reason.entryText))) }
        }
    }
    outcome?.let { Text(stringResource(outcomeText(it)), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error) }
    Button(onClick = { actions.falseAlarm(card.key); onDone() }, modifier = Modifier.heightIn(min = MinTouchTarget)) { Text(stringResource(R.string.command_center_watch_false_only)) }
}

@StringRes
private fun outcomeText(outcome: ExceptionOutcome): Int = when (outcome) {
    ExceptionOutcome.AlreadyThere -> R.string.command_center_watch_false_already
    ExceptionOutcome.Ineffective -> R.string.command_center_watch_false_ineffective
    ExceptionOutcome.TooMany -> R.string.command_center_watch_false_too_many
    ExceptionOutcome.NotKept -> R.string.command_center_watch_false_not_kept
    ExceptionOutcome.Added, ExceptionOutcome.Unavailable -> R.string.command_center_watch_false_failed
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WatchSeriesSheet(
    series: WatchSeriesView,
    now: Instant,
    actions: WatchActions,
    onOpenMember: (String) -> Unit,
    onClose: () -> Unit,
    zone: ZoneId = ZoneId.systemDefault(),
    links: CommandCenterLinks = CommandCenterLinks.None,
) {
    ModalBottomSheet(
        onDismissRequest = onClose,
        containerColor = HejtoSheetDefaults.containerColor,
        tonalElevation = HejtoSheetDefaults.tonalElevation,
        scrimColor = HejtoSheetDefaults.scrimColor,
        properties = ModalBottomSheetProperties(securePolicy = SecureFlagPolicy.SecureOn),
    ) {
        WatchSeriesSheetContent(series, now, actions, onOpenMember, onClose, zone, links = links)
    }
}

@Composable
internal fun WatchSeriesSheetContent(
    series: WatchSeriesView,
    now: Instant,
    actions: WatchActions,
    onOpenMember: (String) -> Unit,
    onClose: () -> Unit,
    zone: ZoneId,
    modifier: Modifier = Modifier,
    links: CommandCenterLinks = CommandCenterLinks.None,
) {
    Column(
        modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = HejtoSpacing.xl, vertical = HejtoSpacing.s),
        verticalArrangement = Arrangement.spacedBy(HejtoSpacing.m),
    ) {
        Text(stringResource(R.string.command_center_watch_series_title, isolated(series.author), series.members.size), style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
        Text(stringResource(R.string.command_center_watch_series_hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        series.members.forEach { member ->
            val age = (now - member.at).coerceAtLeast(Duration.ZERO)
            val sentence = stringResource(R.string.command_center_watch_row_sentence, severityWord(member.severity), intentWord(member.intent), stringResource(if (member.kind == ContentKind.Comment) R.string.command_center_stream_comment else R.string.command_center_stream_post), member.author.orEmpty(), spokenAge(age), member.snippet.text.spokenSnippet())
            Column(
                Modifier.fillMaxWidth().heightIn(min = MinTouchTarget)
                    .clickable(onClickLabel = stringResource(R.string.command_center_watch_sheet_title), role = Role.Button) { onOpenMember(member.key) }
                    .clearAndSetSemantics { contentDescription = sentence },
                verticalArrangement = Arrangement.spacedBy(HejtoSpacing.xs),
            ) {
                Text(ageShort(age), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                SnippetText(member.snippet, maxLines = 2)
            }
            HorizontalDivider()
        }
        AuthorProfileButton(series.author, links, onClose)
        MuteSection(author = series.author, slug = null, reasons = emptyList(), now = now, zone = zone, actions = actions, onDone = onClose)
        TextButton(onClick = onClose, modifier = Modifier.heightIn(min = MinTouchTarget)) { Text(stringResource(R.string.command_center_watch_close)) }
    }
}

@Composable
internal fun AuthorProfileButton(author: String?, links: CommandCenterLinks, onClose: () -> Unit) {
    val open = links.openProfile ?: return
    val name = author?.takeIf { it.isNotEmpty() } ?: return
    val spoken = stringResource(R.string.command_center_author_profile_spoken, name)
    TextButton(onClick = { onClose(); open(name) }, modifier = Modifier.heightIn(min = MinTouchTarget).semantics { contentDescription = spoken }) {
        Text(stringResource(R.string.command_center_author_profile))
    }
}
