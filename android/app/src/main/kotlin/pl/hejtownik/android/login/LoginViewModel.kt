package pl.hejtownik.android.login

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pl.hejtownik.core.auth.Credentials
import pl.hejtownik.core.auth.LoginResult
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.auth.SessionState

class LoginViewModel(
    private val sessionManager: SessionManager,
    private val savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val form = MutableStateFlow(restoredForm())

    private var attempt = 0

    val state: StateFlow<LoginUiState> = combine(form, sessionManager.state) { current, session -> current.withSession(session) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, form.value.withSession(sessionManager.state.value))

    fun onUsernameChange(value: String) {
        savedStateHandle[KEY_USERNAME] = value
        form.update { it.copy(username = value) }
    }

    fun onRememberPasswordChange(value: Boolean) {
        savedStateHandle[KEY_REMEMBER] = value
        form.update { it.copy(rememberPassword = value) }
    }

    fun onShowPasswordChange(value: Boolean) {
        form.update { it.copy(showPassword = value) }
    }

    fun onPasswordEntered(entered: Boolean) {
        form.update { it.copy(passwordEntered = entered) }
    }

    fun clearError() {
        attempt++

        form.update { it.copy(error = null, showPassword = false) }
    }

    fun login(password: CharSequence) {

        val secret = password.toString()
        val current = form.value

        if (current.loading || sessionManager.state.value is SessionState.LoggedIn) return
        if (current.username.isBlank() || secret.isEmpty()) return
        form.value = current.copy(loading = true, error = null, showPassword = false)
        val mine = ++attempt
        val credentials = Credentials(username = current.username.trim(), password = secret)
        val remember = current.rememberPassword
        viewModelScope.launch {
            val result = sessionManager.login(credentials, rememberPassword = remember)
            val failure = (result as? LoginResult.Err)?.error

            val sessionExists = sessionManager.state.value is SessionState.LoggedIn
            form.update { latest ->
                latest.copy(
                    loading = false,

                    error = if (sessionExists || mine != attempt) null else failure,
                    passwordEntered = if (failure != null) false else latest.passwordEntered,
                    passwordResets = if (failure != null) latest.passwordResets + 1 else latest.passwordResets,
                )
            }
        }
    }

    private fun LoginUiState.withSession(session: SessionState): LoginUiState =
        if (session is SessionState.LoggedIn) copy(loading = true) else this

    private fun restoredForm(): LoginUiState = LoginUiState(
        username = savedStateHandle.get<Any?>(KEY_USERNAME) as? String ?: "",
        rememberPassword = savedStateHandle.get<Any?>(KEY_REMEMBER) as? Boolean ?: true,
    )

    companion object {

        internal const val KEY_USERNAME = "login_username"
        internal const val KEY_REMEMBER = "login_remember"
    }
}
