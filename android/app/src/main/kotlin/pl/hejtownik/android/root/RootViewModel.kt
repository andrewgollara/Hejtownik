package pl.hejtownik.android.root

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.auth.SessionState

class RootViewModel(
    private val sessionManager: SessionManager,
    private val savedStateHandle: SavedStateHandle,

    private val beforeLogout: suspend () -> Unit = {},
) : ViewModel() {

    private val guest: StateFlow<Boolean> = savedStateHandle.getStateFlow(KEY_GUEST, false)
    private val loginFromGuest: StateFlow<Boolean> = savedStateHandle.getStateFlow(KEY_LOGIN_FROM_GUEST, false)
    private val note: StateFlow<String?> = savedStateHandle.getStateFlow<String?>(KEY_SESSION_NOTE, null)

    val uiState: StateFlow<RootUiState> = combine(sessionManager.state, guest, loginFromGuest, note) { session, browsingAsGuest, cameFromGuest, savedNote ->
        when (session) {
            SessionState.Unknown -> RootUiState.Splash
            is SessionState.LoggedIn -> RootUiState.Main(username = session.username)
            is SessionState.LoggedOut ->
                if (browsingAsGuest) {
                    RootUiState.Main(username = null)
                } else {
                    RootUiState.Login(sessionExpired = SessionNote.of(savedNote) == SessionNote.SignedIn, fromGuest = cameFromGuest)
                }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), RootUiState.Splash)

    init {
        viewModelScope.launch { sessionManager.restore() }
        viewModelScope.launch {

            var previous: SessionState = SessionState.Unknown
            sessionManager.state.collect { session ->
                if (session is SessionState.LoggedIn && previous !is SessionState.LoggedIn) {
                    savedStateHandle[KEY_GUEST] = false
                    savedStateHandle[KEY_LOGIN_FROM_GUEST] = false
                    savedStateHandle[KEY_SESSION_NOTE] = SessionNote.SignedIn.name
                }
                previous = session
            }
        }
    }

    fun browseAsGuest() {
        savedStateHandle[KEY_GUEST] = true
        savedStateHandle[KEY_LOGIN_FROM_GUEST] = false

        if (SessionNote.of(savedStateHandle[KEY_SESSION_NOTE]) == SessionNote.SignedIn) {
            savedStateHandle[KEY_SESSION_NOTE] = SessionNote.ExpiryDismissed.name
        }
    }

    fun showLogin() {
        savedStateHandle[KEY_GUEST] = false
        savedStateHandle[KEY_LOGIN_FROM_GUEST] = true
    }

    fun logout() {
        savedStateHandle[KEY_GUEST] = false
        savedStateHandle[KEY_LOGIN_FROM_GUEST] = false
        savedStateHandle[KEY_SESSION_NOTE] = SessionNote.SignedOut.name
        viewModelScope.launch {
            try {
                beforeLogout()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {

            }
            sessionManager.logout()
        }
    }

    private enum class SessionNote {
        None,

        SignedIn,

        SignedOut,

        ExpiryDismissed,
        ;

        companion object {
            fun of(saved: String?): SessionNote = entries.firstOrNull { it.name == saved } ?: None
        }
    }

    companion object {
        const val KEY_GUEST = "browse_as_guest"
        const val KEY_LOGIN_FROM_GUEST = "login_from_guest"
        const val KEY_SESSION_NOTE = "session_note"
    }
}
