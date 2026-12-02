package pl.hejtownik.android.login

import pl.hejtownik.core.auth.LoginError

data class LoginUiState(
    val username: String = "",
    val rememberPassword: Boolean = true,
    val showPassword: Boolean = false,
    val loading: Boolean = false,
    val error: LoginError? = null,
    val passwordEntered: Boolean = false,
    val passwordResets: Int = 0,
) {

    val canSubmit: Boolean get() = !loading && username.isNotBlank() && passwordEntered

    override fun toString(): String =
        "LoginUiState(username=$username, rememberPassword=$rememberPassword, showPassword=$showPassword, " +
            "loading=$loading, error=${error?.let { it::class.simpleName }}, passwordEntered=$passwordEntered, passwordResets=$passwordResets)"
}
