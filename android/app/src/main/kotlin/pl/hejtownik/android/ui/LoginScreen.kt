package pl.hejtownik.android.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.viewmodel.koinViewModel
import pl.hejtownik.android.R
import pl.hejtownik.android.login.LoginUiState
import pl.hejtownik.android.login.LoginViewModel
import pl.hejtownik.core.auth.LoginError
import pl.hejtownik.designsystem.component.HejtoAstronaut
import pl.hejtownik.designsystem.component.HejtoSheepHero
import pl.hejtownik.designsystem.component.HejtoGeneratedBanner
import pl.hejtownik.designsystem.component.HejtoPasswordField
import pl.hejtownik.designsystem.component.HejtoProgressButton
import pl.hejtownik.designsystem.component.HejtoSwitchRow
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.HejtoDisplayFontFamily
import pl.hejtownik.designsystem.theme.HejtoStateMetrics
import pl.hejtownik.designsystem.theme.MinTouchTarget

private val FormMaxWidth = 440.dp

@Composable
fun LoginScreen(
    sessionExpired: Boolean,
    onBrowseAsGuest: () -> Unit,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    viewModel: LoginViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val password = remember { TextFieldState() }
    val focusManager = LocalFocusManager.current

    LaunchedEffect(password) {
        snapshotFlow { password.text.isNotEmpty() }.collect { viewModel.onPasswordEntered(it) }
    }

    LaunchedEffect(state.passwordResets) {
        if (state.passwordResets != 0) password.clearText()
    }

    SecureWindowWhile(state.showPassword)

    BackHandler(enabled = onBack != null) {
        viewModel.clearError()
        onBack?.invoke()
    }

    LoginContent(
        state = state,
        sessionExpired = sessionExpired,
        password = password,
        onUsernameChange = viewModel::onUsernameChange,
        onRememberPasswordChange = viewModel::onRememberPasswordChange,
        onShowPasswordChange = viewModel::onShowPasswordChange,
        onSubmit = {
            focusManager.clearFocus()
            viewModel.login(password.text)
        },
        onBrowseAsGuest = {
            viewModel.clearError()
            onBrowseAsGuest()
        },
        modifier = modifier,
    )
}

@Composable
fun LoginContent(
    state: LoginUiState,
    sessionExpired: Boolean,
    password: TextFieldState,
    onUsernameChange: (String) -> Unit,
    onRememberPasswordChange: (Boolean) -> Unit,
    onShowPasswordChange: (Boolean) -> Unit,
    onSubmit: () -> Unit,
    onBrowseAsGuest: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val focusManager = LocalFocusManager.current
    Scaffold(modifier = modifier) { innerPadding ->

        Column(
            modifier = Modifier
                .fillMaxSize()
                .consumeWindowInsets(innerPadding)
                .imePadding()
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            LoginBrandMoment()
            Column(
                modifier = Modifier
                    .widthIn(max = FormMaxWidth)
                    .fillMaxWidth()
                    .padding(horizontal = HejtoSpacing.xl)
                    .padding(top = HejtoSpacing.l, bottom = innerPadding.calculateBottomPadding() + HejtoSpacing.xl),
                verticalArrangement = Arrangement.spacedBy(HejtoSpacing.m),
            ) {
                LoginMessage(error = state.error, sessionExpired = sessionExpired)
                OutlinedTextField(
                    value = state.username,
                    onValueChange = onUsernameChange,
                    modifier = Modifier
                        .fillMaxWidth()

                        .semantics { contentType = ContentType.Username + ContentType.EmailAddress },
                    enabled = !state.loading,
                    label = { Text(stringResource(R.string.login_username_label)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.None,
                        autoCorrectEnabled = false,
                        keyboardType = KeyboardType.Email,
                        imeAction = ImeAction.Next,
                    ),
                )
                HejtoPasswordField(
                    state = password,
                    label = stringResource(R.string.login_password_label),
                    visible = state.showPassword,
                    onVisibleChange = onShowPasswordChange,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !state.loading,

                    onDone = { if (state.canSubmit) onSubmit() },
                )
                HejtoSwitchRow(
                    label = stringResource(R.string.login_remember_label),
                    supportingText = stringResource(R.string.login_remember_hint),
                    checked = state.rememberPassword,
                    onCheckedChange = onRememberPasswordChange,
                    enabled = !state.loading,
                )

                HejtoProgressButton(
                    text = stringResource(R.string.login_submit),
                    onClick = onSubmit,
                    modifier = Modifier.fillMaxWidth(),
                    loading = state.loading,
                    enabled = state.canSubmit,
                    loadingDescription = stringResource(R.string.login_submitting),
                )
                FilledTonalButton(
                    onClick = {
                        focusManager.clearFocus()
                        onBrowseAsGuest()
                    },
                    modifier = Modifier.fillMaxWidth().heightIn(min = MinTouchTarget),
                    enabled = !state.loading,
                ) {
                    Text(stringResource(R.string.login_browse_as_guest))
                }
            }
        }
    }
}

@Composable
private fun LoginBrandMoment() {
    val mark = HejtoStateMetrics.loginMark
    val ring = HejtoSpacing.s
    Box(Modifier.fillMaxWidth().height(HejtoStateMetrics.loginBackdrop + mark / 2 + ring), contentAlignment = Alignment.TopCenter) {
        HejtoGeneratedBanner(seed = BackdropSeed, modifier = Modifier.fillMaxWidth().height(HejtoStateMetrics.loginBackdrop))
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .size(mark + ring * 2)
                .background(MaterialTheme.colorScheme.background, CircleShape),
            contentAlignment = Alignment.Center,
        ) {

            HejtoSheepHero(size = mark, decorative = true)
        }
        LoginAstronaut(Modifier.align(Alignment.TopStart).padding(start = HejtoSpacing.l, top = HejtoSpacing.xxl))
    }
    Column(
        modifier = Modifier.padding(horizontal = HejtoSpacing.xl).padding(top = HejtoSpacing.s),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(HejtoSpacing.s),
    ) {
        Text(
            text = stringResource(R.string.login_headline),
            style = MaterialTheme.typography.displaySmall,
            textAlign = TextAlign.Center,
        )
        Text(
            text = stringResource(R.string.login_subtitle),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun LoginAstronaut(modifier: Modifier = Modifier) {
    Column(modifier = modifier.clearAndSetSemantics { }, horizontalAlignment = Alignment.Start) {
        HejtoAstronaut(size = HejtoStateMetrics.astronaut)
        Surface(
            color = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
            shape = CircleShape,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Text(
                text = stringResource(R.string.login_astronaut_caption),
                style = MaterialTheme.typography.titleSmall.copy(fontFamily = HejtoDisplayFontFamily),
                modifier = Modifier.padding(horizontal = HejtoSpacing.m, vertical = HejtoSpacing.xs),
            )
        }
    }
}

private const val BackdropSeed = "hejtownik"

@Composable
private fun LoginMessage(error: LoginError?, sessionExpired: Boolean) {
    val text = when {
        error != null -> {
            val minutes = loginErrorMinutes(error)
            if (minutes != null) {
                stringResource(loginErrorMessageRes(error), minutes.toString())
            } else {
                stringResource(loginErrorMessageRes(error))
            }
        }
        sessionExpired -> stringResource(R.string.login_session_expired)
        else -> return
    }
    val isError = error != null
    Surface(
        color = if (isError) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer,
        contentColor = if (isError) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSecondaryContainer,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth(),
    ) {

        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier
                .semantics { liveRegion = LiveRegionMode.Polite }
                .padding(horizontal = 16.dp, vertical = 12.dp),
        )
    }
}
