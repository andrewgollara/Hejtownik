package pl.hejtownik.android.ui.quests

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
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import org.koin.compose.viewmodel.koinViewModel
import pl.hejtownik.android.R
import pl.hejtownik.android.automation.QuestAutomationStatusLine
import pl.hejtownik.android.quests.QuestHints
import pl.hejtownik.android.quests.QuestNotice
import pl.hejtownik.android.quests.QuestSpan
import pl.hejtownik.android.quests.QuestsLoad
import pl.hejtownik.android.quests.QuestsUiState
import pl.hejtownik.android.quests.QuestsViewModel
import pl.hejtownik.android.ui.ShellSnackbarHost
import pl.hejtownik.android.ui.common.LoadingPanel
import pl.hejtownik.android.ui.feed.LoginRequiredState
import pl.hejtownik.core.model.QuestStatus
import pl.hejtownik.core.model.UserQuest
import pl.hejtownik.core.repo.QuestOffer
import pl.hejtownik.core.repo.QuestPlan
import pl.hejtownik.core.repo.QuestProblem
import pl.hejtownik.core.repo.serverText
import pl.hejtownik.designsystem.component.HejtoDetailTopBar
import pl.hejtownik.designsystem.component.HejtoPullToRefresh
import pl.hejtownik.designsystem.component.HejtoState
import pl.hejtownik.designsystem.component.HejtoStateAction
import pl.hejtownik.designsystem.component.HejtoStateKind
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.MinTouchTarget
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.time.Instant

class QuestsActions(
    val onBack: () -> Unit = {},
    val onRefresh: () -> Unit = {},
    val onAskToStart: () -> Unit = {},
    val onConfirmStart: () -> Unit = {},
    val onDismissStart: () -> Unit = {},
    val onOpenGive: () -> Unit = {},
    val onOpenAutomation: () -> Unit = {},
    val onLogin: () -> Unit = {},
)

@Composable
fun QuestsScreen(
    onBack: () -> Unit,
    onOpenGive: () -> Unit,
    onRequireLogin: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenAutomation: () -> Unit = {},
    viewModel: QuestsViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(viewModel, lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                viewModel.tick()
                delay(TICK_MILLIS)
            }
        }
    }
    LifecycleResumeEffect(viewModel) {
        viewModel.resume()
        onPauseOrDispose { }
    }
    QuestsContent(
        state = state,
        actions = QuestsActions(
            onBack = onBack,
            onRefresh = viewModel::refresh,
            onAskToStart = viewModel::askToStart,
            onConfirmStart = viewModel::confirmStart,
            onDismissStart = viewModel::dismissStart,
            onOpenGive = onOpenGive,
            onOpenAutomation = onOpenAutomation,
            onLogin = onRequireLogin,
        ),
        modifier = modifier,
    )
}

private const val TICK_MILLIS = 30_000L

@Composable
fun QuestsContent(
    state: QuestsUiState,
    actions: QuestsActions,
    modifier: Modifier = Modifier,
    zone: ZoneId = ZoneId.systemDefault(),
) {
    Scaffold(
        modifier = modifier,
        topBar = { HejtoDetailTopBar(title = stringResource(R.string.quests_title), onBack = actions.onBack) },
        snackbarHost = { ShellSnackbarHost() },
    ) { inner ->
        Surface(Modifier.fillMaxSize().padding(inner)) {
            when {
                state.loginRequired -> LoginRequiredState(message = stringResource(R.string.quests_login_required), onLogin = actions.onLogin)
                state.load == QuestsLoad.Loading -> LoadingPanel(stringResource(R.string.quests_loading))
                state.load == QuestsLoad.Failed -> QuestsFailed(state.problem, actions.onRefresh)
                else -> QuestsList(state, actions, zone)
            }
        }
    }
    if (state.askingToStart) {
        AlertDialog(
            onDismissRequest = actions.onDismissStart,
            title = { Text(stringResource(R.string.quests_start_dialog_title)) },
            text = { Text(stringResource(R.string.quests_start_dialog_body)) },
            confirmButton = {
                TextButton(onClick = actions.onConfirmStart, modifier = Modifier.heightIn(min = MinTouchTarget)) { Text(stringResource(R.string.quests_start_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = actions.onDismissStart, modifier = Modifier.heightIn(min = MinTouchTarget)) { Text(stringResource(R.string.quests_start_cancel)) }
            },
        )
    }
}

@Composable
private fun QuestsFailed(problem: QuestProblem?, onRetry: () -> Unit) {
    HejtoState(
        kind = if (problem == QuestProblem.Offline) HejtoStateKind.Offline else HejtoStateKind.Waiting,
        title = stringResource(R.string.quests_error_title),
        body = problem.fullText(),
        action = { HejtoStateAction(text = stringResource(R.string.quests_refresh), onClick = onRetry) },
    )
}

@Composable
private fun QuestsList(state: QuestsUiState, actions: QuestsActions, zone: ZoneId) {
    HejtoPullToRefresh(isRefreshing = state.refreshing, onRefresh = actions.onRefresh, modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(HejtoSpacing.screenMargin),
            verticalArrangement = Arrangement.spacedBy(HejtoSpacing.m),
        ) {
            state.notice?.let { notice ->
                item(key = "notice") { NoticeText(notice, actions.onRefresh) }
            }
            if (state.questsOff) {
                item(key = "off") { QuestsOffCard() }
            } else {
                val current = state.current
                if (current != null) {
                    item(key = "current") { CurrentQuestCard(current, state.now, actions.onOpenGive, actions.onOpenAutomation) }
                    item(key = "running") { Text(stringResource(R.string.quests_running_note), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                } else {
                    item(key = "offer") { OfferCard(state, actions.onAskToStart, zone) }
                }
            }
            item(key = "history-heading") {
                Text(
                    stringResource(R.string.quests_history_heading),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(top = HejtoSpacing.s).semantics { heading() },
                )
            }
            if (state.history.isEmpty()) {
                item(key = "history-empty") { Text(stringResource(R.string.quests_history_empty), style = MaterialTheme.typography.bodyMedium) }
            } else {
                items(state.history, key = { it.uuid.ifEmpty { it.hashCode().toString() } }) { quest -> HistoryRow(quest, state.now, zone) }
            }
        }
    }
}

@Composable
private fun NoticeText(notice: QuestNotice, onRefresh: () -> Unit) {
    val (headline, problem) = when (notice) {
        QuestNotice.Started -> stringResource(R.string.quests_notice_started) to null
        is QuestNotice.StartFailed -> stringResource(R.string.quests_notice_start_failed, stringResource(notice.problem.messageRes())) to notice.problem
        is QuestNotice.RefreshFailed -> stringResource(R.string.quests_notice_refresh_failed, stringResource(notice.problem.messageRes())) to notice.problem
    }
    val failed = notice !is QuestNotice.Started
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = if (failed) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer,
        contentColor = if (failed) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(HejtoSpacing.l), verticalArrangement = Arrangement.spacedBy(HejtoSpacing.s)) {
            Column(Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }, verticalArrangement = Arrangement.spacedBy(HejtoSpacing.xs)) {
                Text(headline, style = MaterialTheme.typography.bodyMedium)
                problem.serverLine()?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
            }
            if (notice is QuestNotice.RefreshFailed) {
                TextButton(onClick = onRefresh, modifier = Modifier.heightIn(min = MinTouchTarget)) { Text(stringResource(R.string.quests_refresh)) }
            }
        }
    }
}

@Composable
private fun QuestsOffCard() {
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(HejtoSpacing.cardPadding), verticalArrangement = Arrangement.spacedBy(HejtoSpacing.s)) {
            Text(stringResource(R.string.quests_off_title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
            Text(stringResource(R.string.quests_off_body), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun CurrentQuestCard(quest: UserQuest, now: Instant, onOpenGive: () -> Unit, onOpenAutomation: () -> Unit) {
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(HejtoSpacing.cardPadding), verticalArrangement = Arrangement.spacedBy(HejtoSpacing.m)) {
            Text(stringResource(R.string.quests_current_heading), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.semantics { heading() })
            Text(quest.name.ifBlank { stringResource(R.string.quests_unnamed) }, style = MaterialTheme.typography.titleLarge)
            if (quest.description.isNotBlank()) Text(quest.description, style = MaterialTheme.typography.bodyMedium)
            QuestProgress(quest)
            QuestAutomationStatusLine(onOpen = onOpenAutomation)
            Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                if (quest.points > 0) Text(stringResource(R.string.quests_points, quest.points.toString()), style = MaterialTheme.typography.labelLarge)
                QuestSpan.left(quest, now)?.let { span ->
                    Text(stringResource(R.string.quests_left, span.text()), style = MaterialTheme.typography.labelLarge)
                }
            }
            if (QuestHints.isGiveQuest(quest)) {
                Text(stringResource(R.string.quests_give_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedButton(onClick = onOpenGive, modifier = Modifier.fillMaxWidth().heightIn(min = MinTouchTarget)) { Text(stringResource(R.string.quests_give_button)) }
            }
        }
    }
}

@Composable
fun QuestProgress(quest: UserQuest, modifier: Modifier = Modifier) {
    val fraction = QuestPlan.progressFraction(quest)
    val numbers = stringResource(R.string.quests_progress_value, quest.progress.toString(), quest.threshold.toString())
    val description = stringResource(R.string.quests_progress_description, quest.progress.toString(), quest.threshold.toString())
    Column(
        modifier.fillMaxWidth().clearAndSetSemantics {
            contentDescription = description
            progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f)
        },
        verticalArrangement = Arrangement.spacedBy(HejtoSpacing.xs),
    ) {
        LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
        Text(numbers, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun OfferCard(state: QuestsUiState, onAskToStart: () -> Unit, zone: ZoneId) {
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(HejtoSpacing.cardPadding), verticalArrangement = Arrangement.spacedBy(HejtoSpacing.m)) {
            Text(stringResource(R.string.quests_none_title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
            Text(stringResource(R.string.quests_none_body), style = MaterialTheme.typography.bodyMedium)
            when (val offer = state.offer) {
                QuestOffer.Now, QuestOffer.Running -> Button(
                    onClick = onAskToStart,
                    enabled = state.canStart,
                    modifier = Modifier.fillMaxWidth().heightIn(min = MinTouchTarget),
                ) { Text(stringResource(R.string.quests_start)) }
                is QuestOffer.At -> {
                    val span = QuestSpan.of(offer.at - state.now)
                    Text(
                        stringResource(R.string.quests_next_in, span.text(), clockTime(offer.at, zone)),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
            }
        }
    }
}

@Composable
private fun HistoryRow(quest: UserQuest, now: Instant, zone: ZoneId) {
    val running = QuestPlan.current(listOf(quest), now) != null
    val status = when {
        quest.status == QuestStatus.Completed -> stringResource(R.string.quests_status_completed)
        quest.status == QuestStatus.Expired || (quest.status == QuestStatus.Active && !running) -> stringResource(R.string.quests_status_expired)
        quest.status == QuestStatus.Active -> stringResource(R.string.quests_status_active)
        else -> stringResource(R.string.quests_status_unknown)
    }
    val progress = stringResource(R.string.quests_progress_value, quest.progress.toString(), quest.threshold.toString())
    val name = quest.name.ifBlank { stringResource(R.string.quests_unnamed) }
    val whenText = (quest.completedAt ?: quest.createdAt)?.let { dayText(it, zone) }
    val description = stringResource(R.string.quests_history_row_description, name, status, progress)
    Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
        Row(
            Modifier.padding(HejtoSpacing.m).clearAndSetSemantics { contentDescription = description + (whenText?.let { ", $it" } ?: "") },
            horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.m),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(name, style = MaterialTheme.typography.bodyLarge)
                Text(listOf(status, progress).joinToString(", "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (whenText != null) Text(whenText, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (quest.status == QuestStatus.Completed && quest.points > 0) {
                Text(stringResource(R.string.quests_points, quest.points.toString()), style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
private fun QuestSpan.text(): String = when {
    lessThanAMinute -> stringResource(R.string.quests_span_lt)
    hours == 0 -> stringResource(R.string.quests_span_m, minutes.toString())
    else -> stringResource(R.string.quests_span_hm, hours.toString(), minutes.toString())
}

private val polish = Locale.forLanguageTag("pl-PL")

private fun clockTime(at: Instant, zone: ZoneId): String =
    DateTimeFormatter.ofPattern("HH:mm", polish).format(java.time.Instant.ofEpochMilli(at.toEpochMilliseconds()).atZone(zone))

private fun dayText(at: Instant, zone: ZoneId): String =
    DateTimeFormatter.ofPattern("d MMM yyyy", polish).format(java.time.Instant.ofEpochMilli(at.toEpochMilliseconds()).atZone(zone))

fun QuestProblem?.messageRes(): Int = when (this) {
    null -> R.string.quests_problem_unexpected
    QuestProblem.SignedOut -> R.string.quests_problem_signed_out
    is QuestProblem.NotAllowed -> R.string.quests_problem_not_allowed
    QuestProblem.NotAvailable -> R.string.quests_problem_not_available
    is QuestProblem.NotNow -> R.string.quests_problem_not_now
    is QuestProblem.TooManyRequests -> R.string.quests_problem_too_many
    is QuestProblem.Refused -> R.string.quests_problem_refused
    QuestProblem.Server -> R.string.quests_problem_server
    QuestProblem.Offline -> R.string.quests_problem_offline
    QuestProblem.Unexpected -> R.string.quests_problem_unexpected
}

@Composable
fun QuestProblem?.fullText(): String {
    val wording = stringResource(messageRes())
    val said = serverLine() ?: return wording
    return wording + "\n" + said
}

@Composable
private fun QuestProblem?.serverLine(): String? = this?.serverText?.let { stringResource(R.string.quests_server_says, it) }
