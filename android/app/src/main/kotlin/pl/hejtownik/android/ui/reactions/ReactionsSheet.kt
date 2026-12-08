@file:OptIn(ExperimentalMaterial3Api::class)

package pl.hejtownik.android.ui.reactions

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import pl.hejtownik.android.R
import pl.hejtownik.android.feed.FeedError
import pl.hejtownik.android.nav.ReactionTarget
import pl.hejtownik.android.reactions.ReactionsUiState
import pl.hejtownik.android.reactions.ReactionsViewModel
import pl.hejtownik.android.ui.common.LoadNextNearTheEnd
import pl.hejtownik.android.ui.feed.FeedFooter
import pl.hejtownik.android.ui.feed.messageRes
import pl.hejtownik.android.ui.feed.stateKind
import pl.hejtownik.android.ui.search.UserResultRow
import pl.hejtownik.designsystem.component.HejtoLoadingIndicator
import pl.hejtownik.designsystem.component.HejtoSheetDefaults
import pl.hejtownik.designsystem.component.HejtoState
import pl.hejtownik.designsystem.component.HejtoStateKind
import pl.hejtownik.designsystem.component.rememberHejtoSheetState
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.MinTouchTarget

@Composable
fun ReactionsSheet(
    target: ReactionTarget,
    onDismiss: () -> Unit,
    onOpenProfile: (username: String) -> Unit,
) {

    val owner = remember { SheetViewModelOwner() }
    DisposableEffect(owner) { onDispose { owner.viewModelStore.clear() } }
    val viewModel: ReactionsViewModel = koinViewModel(viewModelStoreOwner = owner, parameters = { parametersOf(target) })
    val state = viewModel.state.collectAsStateWithLifecycle().value
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberHejtoSheetState(),
        containerColor = HejtoSheetDefaults.containerColor,
        tonalElevation = HejtoSheetDefaults.tonalElevation,
        scrimColor = HejtoSheetDefaults.scrimColor,
    ) {

        ReactionsContent(
            state = state,
            modifier = Modifier.fillMaxHeight(HejtoSheetDefaults.ListHeightFraction),
            onOpenUser = { username ->
                onDismiss()
                onOpenProfile(username)
            },
            onRetry = viewModel::retry,
            onLoadNext = viewModel::loadNext,
            onClose = onDismiss,
        )
    }
}

private class SheetViewModelOwner : ViewModelStoreOwner {
    override val viewModelStore: ViewModelStore = ViewModelStore()
}

@Composable
fun ReactionsContent(
    state: ReactionsUiState,
    onOpenUser: (username: String) -> Unit,
    onRetry: () -> Unit,
    onLoadNext: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    LoadNextNearTheEnd(listState, listOf(state.users.size, state.appending, state.appendError, state.loading), onLoadNext)
    Column(modifier = modifier.fillMaxWidth().navigationBarsPadding()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = HejtoSpacing.screenMargin, vertical = HejtoSpacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.reactions_title),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
            state.total?.takeIf { it > 0 }?.let { total ->
                Text(text = total.toString(), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
            when {
                state.loading -> HejtoLoadingIndicator(modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp))
                state.error != null -> ReactionsError(state.error, onRetry)
                state.empty -> HejtoState(
                    kind = HejtoStateKind.Empty,
                    title = stringResource(R.string.reactions_empty_title),
                    body = stringResource(R.string.reactions_empty_body),
                )
                else -> LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
                    items(items = state.users, key = { it.username }, contentType = { "user" }) { user ->
                        UserResultRow(user = user, onClick = { onOpenUser(user.username) })
                    }
                    item(key = "#footer", contentType = "footer") {
                        FeedFooter(appending = state.appending, appendError = state.appendError, endReached = state.endReached, onRetry = onRetry)
                    }
                }
            }
        }
        TextButton(onClick = onClose, modifier = Modifier.padding(horizontal = HejtoSpacing.s).heightIn(min = MinTouchTarget)) {
            Text(stringResource(R.string.reactions_close))
        }
    }
}

@Composable
private fun ReactionsError(error: FeedError, onRetry: () -> Unit) {
    HejtoState(
        kind = error.stateKind(),
        title = stringResource(error.messageRes),
        action = { TextButton(onClick = onRetry, modifier = Modifier.heightIn(min = MinTouchTarget)) { Text(stringResource(R.string.feed_retry)) } },
    )
}
