package pl.hejtownik.android.ui

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.tooling.preview.PreviewFontScale
import androidx.compose.ui.tooling.preview.PreviewLightDark
import pl.hejtownik.android.login.LoginUiState
import pl.hejtownik.android.ui.profile.GuestProfilePanel
import pl.hejtownik.core.auth.LoginError
import pl.hejtownik.designsystem.theme.HejtownikTheme
import kotlin.time.Duration.Companion.minutes

@PreviewLightDark
@Composable
private fun SplashScreenPreview() {
    HejtownikTheme(dynamicColor = false) { Surface { SplashScreen() } }
}

@Composable
private fun LoginPreview(state: LoginUiState, sessionExpired: Boolean = false, passwordText: String = "") {
    HejtownikTheme(dynamicColor = false) {
        LoginContent(
            state = state,
            sessionExpired = sessionExpired,
            password = remember { TextFieldState(passwordText) },
            onUsernameChange = {},
            onRememberPasswordChange = {},
            onShowPasswordChange = {},
            onSubmit = {},
            onBrowseAsGuest = {},
        )
    }
}

@PreviewLightDark
@PreviewFontScale
@Composable
private fun LoginScreenEmptyPreview() {
    LoginPreview(LoginUiState())
}

@PreviewLightDark
@Composable
private fun LoginScreenFilledPreview() {
    LoginPreview(
        LoginUiState(username = "kasia", passwordEntered = true),
        passwordText = "not-a-real-password",
    )
}

@PreviewLightDark
@Composable
private fun LoginScreenWrongPasswordPreview() {
    LoginPreview(LoginUiState(username = "kasia", error = LoginError.InvalidCredentials))
}

@PreviewLightDark
@Composable
private fun LoginScreenRateLimitedPreview() {
    LoginPreview(LoginUiState(username = "kasia", error = LoginError.RateLimited(3.minutes)))
}

@PreviewLightDark
@Composable
private fun LoginScreenSessionExpiredPreview() {
    LoginPreview(LoginUiState(username = "kasia"), sessionExpired = true)
}

@PreviewLightDark
@PreviewFontScale
@Composable
private fun LoginScreenLoadingPreview() {
    LoginPreview(
        LoginUiState(username = "kasia", loading = true, passwordEntered = true),
        passwordText = "not-a-real-password",
    )
}

@PreviewLightDark
@PreviewFontScale
@Composable
private fun GuestProfilePanelPreview() {
    HejtownikTheme(dynamicColor = false) {
        Surface { GuestProfilePanel(onShowLogin = {}) }
    }
}
