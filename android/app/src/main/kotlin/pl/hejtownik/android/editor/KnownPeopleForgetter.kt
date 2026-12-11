package pl.hejtownik.android.editor

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.auth.SessionState

class KnownPeopleForgetter(
    private val sessionManager: SessionManager,
    private val known: KnownPeople,
    private val scope: CoroutineScope,
) {
    fun start() {
        scope.launch {
            var owner: String? = null
            sessionManager.state.collect { session ->
                when (session) {
                    is SessionState.LoggedIn -> {
                        if (owner != null && !owner.equals(session.username, ignoreCase = true)) known.clear()
                        owner = session.username
                    }
                    is SessionState.LoggedOut -> {
                        known.clear()
                        owner = null
                    }
                    SessionState.Unknown -> Unit
                }
            }
        }
    }
}
