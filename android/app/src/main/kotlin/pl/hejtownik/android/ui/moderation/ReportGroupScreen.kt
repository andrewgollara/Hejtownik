package pl.hejtownik.android.ui.moderation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import pl.hejtownik.android.R
import pl.hejtownik.android.feed.FeedLoadState
import pl.hejtownik.android.moderation.ReportGroupViewModel
import pl.hejtownik.android.moderation.ModerationEffectTexts
import pl.hejtownik.android.moderation.decisionTargetOf
import pl.hejtownik.android.account.ViewerStore
import pl.hejtownik.core.moderation.ModerationFlowState
import org.koin.compose.koinInject
import pl.hejtownik.android.nav.ContentNavigation
import pl.hejtownik.android.ui.SecureWindowWhile
import pl.hejtownik.android.ui.ShellSnackbarHost
import pl.hejtownik.android.ui.common.LoadingPanel
import pl.hejtownik.android.ui.feed.FeedEmptyState
import pl.hejtownik.android.ui.feed.FeedErrorState
import pl.hejtownik.core.model.Report
import pl.hejtownik.core.model.ReportGroup
import pl.hejtownik.core.model.ReportStatus
import pl.hejtownik.core.model.ReportSuggestion
import pl.hejtownik.core.model.ReportedType
import pl.hejtownik.designsystem.component.HejtoDetailTopBar
import pl.hejtownik.designsystem.component.HejtoModerationMarks
import pl.hejtownik.designsystem.component.HejtoState
import pl.hejtownik.designsystem.component.HejtoStateKind
import pl.hejtownik.designsystem.theme.MinTouchTarget

private val SideMargin = 16.dp

@Composable
fun ReportGroupScreen(
    type: String,
    identifier: String,
    onBack: () -> Unit,
    navigation: ContentNavigation,
    modifier: Modifier = Modifier,
    viewModel: ReportGroupViewModel = koinViewModel(key = "$type:$identifier") { parametersOf(type, identifier) },
    texts: ModerationEffectTexts = koinInject(),
    viewer: ViewerStore = koinInject(),
) {
    SecureWindowWhile(secure = true)
    val state by viewModel.state.collectAsStateWithLifecycle()
    val flowState by viewModel.flowState.collectAsStateWithLifecycle()
    val level by viewer.moderatorLevel.collectAsStateWithLifecycle()
    Scaffold(
        modifier = modifier,
        topBar = { HejtoDetailTopBar(title = stringResource(R.string.reports_detail_title), onBack = onBack) },
        snackbarHost = { ShellSnackbarHost() },
    ) { innerPadding ->
        Column(Modifier.fillMaxSize().padding(innerPadding)) {
            val group = state.group
            when {
                state.unavailable -> HejtoState(
                    kind = HejtoStateKind.Empty,
                    title = stringResource(R.string.reports_unavailable_title),
                    body = stringResource(R.string.reports_unavailable_body),
                )
                state.loadState == FeedLoadState.Initial -> LoadingPanel(description = stringResource(R.string.reports_loading))
                state.loadState is FeedLoadState.Error -> FeedErrorState(kind = (state.loadState as FeedLoadState.Error).kind, onRetry = viewModel::retry)
                group == null -> FeedEmptyState(onRefresh = viewModel::retry, title = stringResource(R.string.reports_empty_pending))
                else -> GroupBody(group = group, navigation = navigation, canDecide = viewModel.canDecide(state), onDecide = viewModel::openForm)
            }
        }
    }
    val form = state.form
    val target = decisionTargetOf(state.group?.type)
    if (form != null && target != null && flowState == ModerationFlowState.Idle) {
        ReportDecisionSheet(
            form = form,
            problems = state.problems,
            target = target,
            level = level,
            onChange = viewModel::editForm,
            onSubmit = viewModel::submitForm,
            onClose = viewModel::closeForm,
        )
    }
    ModerationFlowHost(
        state = flowState,
        texts = texts,
        onConfirm = viewModel::confirm,
        onCancel = viewModel::cancelConfirmation,
        onAcknowledge = viewModel::acknowledge,
    )
}

@Composable
private fun GroupBody(group: ReportGroup, navigation: ContentNavigation, canDecide: Boolean, onDecide: () -> Unit) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item(key = "#content") {
            Column(Modifier.fillMaxWidth().padding(SideMargin), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(typeLabelRes(group.type)) + " · " + reportCountText(group.reports.size), style = MaterialTheme.typography.titleMedium)
                val content = group.content
                Text(
                    text = content?.excerpt ?: stringResource(R.string.reports_content_unavailable),
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (content?.excerpt == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                )
                OpenButton(group = group, navigation = navigation)
                if (canDecide) {
                    Button(onClick = onDecide, modifier = Modifier.fillMaxWidth().heightIn(min = MinTouchTarget)) { Text(stringResource(R.string.moderation_decide_button)) }
                }
            }
            HorizontalDivider()
        }
        items(items = group.reports, key = { it.uuid }, contentType = { "report" }) { report ->
            ReportBlock(report)
            HorizontalDivider()
        }
    }
}

@Composable
private fun OpenButton(group: ReportGroup, navigation: ContentNavigation) {
    val identifier = group.identifier.orEmpty()
    when (ReportedType.fromWire(group.type)) {
        ReportedType.Post -> OpenRow(R.string.reports_open_post, enabled = identifier.isNotBlank()) { navigation.openPost(identifier) }
        ReportedType.Comment -> {
            val postSlug = group.content?.postSlug
            OpenRow(R.string.reports_open_comment, enabled = postSlug != null) { postSlug?.let(navigation.openPostFromNotification) }
            if (postSlug == null) {
                Text(stringResource(R.string.reports_open_comment_unknown), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        ReportedType.User -> OpenRow(R.string.reports_open_profile, enabled = identifier.isNotBlank()) { navigation.openProfile(identifier) }
        else -> Unit
    }
}

@Composable
private fun OpenRow(label: Int, enabled: Boolean, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, enabled = enabled, modifier = Modifier.heightIn(min = MinTouchTarget)) { Text(stringResource(label)) }
}

@Composable
private fun ReportBlock(report: Report) {
    Column(Modifier.fillMaxWidth().padding(SideMargin), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(reasonLabelRes(report.reason)), style = MaterialTheme.typography.titleSmall)
        report.other?.takeIf { it.isNotBlank() }?.let { Text(stringResource(R.string.reports_free_text, it), style = MaterialTheme.typography.bodyMedium) }
        val reporter = report.author?.username
        Text(
            text = if (reporter != null) stringResource(R.string.reports_reported_by, reporter) else stringResource(R.string.reports_reported_by_nobody),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (report.reportSource == pl.hejtownik.core.model.ReportSource.Automoderator) {
            HejtoModerationMarks(note = stringResource(R.string.reports_by_automoderator), deleted = null)
        }
        Text(
            text = stringResource(
                when (report.reportStatus) {
                    ReportStatus.Resolved -> R.string.reports_status_resolved
                    ReportStatus.Rejected -> R.string.reports_status_rejected
                    else -> R.string.reports_status_pending
                },
            ),
            style = MaterialTheme.typography.labelMedium,
        )
        report.suggestion?.takeIf { it.isUsable }?.let { Suggestion(it) }
        if (report.actions.isNotEmpty()) {
            Text(stringResource(R.string.reports_history_title), style = MaterialTheme.typography.labelLarge)
            for (action in report.actions) {
                val kinds = action.actions.joinToString(", ")
                val line = listOfNotNull(action.type, kinds.takeIf { it.isNotEmpty() }, action.reasonCode).joinToString(" · ")
                Text(
                    text = stringResource(R.string.reports_history_line, line, action.author?.username.orEmpty()),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

@Composable
private fun Suggestion(suggestion: ReportSuggestion) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(stringResource(R.string.reports_suggestion_title), style = MaterialTheme.typography.labelLarge)
        Text(
            stringResource(if (suggestion.decision == "rejected") R.string.reports_suggestion_rejected else R.string.reports_suggestion_resolved),
            style = MaterialTheme.typography.bodyMedium,
        )
        suggestion.confidencePercent?.let { Text(stringResource(R.string.reports_suggestion_confidence, it.toString()), style = MaterialTheme.typography.bodySmall) }
        if (suggestion.considerBan) Text(stringResource(R.string.reports_suggestion_consider_ban), style = MaterialTheme.typography.bodySmall)
        suggestion.justification?.takeIf { it.isNotBlank() }?.let { Text(stringResource(R.string.reports_suggestion_justification, it), style = MaterialTheme.typography.bodySmall) }
    }
}
