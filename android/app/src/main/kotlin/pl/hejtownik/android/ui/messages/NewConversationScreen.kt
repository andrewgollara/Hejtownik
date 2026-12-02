package pl.hejtownik.android.ui.messages

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.viewmodel.koinViewModel
import pl.hejtownik.android.R
import pl.hejtownik.android.feed.FeedLoadState
import pl.hejtownik.android.messages.NewConversationUiState
import pl.hejtownik.android.messages.NewConversationViewModel
import pl.hejtownik.android.ui.ShellSnackbarHost
import pl.hejtownik.android.ui.common.LoadNextNearTheEnd
import pl.hejtownik.android.ui.common.LoadingPanel
import pl.hejtownik.android.ui.feed.FeedErrorState
import pl.hejtownik.android.ui.feed.FeedFooter
import pl.hejtownik.android.ui.search.UserResultRow
import pl.hejtownik.designsystem.component.HejtoDetailTopBar
import pl.hejtownik.designsystem.component.HejtoState
import pl.hejtownik.designsystem.component.HejtoStateKind
import pl.hejtownik.designsystem.icon.HejtoIcons
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.HejtownikTheme

@Composable
fun NewConversationScreen(
    onBack: () -> Unit,
    onPick: (username: String) -> Unit,
    onRequireLogin: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: NewConversationViewModel = koinViewModel(),
) {
    SecureMessagesWindow()
    val state by viewModel.state.collectAsStateWithLifecycle()
    NewConversationContent(
        state = state,
        onBack = onBack,
        onInput = viewModel::setInput,
        onPick = onPick,
        onRetry = viewModel::retry,
        onLoadNext = viewModel::loadNext,
        onRequireLogin = onRequireLogin,
        modifier = modifier,
    )
}

@Composable
fun NewConversationContent(
    state: NewConversationUiState,
    onBack: () -> Unit,
    onInput: (String) -> Unit,
    onPick: (String) -> Unit,
    onRetry: () -> Unit,
    onLoadNext: () -> Unit,
    onRequireLogin: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier,
        topBar = { HejtoDetailTopBar(title = stringResource(R.string.new_conversation_title), onBack = onBack) },
        snackbarHost = { ShellSnackbarHost() },
    ) { innerPadding ->
        Column(Modifier.fillMaxSize().padding(innerPadding)) {
            OutlinedTextField(
                value = state.input,
                onValueChange = onInput,
                modifier = Modifier.fillMaxWidth().padding(horizontal = HejtoSpacing.screenMargin, vertical = HejtoSpacing.s),
                shape = CircleShape,
                singleLine = true,
                label = { Text(stringResource(R.string.new_conversation_field)) },
                leadingIcon = { Icon(HejtoIcons.Search, contentDescription = null) },
                trailingIcon = {
                    if (state.input.isNotEmpty()) {
                        IconButton(onClick = { onInput("") }) {
                            Icon(HejtoIcons.Close, contentDescription = stringResource(R.string.messages_search_clear))
                        }
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            )
            Box(Modifier.fillMaxSize()) {
                if (!state.loggedIn) {
                    GuestMessagesPanel(onRequireLogin)
                } else {
                    Results(state = state, onPick = onPick, onRetry = onRetry, onLoadNext = onLoadNext)
                }
            }
        }
    }
}

@Composable
private fun Results(state: NewConversationUiState, onPick: (String) -> Unit, onRetry: () -> Unit, onLoadNext: () -> Unit) {
    val users = state.users
    val listState = rememberLazyListState()
    LoadNextNearTheEnd(listState, listOf(users.items.size, users.appending, users.appendError, users.loadState), onLoadNext)
    when (val load = users.loadState) {
        FeedLoadState.Initial -> if (state.input.trim().length < 2) Hint() else LoadingPanel(description = stringResource(R.string.new_conversation_loading))
        FeedLoadState.Empty -> Column(Modifier.verticalScroll(rememberScrollState())) {
            HejtoState(
                kind = HejtoStateKind.Empty,
                title = stringResource(R.string.new_conversation_empty_title),
                body = stringResource(R.string.new_conversation_empty_body),
            )
        }
        is FeedLoadState.Error -> Column(Modifier.verticalScroll(rememberScrollState())) { FeedErrorState(kind = load.kind, onRetry = onRetry) }
        FeedLoadState.Content -> LazyColumn(state = listState, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = HejtoSpacing.xl)) {
            items(items = users.items, key = { "u:${it.username}" }, contentType = { "user" }) { user ->
                UserResultRow(user = user, onClick = { onPick(user.username) })
            }
            item(key = "#footer", contentType = "footer") {
                FeedFooter(appending = users.appending, appendError = users.appendError, endReached = users.endReached, onRetry = onRetry)
            }
        }
    }
}

@Composable
private fun Hint() {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        HejtoState(
            kind = HejtoStateKind.Waiting,
            title = stringResource(R.string.new_conversation_hint_title),
            body = stringResource(R.string.new_conversation_hint_body),
        )
    }
}

@PreviewLightDark
@Composable
private fun NewConversationPreview() {
    HejtownikTheme(dynamicColor = false) {
        Surface {
            NewConversationContent(
                state = NewConversationUiState(loggedIn = true),
                onBack = {}, onInput = {}, onPick = {}, onRetry = {}, onLoadNext = {}, onRequireLogin = {},
            )
        }
    }
}
