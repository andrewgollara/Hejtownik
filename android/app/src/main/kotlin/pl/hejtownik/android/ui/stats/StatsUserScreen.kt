package pl.hejtownik.android.ui.stats

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import pl.hejtownik.android.R
import pl.hejtownik.android.stats.StatsLinks
import pl.hejtownik.android.stats.StatsLoad
import pl.hejtownik.android.stats.StatsProblem
import pl.hejtownik.android.stats.StatsUserViewModel
import pl.hejtownik.android.stats.UserStatsUiState
import pl.hejtownik.android.ui.ShellSnackbarHost
import pl.hejtownik.core.route.RoutePolicy
import pl.hejtownik.core.stats.LatestAchievement
import pl.hejtownik.core.stats.UserStatsPage
import pl.hejtownik.core.stats.UserTagStats
import pl.hejtownik.designsystem.component.Avatar
import pl.hejtownik.designsystem.component.HejtoDetailTopBar
import pl.hejtownik.designsystem.component.HejtoLoadingIndicator
import pl.hejtownik.designsystem.component.HejtoPullToRefresh
import pl.hejtownik.designsystem.component.HejtoState
import pl.hejtownik.designsystem.component.HejtoStateKind
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.MinTouchTarget
import java.time.ZoneId

class StatsUserActions(
    val onBack: () -> Unit = {},
    val onRefresh: () -> Unit = {},
    val onLeave: (String) -> Unit = {},
)

@Composable
fun StatsUserScreen(
    name: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: StatsUserViewModel = koinViewModel(parameters = { parametersOf(name) }),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val route = koinInject<RoutePolicy>()
    var leaving by rememberSaveable { mutableStateOf<String?>(null) }
    StatsUserContent(
        state = state,
        actions = StatsUserActions(onBack = onBack, onRefresh = viewModel::refresh, onLeave = { leaving = it }),
        modifier = modifier,
    )
    leaving?.let { url -> StatsLeaveDialog(url = url, mode = route.mode, onDismiss = { leaving = null }) }
}

@Composable
fun StatsUserContent(
    state: UserStatsUiState,
    actions: StatsUserActions,
    modifier: Modifier = Modifier,
    zone: ZoneId = ZoneId.systemDefault(),
) {
    val siteUrl = StatsLinks.user(state.name) ?: StatsLinks.home
    Scaffold(
        modifier = modifier,
        snackbarHost = { ShellSnackbarHost() },
        topBar = {
            HejtoDetailTopBar(
                title = stringResource(R.string.stats_user_title, state.name),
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
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(HejtoSpacing.screenMargin),
                        verticalArrangement = Arrangement.spacedBy(HejtoSpacing.m),
                    ) {
                        statsItems(state, actions, siteUrl, zone)
                        achievementItems(state, actions, siteUrl, zone)
                        item(key = "open-site") { OpenSiteButton(onClick = { actions.onLeave(siteUrl) }) }
                        item(key = "note") {
                            Text(stringResource(R.string.stats_site_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InlineLoading() {
    val description = stringResource(R.string.stats_loading)
    Box(Modifier.fillMaxWidth().padding(vertical = HejtoSpacing.xl).semantics { contentDescription = description }, contentAlignment = Alignment.Center) {
        HejtoLoadingIndicator()
    }
}

private fun LazyListScope.statsItems(state: UserStatsUiState, actions: StatsUserActions, siteUrl: String, zone: ZoneId) {
    when (val load = state.stats) {
        StatsLoad.Idle -> Unit
        StatsLoad.Loading -> item(key = "stats-loading") { InlineLoading() }
        is StatsLoad.Failed -> item(key = "stats-failed") {
            if (load.problem == StatsProblem.NotFound) {
                HejtoState(
                    kind = HejtoStateKind.Empty,
                    title = stringResource(R.string.stats_user_not_found_title),
                    body = stringResource(R.string.stats_user_not_found_body),
                )
            } else {
                StatsProblemPanel(problem = load.problem, zone = zone, onRetry = actions.onRefresh, onOpenSite = { actions.onLeave(siteUrl) })
            }
        }
        is StatsLoad.Ready -> {
            val page: UserStatsPage = load.value
            item(key = "header") { UserHeader(page, state.name) }
            items(page.tags.size, key = { index -> "tag-${page.tags[index].tag}-$index" }) { index ->
                TagBlock(page.tags[index], own = state.own, onAdd = { url -> actions.onLeave(url) })
            }
            item(key = "stats-fetched") { FetchedFooter(load.fetchedAtMillis, load.stale, zone) }
        }
    }
}

@Composable
private fun UserHeader(page: UserStatsPage, fallbackName: String) {
    val name = page.user.ifBlank { fallbackName }
    Row(horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.m), verticalAlignment = Alignment.CenterVertically, modifier = Modifier.semantics(mergeDescendants = true) {}) {
        Avatar(imageUrl = page.avatarUrl, name = name, size = 64.dp)
        Column {
            Text(mention(name), style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
            page.badge?.takeIf { it.isNotBlank() }?.let { badge ->
                Text(stringResource(R.string.stats_user_badge, badge), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun TagBlock(block: UserTagStats, own: Boolean, onAdd: (String) -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(HejtoSpacing.cardPadding), verticalArrangement = Arrangement.spacedBy(HejtoSpacing.xs)) {
            Text(hashtag(block.tag), style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
            for (figure in block.figures) {
                val trend = trendWords(figure.cell)
                val spoken = if (trend != null) "${figure.label}: ${figure.cell.text}, $trend" else "${figure.label}: ${figure.cell.text}"
                Row(
                    Modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = spoken },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(figure.label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    Text(figure.cell.text, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    trendMark(figure.cell.trend)?.let { mark -> Text(mark, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(start = HejtoSpacing.xs)) }
                }
            }
            if (own) StatsLinks.addEntry(block.tag)?.let { url -> AddEntryButton(tag = block.tag, onClick = { onAdd(url) }) }
        }
    }
}

private fun LazyListScope.achievementItems(state: UserStatsUiState, actions: StatsUserActions, siteUrl: String, zone: ZoneId) {
    if (state.stats !is StatsLoad.Ready && state.achievements == StatsLoad.Idle) return
    item(key = "achievements-heading") {
        Text(
            stringResource(R.string.stats_user_achievements_heading),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(top = HejtoSpacing.s).semantics { heading() },
        )
    }
    when (val load = state.achievements) {
        StatsLoad.Idle -> Unit
        StatsLoad.Loading -> item(key = "achievements-loading") { InlineLoading() }
        is StatsLoad.Failed -> item(key = "achievements-failed") {
            StatsProblemPanel(problem = load.problem, zone = zone, onRetry = actions.onRefresh, onOpenSite = { actions.onLeave(siteUrl) })
        }
        is StatsLoad.Ready -> {
            if (load.value.isEmpty()) {
                item(key = "achievements-none") { Text(stringResource(R.string.stats_user_no_achievements), style = MaterialTheme.typography.bodyMedium) }
            } else {
                items(load.value.size, key = { index -> "achievement-$index" }) { index -> AchievementRow(load.value[index]) }
            }
            item(key = "achievements-note") {
                Text(stringResource(R.string.stats_user_achievements_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun AchievementRow(achievement: LatestAchievement) {
    val level = achievement.level
    val requirement = achievement.requirement?.takeIf { it.isNotBlank() }
    val spoken = if (level != null && requirement != null) {
        stringResource(R.string.stats_achievement_description, achievement.name, "#${achievement.tag}", level, requirement)
    } else {
        "${achievement.name}, #${achievement.tag}"
    }
    Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth()) {
        Column(
            Modifier.fillMaxWidth().heightIn(min = MinTouchTarget).padding(HejtoSpacing.m).semantics(mergeDescendants = true) { contentDescription = spoken },
            verticalArrangement = Arrangement.spacedBy(HejtoSpacing.xs),
        ) {
            Text(achievement.name, style = MaterialTheme.typography.titleSmall)
            Text(hashtag(achievement.tag), style = MaterialTheme.typography.bodyMedium)
            val details = listOfNotNull(level?.let { stringResource(R.string.stats_achievement_level, it) }, requirement, achievement.at?.takeIf { it.isNotBlank() })
            if (details.isNotEmpty()) {
                Text(details.joinToString(" \u00B7 "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
