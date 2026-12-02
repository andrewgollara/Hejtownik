package pl.hejtownik.android.ui.messages

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import pl.hejtownik.android.R
import pl.hejtownik.android.messages.StartConversationViewModel
import pl.hejtownik.android.messages.StartPhase
import pl.hejtownik.android.messages.StartUiState
import pl.hejtownik.android.ui.ShellSnackbarHost
import pl.hejtownik.android.ui.common.LoadingPanel
import pl.hejtownik.designsystem.component.HejtoDetailTopBar
import pl.hejtownik.designsystem.component.HejtoState
import pl.hejtownik.designsystem.component.HejtoStateAction
import pl.hejtownik.designsystem.component.HejtoStateKind
import pl.hejtownik.designsystem.theme.HejtownikTheme

@Composable
fun StartConversationScreen(
    username: String,
    onBack: () -> Unit,
    onOpened: (uuid: String) -> Unit,
    onRequireLogin: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: StartConversationViewModel = koinViewModel(parameters = { parametersOf(username) }),
) {
    SecureMessagesWindow()
    val state by viewModel.state.collectAsStateWithLifecycle()
    (state.phase as? StartPhase.Opened)?.let { opened ->
        LaunchedEffect(opened.uuid) { onOpened(opened.uuid) }
    }
    StartConversationContent(state = state, onBack = onBack, onRetry = viewModel::retry, onRequireLogin = onRequireLogin, modifier = modifier)
}

@Composable
fun StartConversationContent(
    state: StartUiState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onRequireLogin: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier,
        topBar = { HejtoDetailTopBar(title = stringResource(R.string.start_title, state.username), onBack = onBack) },
        snackbarHost = { ShellSnackbarHost() },
    ) { innerPadding ->
        Column(Modifier.fillMaxSize().padding(innerPadding).verticalScroll(rememberScrollState())) {
            when (val phase = state.phase) {
                StartPhase.Working, is StartPhase.Opened -> LoadingPanel(description = stringResource(R.string.start_working))
                StartPhase.NeedsTap -> HejtoState(
                    kind = HejtoStateKind.Waiting,
                    title = stringResource(R.string.start_needs_tap_title, state.username),
                    body = stringResource(R.string.start_needs_tap_body),
                    action = { HejtoStateAction(text = stringResource(R.string.start_needs_tap_action), onClick = onRetry) },
                )
                StartPhase.NeedsLogin -> HejtoState(
                    kind = HejtoStateKind.Locked,
                    title = stringResource(R.string.messages_guest_title),
                    body = stringResource(R.string.messages_guest_body),
                    action = { HejtoStateAction(text = stringResource(R.string.messages_login), onClick = onRequireLogin) },
                )
                StartPhase.NoAccess -> HejtoState(
                    kind = HejtoStateKind.Locked,
                    title = stringResource(R.string.messages_no_access_title),
                    body = stringResource(R.string.messages_no_access_body),
                )
                StartPhase.Self -> HejtoState(
                    kind = HejtoStateKind.Empty,
                    title = stringResource(R.string.start_self_title),
                    body = stringResource(R.string.start_self_body),
                )
                is StartPhase.Failed -> HejtoState(
                    kind = HejtoStateKind.Waiting,
                    title = stringResource(R.string.start_failed_title),
                    body = phase.problem.text(),
                    action = { HejtoStateAction(text = stringResource(R.string.feed_retry), onClick = onRetry) },
                )
            }
        }
    }
}

@PreviewLightDark
@Composable
private fun StartConversationPreview() {
    HejtownikTheme(dynamicColor = false) {
        Surface { StartConversationContent(state = StartUiState("anna_test"), onBack = {}, onRetry = {}, onRequireLogin = {}) }
    }
}
