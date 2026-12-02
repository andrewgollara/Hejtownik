package pl.hejtownik.android.root

sealed interface RootUiState {

    data object Splash : RootUiState

    data class Login(val sessionExpired: Boolean = false, val fromGuest: Boolean = false) : RootUiState

    data class Main(val username: String?) : RootUiState
}

val RootUiState.contentKey: String
    get() = when (this) {
        RootUiState.Splash -> "splash"
        is RootUiState.Login -> "login"
        is RootUiState.Main -> "main"
    }
