package pl.hejtownik.android.ui.quests

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import pl.hejtownik.android.R
import pl.hejtownik.android.account.ViewerStore
import pl.hejtownik.android.quests.GiveMode
import pl.hejtownik.android.quests.GivePiorunyUiState
import pl.hejtownik.android.quests.GivePiorunyViewModel
import pl.hejtownik.android.nav.ContentNavigation
import pl.hejtownik.android.ui.ShellSnackbarHost
import pl.hejtownik.android.ui.feed.FeedEmptyState
import pl.hejtownik.android.ui.feed.LoginRequiredState
import pl.hejtownik.android.ui.feed.PostListActions
import pl.hejtownik.android.ui.feed.PostListSection
import pl.hejtownik.designsystem.component.HejtoDetailTopBar
import pl.hejtownik.designsystem.component.HejtoSegmentedControl
import pl.hejtownik.designsystem.theme.HejtoSpacing

@Composable
fun GivePiorunyScreen(
    onBack: () -> Unit,
    navigation: ContentNavigation,
    onRequireLogin: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: GivePiorunyViewModel = koinViewModel(),
    viewer: ViewerStore = koinInject(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val viewerName by viewer.username.collectAsStateWithLifecycle()
    Scaffold(
        modifier = modifier,
        topBar = { HejtoDetailTopBar(title = stringResource(R.string.give_title), onBack = onBack) },
        snackbarHost = { ShellSnackbarHost() },
    ) { inner ->
        Box(Modifier.fillMaxSize().padding(inner)) {
            GivePiorunyContent(
                state = state,
                ownName = viewerName,
                navigation = navigation,
                actions = remember(viewModel, onRequireLogin) {
                    PostListActions(
                        onLikeToggle = { slug, wants -> viewModel.toggleLike(slug, wants, onRequireLogin) },
                        onFavoriteToggle = { slug, wants -> viewModel.toggleFavorite(slug, wants, onRequireLogin) },
                        onFollowToggle = { slug, wants -> viewModel.toggleFollow(slug, wants, onRequireLogin) },
                        onReveal = viewModel::reveal,
                        onRefresh = viewModel::refresh,
                        onRetry = viewModel::retry,
                        onLoadNext = viewModel::loadNext,
                        onResume = viewModel::relabel,
                    )
                },
                onMode = viewModel::setMode,
                onRequireLogin = onRequireLogin,
            )
        }
    }
}

@Composable
fun GivePiorunyContent(
    state: GivePiorunyUiState,
    ownName: String?,
    navigation: ContentNavigation,
    actions: PostListActions,
    onMode: (GiveMode) -> Unit,
    onRequireLogin: () -> Unit,
    modifier: Modifier = Modifier,
) {
    PostListSection(
        list = state.shownList(ownName),
        navigation = navigation,
        actions = actions,
        modifier = modifier,
        bottomPadding = 16.dp,
        header = {
            item(key = "give-intro") { GivePiorunyHeader(state, onMode) }
        },
        empty = {
            if (state.loginRequired) {
                LoginRequiredState(message = stringResource(R.string.give_login_required), onLogin = onRequireLogin)
            } else {
                FeedEmptyState(
                    onRefresh = actions.onRefresh,
                    title = stringResource(R.string.give_empty_title),
                    body = stringResource(R.string.give_empty_body),
                )
            }
        },
    )
}

@Composable
private fun QuestStrip(state: GivePiorunyUiState) {
    val quest = state.quest
    Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(HejtoSpacing.m), verticalArrangement = Arrangement.spacedBy(HejtoSpacing.xs)) {
            if (quest == null) {
                Text(stringResource(R.string.give_no_quest), style = MaterialTheme.typography.bodyMedium)
            } else {
                Text(
                    quest.name.ifBlank { stringResource(R.string.quests_unnamed) },
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.semantics { heading() },
                )
                QuestProgress(quest)
            }
        }
    }
}

@Composable
internal fun GivePiorunyHeader(state: GivePiorunyUiState, onMode: (GiveMode) -> Unit, modifier: Modifier = Modifier) {
    val modes = listOf(GiveMode.Hot, GiveMode.New)
    val labels = listOf(stringResource(R.string.give_mode_hot), stringResource(R.string.give_mode_new))
    val group = stringResource(R.string.give_mode_group)
    Column(modifier.padding(horizontal = HejtoSpacing.screenMargin), verticalArrangement = Arrangement.spacedBy(HejtoSpacing.s)) {
        Text(stringResource(R.string.give_intro), style = MaterialTheme.typography.bodyMedium)
        QuestStrip(state)
        HejtoSegmentedControl(
            options = labels,
            selectedIndex = modes.indexOf(state.mode),
            onSelect = { onMode(modes[it]) },
            groupLabel = group,
        )
    }
}
