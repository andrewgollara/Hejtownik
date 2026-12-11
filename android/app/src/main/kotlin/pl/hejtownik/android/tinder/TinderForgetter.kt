package pl.hejtownik.android.tinder

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.auth.SessionState

class TinderForgetter(
    private val sessionManager: SessionManager,
    private val store: TinderStore,
    private val scope: CoroutineScope,
) {
    fun start() {
        scope.launch {
            sessionManager.state.collect { session ->
                when (session) {
                    is SessionState.LoggedIn -> {
                        val owner = store.state.value.account
                        if (owner != null && !owner.equals(session.username, ignoreCase = true)) store.clear()
                    }
                    is SessionState.LoggedOut -> store.clear()
                    SessionState.Unknown -> Unit
                }
            }
        }
    }
}
