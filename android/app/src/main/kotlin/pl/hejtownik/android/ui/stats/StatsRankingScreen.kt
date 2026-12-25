package pl.hejtownik.android.ui.stats

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import pl.hejtownik.android.R
import pl.hejtownik.android.stats.RankingScope
import pl.hejtownik.android.stats.RankingUiState
import pl.hejtownik.android.stats.RankingView
import pl.hejtownik.android.stats.StatsLinks
import pl.hejtownik.android.stats.StatsLoad
import pl.hejtownik.android.stats.StatsRankingViewModel
import pl.hejtownik.android.ui.ShellSnackbarHost
import pl.hejtownik.core.route.RoutePolicy
import pl.hejtownik.core.stats.AntiDopingCheck
import pl.hejtownik.core.stats.RankingPage
import pl.hejtownik.core.stats.RankingRow
import pl.hejtownik.core.stats.StatsComparison
import pl.hejtownik.designsystem.component.Avatar
import pl.hejtownik.designsystem.component.HejtoDetailTopBar
import pl.hejtownik.designsystem.component.HejtoLoadingIndicator
import pl.hejtownik.designsystem.component.HejtoPullToRefresh
import pl.hejtownik.designsystem.component.HejtoSegmentedControl
import pl.hejtownik.designsystem.component.HejtoState
import pl.hejtownik.designsystem.component.HejtoStateKind
import pl.hejtownik.designsystem.icon.HejtoIcons
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.MinTouchTarget
import java.time.ZoneId

class StatsRankingActions(
    val onBack: () -> Unit = {},
    val onSelectView: (RankingView) -> Unit = {},
    val onSelectScope: (RankingScope) -> Unit = {},
    val onSelectComparison: (StatsComparison) -> Unit = {},
    val onStepMonth: (Int) -> Unit = {},
    val onStepYear: (Int) -> Unit = {},
    val onRefresh: () -> Unit = {},
    val onOpenUser: (String) -> Unit = {},
    val onLeave: (String) -> Unit = {},
)

@Composable
fun StatsRankingScreen(
    tag: String,
    onBack: () -> Unit,
    onOpenUser: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: StatsRankingViewModel = koinViewModel(parameters = { parametersOf(tag) }),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val route = koinInject<RoutePolicy>()
    var leaving by rememberSaveable { mutableStateOf<String?>(null) }
    StatsRankingContent(
        state = state,
        actions = StatsRankingActions(
            onBack = onBack,
            onSelectView = viewModel::selectView,
            onSelectScope = viewModel::selectScope,
            onSelectComparison = viewModel::selectComparison,
            onStepMonth = viewModel::stepMonth,
            onStepYear = viewModel::stepYear,
            onRefresh = viewModel::refresh,
            onOpenUser = onOpenUser,
            onLeave = { leaving = it },
        ),
        modifier = modifier,
    )
    leaving?.let { url -> StatsLeaveDialog(url = url, mode = route.mode, onDismiss = { leaving = null }) }
}

@Composable
fun StatsRankingContent(
    state: RankingUiState,
    actions: StatsRankingActions,
    modifier: Modifier = Modifier,
    zone: ZoneId = ZoneId.systemDefault(),
) {
    val siteUrl = StatsLinks.ranking(state.tag) ?: StatsLinks.home
    Scaffold(
        modifier = modifier,
        snackbarHost = { ShellSnackbarHost() },
        topBar = {
            HejtoDetailTopBar(
                title = "#${state.tag}",
                onBack = actions.onBack,
                actions = { if (state.paired) OpenSiteAction { actions.onLeave(siteUrl) } },
            )
        },
    ) { inner ->
        Surface(Modifier.fillMaxSize().padding(inner)) {
            if (!state.paired) {
                HejtoState(
                    kind = HejtoStateKind.Locked,
                    title = stringResource(R.string.stats_not_paired_title),
                    body = stringResource(R.string.stats_not_paired_body),
                )
            } else {
                HejtoPullToRefresh(isRefreshing = state.refreshing, onRefresh = actions.onRefresh, modifier = Modifier.fillMaxSize()) {
                    RankingList(state, actions, siteUrl, zone)
                }
            }
        }
    }
}

@Composable
private fun RankingList(state: RankingUiState, actions: StatsRankingActions, siteUrl: String, zone: ZoneId) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(HejtoSpacing.screenMargin),
        verticalArrangement = Arrangement.spacedBy(HejtoSpacing.s),
    ) {
        item(key = "controls") { Controls(state, actions) }
        state.refreshProblem?.let { problem ->
            item(key = "refresh-problem") {
                Text(
                    stringResource(R.string.stats_refresh_failed, problemSummary(problem, zone)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
        }
        when (state.view) {
            RankingView.Ranking -> rankingItems(state, actions, siteUrl, zone)
            RankingView.Check -> checkItems(state, actions, siteUrl, zone)
        }
        item(key = "actions") {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = HejtoSpacing.m),
                horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.s),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StatsLinks.addEntry(state.tag)?.let { add -> AddEntryButton(tag = state.tag, onClick = { actions.onLeave(add) }) }
                OpenSiteButton(onClick = { actions.onLeave(siteUrl) })
            }
        }
        item(key = "note") {
            Text(stringResource(R.string.stats_site_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun Controls(state: RankingUiState, actions: StatsRankingActions) {
    Column(verticalArrangement = Arrangement.spacedBy(HejtoSpacing.s)) {
        if (state.canCheck) {
            val views = listOf(RankingView.Ranking, RankingView.Check)
            HejtoSegmentedControl(
                options = listOf(stringResource(R.string.stats_view_ranking), stringResource(R.string.stats_view_check)),
                selectedIndex = views.indexOf(state.view),
                onSelect = { actions.onSelectView(views[it]) },
                groupLabel = stringResource(R.string.stats_view_group),
            )
        }
        if (state.view == RankingView.Ranking) {
            val scopes = listOf(RankingScope.Month, RankingScope.Year)
            HejtoSegmentedControl(
                options = listOf(stringResource(R.string.stats_scope_month), stringResource(R.string.stats_scope_year)),
                selectedIndex = scopes.indexOf(state.scope),
                onSelect = { actions.onSelectScope(scopes[it]) },
                groupLabel = stringResource(R.string.stats_scope_group),
            )
            if (state.scope == RankingScope.Month) {
                Stepper(
                    label = stringResource(R.string.stats_month_picker, "%04d-%02d".format(state.year, state.month)),
                    previous = stringResource(R.string.stats_month_previous),
                    next = stringResource(R.string.stats_month_next),
                    canPrevious = state.canStepMonthBack,
                    canNext = state.canStepMonthForward,
                    onStep = actions.onStepMonth,
                )
                val comparisons = listOf(StatsComparison.PreviousPeriod, StatsComparison.SameMonthLastYear)
                HejtoSegmentedControl(
                    options = listOf(stringResource(R.string.stats_comparison_previous), stringResource(R.string.stats_comparison_year)),
                    selectedIndex = comparisons.indexOf(state.comparison),
                    onSelect = { actions.onSelectComparison(comparisons[it]) },
                    groupLabel = stringResource(R.string.stats_comparison_group),
                )
            } else {
                Stepper(
                    label = stringResource(R.string.stats_year_picker, state.year),
                    previous = stringResource(R.string.stats_year_previous),
                    next = stringResource(R.string.stats_year_next),
                    canPrevious = state.canStepYearBack,
                    canNext = state.canStepYearForward,
                    onStep = actions.onStepYear,
                )
            }
        }
    }
}

@Composable
private fun Stepper(label: String, previous: String, next: String, canPrevious: Boolean, canNext: Boolean, onStep: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        IconButton(onClick = { onStep(-1) }, enabled = canPrevious, modifier = Modifier.size(MinTouchTarget)) {
            Icon(HejtoIcons.ArrowBack, contentDescription = previous)
        }
        Text(
            label,
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        IconButton(onClick = { onStep(1) }, enabled = canNext, modifier = Modifier.size(MinTouchTarget)) {
            Icon(HejtoIcons.ArrowBack, contentDescription = next, modifier = Modifier.rotate(180f))
        }
    }
}

@Composable
private fun InlineLoading(description: String) {
    Box(Modifier.fillMaxWidth().padding(vertical = HejtoSpacing.xl).semantics { contentDescription = description }, contentAlignment = Alignment.Center) {
        HejtoLoadingIndicator()
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.rankingItems(state: RankingUiState, actions: StatsRankingActions, siteUrl: String, zone: ZoneId) {
    when (val load = state.ranking) {
        StatsLoad.Idle -> Unit
        StatsLoad.Loading -> item(key = "loading") { InlineLoading(stringResource(R.string.stats_loading)) }
        is StatsLoad.Failed -> item(key = "failed") {
            StatsProblemPanel(problem = load.problem, zone = zone, onRetry = actions.onRefresh, onOpenSite = { actions.onLeave(siteUrl) })
        }
        is StatsLoad.Ready -> {
            val page: RankingPage = load.value
            if (page.rows.isEmpty()) {
                item(key = "empty") {
                    HejtoState(kind = HejtoStateKind.Empty, title = stringResource(R.string.stats_empty_title), body = stringResource(R.string.stats_empty_body))
                }
            } else {
                itemsIndexed(page.rows, key = { index, row -> "$index-${row.user}" }) { _, row ->
                    RankingRowItem(row = row, headers = page.headers, own = state.isOwn(row), onOpen = { actions.onOpenUser(row.user) })
                }
            }
            item(key = "fetched") { FetchedFooter(load.fetchedAtMillis, load.stale, zone, Modifier.padding(top = HejtoSpacing.s)) }
        }
    }
}

@Composable
private fun RankingRowItem(row: RankingRow, headers: List<String>, own: Boolean, onOpen: () -> Unit) {
    val total = row.total
    val totalText = total?.text.orEmpty()
    val trend = total?.let { trendWords(it) }
    val spokenTotal = if (trend != null) "$totalText, $trend" else totalText
    val rank = row.rank
    val description = when {
        rank != null && own -> stringResource(R.string.stats_row_description_you, rank, row.user, spokenTotal)
        rank != null -> stringResource(R.string.stats_row_description, rank, row.user, spokenTotal)
        own -> "${stringResource(R.string.stats_you)}, ${row.user}, $spokenTotal"
        else -> "${row.user}, $spokenTotal"
    }
    val openLabel = stringResource(R.string.stats_row_open_user, row.user)

    val offset = (headers.size - row.cells.size).coerceAtLeast(0)
    val others = row.cells.drop(1).mapIndexedNotNull { index, cell ->
        val label = headers.getOrNull(offset + index + 1)?.takeIf { it.isNotBlank() }
        if (cell.text.isBlank()) null else if (label != null) "$label: ${cell.text}" else cell.text
    }.joinToString(" \u00B7 ")
    val container = if (own) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant
    val onContainer = if (own) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
    Surface(color = container, contentColor = onContainer, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = MinTouchTarget)
                .clickable(onClickLabel = openLabel, role = Role.Button, onClick = onOpen)
                .padding(HejtoSpacing.m)
                .semantics { contentDescription = description },
            horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.m),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(Modifier.clearAndSetSemantics {}, horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.m), verticalAlignment = Alignment.CenterVertically) {

                Text(rank?.let { "$it." }.orEmpty(), style = MaterialTheme.typography.titleMedium, modifier = Modifier.width(36.dp))
                Avatar(imageUrl = row.avatarUrl, name = row.user, size = 40.dp, decorative = true)
                Column(Modifier.weight(1f)) {
                    Text(mention(row.user), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    if (own) Text(stringResource(R.string.stats_you), style = MaterialTheme.typography.labelMedium)
                    if (others.isNotEmpty()) Text(others, style = MaterialTheme.typography.bodySmall)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(totalText, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    total?.let { cell -> trendMark(cell.trend)?.let { mark -> Text(mark, style = MaterialTheme.typography.labelMedium) } }
                }
            }
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.checkItems(state: RankingUiState, actions: StatsRankingActions, siteUrl: String, zone: ZoneId) {
    when (val load = state.check) {
        StatsLoad.Idle -> Unit
        StatsLoad.Loading -> item(key = "loading") { InlineLoading(stringResource(R.string.stats_loading)) }
        is StatsLoad.Failed -> item(key = "failed") {
            StatsProblemPanel(problem = load.problem, zone = zone, onRetry = actions.onRefresh, onOpenSite = { actions.onLeave(siteUrl) })
        }
        is StatsLoad.Ready -> {
            item(key = "check") { CheckBlock(load.value) }
            item(key = "fetched") { FetchedFooter(load.fetchedAtMillis, load.stale, zone, Modifier.padding(top = HejtoSpacing.s)) }
        }
    }
}

@Composable
private fun CheckBlock(check: AntiDopingCheck) {
    Column(verticalArrangement = Arrangement.spacedBy(HejtoSpacing.s)) {
        Text(
            stringResource(R.string.stats_check_heading),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.semantics { heading() },
        )
        for ((label, cell) in listOf(check.countedLabel to check.counted, check.lastPostLabel to check.lastPost, check.differenceLabel to check.difference)) {
            Row(Modifier.fillMaxWidth().heightIn(min = MinTouchTarget).semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
                Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                Text(cell.text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
        }
        val balanced = check.balanced
        Row(
            Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
            horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.s),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                if (balanced == true) HejtoIcons.Check else HejtoIcons.Error,
                contentDescription = null,
                tint = if (balanced == true) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
            )
            Text(
                stringResource(
                    when (balanced) {
                        true -> R.string.stats_check_balanced
                        false -> R.string.stats_check_unbalanced
                        null -> R.string.stats_check_unknown
                    },
                ),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        Text(stringResource(R.string.stats_check_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
