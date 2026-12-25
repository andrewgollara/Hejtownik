package pl.hejtownik.android.ui.stats

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import pl.hejtownik.android.R
import pl.hejtownik.android.stats.ChallengeCardUi
import pl.hejtownik.android.stats.ChallengesUiState
import pl.hejtownik.android.stats.StatsChallengesViewModel
import pl.hejtownik.android.stats.StatsLinks
import pl.hejtownik.android.ui.ShellSnackbarHost
import pl.hejtownik.core.route.RoutePolicy
import pl.hejtownik.core.stats.ChallengeDirection
import pl.hejtownik.designsystem.component.HejtoDetailTopBar
import pl.hejtownik.designsystem.component.HejtoState
import pl.hejtownik.designsystem.component.HejtoStateKind
import pl.hejtownik.designsystem.icon.HejtoIcons
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.MinTouchTarget

class StatsChallengesActions(
    val onBack: () -> Unit = {},
    val onOpenRanking: (String) -> Unit = {},
    val onOpenUser: (String) -> Unit = {},
    val onLeave: (String) -> Unit = {},
)

@Composable
fun StatsChallengesScreen(
    onBack: () -> Unit,
    onOpenRanking: (String) -> Unit,
    onOpenUser: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: StatsChallengesViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val route = koinInject<RoutePolicy>()
    var leaving by rememberSaveable { mutableStateOf<String?>(null) }
    StatsChallengesContent(
        state = state,
        actions = StatsChallengesActions(onBack = onBack, onOpenRanking = onOpenRanking, onOpenUser = onOpenUser, onLeave = { leaving = it }),
        modifier = modifier,
    )
    leaving?.let { url -> StatsLeaveDialog(url = url, mode = route.mode, onDismiss = { leaving = null }) }
}

@Composable
fun StatsChallengesContent(state: ChallengesUiState, actions: StatsChallengesActions, modifier: Modifier = Modifier) {
    Scaffold(
        modifier = modifier,
        snackbarHost = { ShellSnackbarHost() },
        topBar = {
            HejtoDetailTopBar(
                title = stringResource(R.string.stats_title),
                onBack = actions.onBack,
                actions = { if (state.paired) OpenSiteAction { actions.onLeave(StatsLinks.home) } },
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
                ChallengeList(state, actions)
            }
        }
    }
}

@Composable
private fun ChallengeList(state: ChallengesUiState, actions: StatsChallengesActions) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(HejtoSpacing.screenMargin),
        verticalArrangement = Arrangement.spacedBy(HejtoSpacing.m),
    ) {
        item(key = "intro") {
            Text(stringResource(R.string.stats_intro), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        val account = state.account
        if (account != null) {
            item(key = "mine") {
                Button(onClick = { actions.onOpenUser(account) }, modifier = Modifier.fillMaxWidth().heightIn(min = MinTouchTarget)) {
                    Icon(HejtoIcons.Person, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(stringResource(R.string.stats_my_stats), modifier = Modifier.padding(start = HejtoSpacing.s))
                }
            }
        }
        items(state.cards, key = { it.challenge.tag }) { card -> ChallengeCard(card, actions) }
        item(key = "note") {
            Text(stringResource(R.string.stats_site_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun directionText(direction: ChallengeDirection): String = stringResource(
    when (direction) {
        ChallengeDirection.Up -> R.string.stats_direction_up
        ChallengeDirection.Down -> R.string.stats_direction_down
        ChallengeDirection.Measurement -> R.string.stats_direction_measurement
    },
)

@Composable
private fun ChallengeCard(card: ChallengeCardUi, actions: StatsChallengesActions) {
    val challenge = card.challenge
    val unit = stringResource(R.string.stats_card_unit, challenge.unit, directionText(challenge.direction))
    val figure = card.myMonth
    val month = card.monthLabel
    val mine = if (figure != null && month != null) stringResource(R.string.stats_card_mine, month, figure.text) else stringResource(R.string.stats_card_mine_unknown)
    Card(Modifier.fillMaxWidth()) {
        Column {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = MinTouchTarget)
                    .clickable(role = Role.Button) { actions.onOpenRanking(challenge.tag) }
                    .padding(HejtoSpacing.cardPadding)
                    .semantics(mergeDescendants = true) {},
                verticalArrangement = Arrangement.spacedBy(HejtoSpacing.xs),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        hashtag(challenge.tag),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f).semantics { heading() },
                    )
                    Icon(HejtoIcons.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(unit, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(mine, style = MaterialTheme.typography.bodyMedium)
            }
            AddEntryButton(
                tag = challenge.tag,
                onClick = { StatsLinks.addEntry(challenge.tag)?.let(actions.onLeave) },
                modifier = Modifier.padding(start = HejtoSpacing.xs, bottom = HejtoSpacing.xs),
            )
        }
    }
}
