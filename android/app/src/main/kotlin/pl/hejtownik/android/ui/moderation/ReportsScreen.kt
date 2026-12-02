package pl.hejtownik.android.ui.moderation

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.viewmodel.koinViewModel
import pl.hejtownik.android.R
import pl.hejtownik.android.feed.FeedLoadState
import pl.hejtownik.android.moderation.ReportsTab
import pl.hejtownik.android.moderation.ReportsViewModel
import pl.hejtownik.android.ui.SecureWindowWhile
import pl.hejtownik.android.ui.ShellSnackbarHost
import pl.hejtownik.android.ui.common.LoadingPanel
import pl.hejtownik.android.ui.feed.FeedEmptyState
import pl.hejtownik.android.ui.feed.FeedErrorState
import pl.hejtownik.core.model.ReportGroup
import pl.hejtownik.core.model.ReportedType
import pl.hejtownik.designsystem.component.HejtoDetailTopBar
import pl.hejtownik.designsystem.component.HejtoFilterGroup
import pl.hejtownik.designsystem.component.HejtoModerationMarks
import pl.hejtownik.designsystem.component.HejtoPullToRefresh
import pl.hejtownik.designsystem.component.HejtoState
import pl.hejtownik.designsystem.component.HejtoStateKind
import pl.hejtownik.designsystem.text.PolishPlural
import pl.hejtownik.designsystem.text.PolishPluralForm
import pl.hejtownik.designsystem.theme.MinTouchTarget

private val SideMargin = 16.dp
private val Tabs = ReportsTab.entries

@Composable
fun ReportsScreen(
    onBack: () -> Unit,
    onOpenGroup: (type: String, identifier: String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ReportsViewModel = koinViewModel(),
) {
    SecureWindowWhile(secure = true)
    val state by viewModel.state.collectAsStateWithLifecycle()
    Scaffold(
        modifier = modifier,
        topBar = { HejtoDetailTopBar(title = stringResource(R.string.reports_title), onBack = onBack) },
        snackbarHost = { ShellSnackbarHost() },
    ) { innerPadding ->
        Column(Modifier.fillMaxSize().padding(innerPadding)) {
            HejtoFilterGroup(
                options = Tabs.map { stringResource(it.labelRes()) },
                selectedIndex = Tabs.indexOf(state.tab),
                onSelect = { viewModel.selectTab(Tabs[it]) },
                groupLabel = stringResource(R.string.reports_title),
                contentPadding = PaddingValues(horizontal = SideMargin),
            )
            Box(Modifier.weight(1f)) {
                when {
                    state.unavailable -> HejtoState(
                        kind = HejtoStateKind.Empty,
                        title = stringResource(R.string.reports_unavailable_title),
                        body = stringResource(R.string.reports_unavailable_body),
                    )
                    state.loadState == FeedLoadState.Initial -> LoadingPanel(description = stringResource(R.string.reports_loading))
                    state.loadState is FeedLoadState.Error -> FeedErrorState(kind = (state.loadState as FeedLoadState.Error).kind, onRetry = viewModel::retry)
                    state.loadState == FeedLoadState.Empty -> FeedEmptyState(
                        onRefresh = viewModel::refresh,
                        title = stringResource(if (state.tab == ReportsTab.Decided) R.string.reports_empty_decided else R.string.reports_empty_pending),
                        body = stringResource(R.string.reports_empty_body),
                    )
                    else -> HejtoPullToRefresh(isRefreshing = state.refreshing, onRefresh = viewModel::refresh) {
                        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
                            items(items = state.groups, key = { it.key }, contentType = { "group" }) { group ->
                                ReportGroupRow(group = group, onClick = { onOpenGroup(group.type.orEmpty(), group.identifier.orEmpty()) })
                                HorizontalDivider()
                            }
                            item(key = "#more", contentType = "more") {
                                MoreFooter(
                                    hasMore = state.hasMore,
                                    appending = state.appending,
                                    failed = state.appendError != null,
                                    onLoadMore = viewModel::loadMore,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MoreFooter(hasMore: Boolean, appending: Boolean, failed: Boolean, onLoadMore: () -> Unit) {
    if (!hasMore) return
    Column(Modifier.fillMaxWidth().padding(SideMargin)) {
        OutlinedButton(onClick = onLoadMore, enabled = !appending, modifier = Modifier.fillMaxWidth().heightIn(min = MinTouchTarget)) {
            Text(stringResource(if (failed) R.string.feed_retry else R.string.reports_load_more))
        }
    }
}

@Composable
private fun ReportGroupRow(group: ReportGroup, onClick: () -> Unit) {
    val excerpt = group.content?.excerpt
    Column(
        Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = MinTouchTarget).padding(horizontal = SideMargin, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        val count = group.reports.size
        val title = stringResource(typeLabelRes(group.type)) + " · " + reportCountText(count)
        Text(text = title, style = MaterialTheme.typography.titleSmall)
        Text(
            text = excerpt ?: stringResource(R.string.reports_content_unavailable),
            style = MaterialTheme.typography.bodyMedium,
            color = if (excerpt == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
        val reasons = group.reasonCounts.map { (reason, n) -> stringResource(R.string.reports_reason_count, stringResource(reasonLabelRes(reason)), n.toString()) }.joinToString(", ")
        Text(text = reasons, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (group.hasAutomoderator) HejtoModerationMarks(note = stringResource(R.string.moderation_automoderator), deleted = null)
    }
}

@Composable
internal fun reportCountText(count: Int): String = stringResource(
    when (PolishPlural.form(count)) {
        PolishPluralForm.One -> R.string.reports_group_count_one
        PolishPluralForm.Few -> R.string.reports_group_count_few
        PolishPluralForm.Many -> R.string.reports_group_count_many
    },
    count.toString(),
)

@StringRes
private fun ReportsTab.labelRes(): Int = when (this) {
    ReportsTab.Pending -> R.string.reports_tab_pending
    ReportsTab.Automoderator -> R.string.reports_tab_automoderator
    ReportsTab.Decided -> R.string.reports_tab_decided
}

@StringRes
internal fun typeLabelRes(type: String?): Int = when (ReportedType.fromWire(type)) {
    ReportedType.Post -> R.string.reports_type_post
    ReportedType.Comment -> R.string.reports_type_comment
    ReportedType.User -> R.string.reports_type_user
    ReportedType.Tag -> R.string.reports_type_tag
    ReportedType.Community -> R.string.reports_type_community
    null -> R.string.reports_type_other
}

@StringRes
internal fun reasonLabelRes(reason: String?): Int = when (reason) {
    "inappropriate-content" -> R.string.reports_reason_inappropriate_content
    "harassment-and-aggression" -> R.string.reports_reason_harassment
    "false-information" -> R.string.reports_reason_false_information
    "privacy-violation" -> R.string.reports_reason_privacy
    "spam-flood" -> R.string.reports_reason_spam
    "wrong-tags" -> R.string.reports_reason_wrong_tags
    "duplicate" -> R.string.reports_reason_duplicate
    else -> R.string.reports_reason_other
}
